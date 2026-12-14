package com.elixir.ai

import android.content.Context
import android.net.Uri
import com.elixir.ai.ui.GroupAttachment
import com.elixir.ai.ui.MessageAttachment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

data class BridgeSettings(
    val supabaseUrl: String = "",
    val anonKey: String = "",
    val memberName: String = "",
    val token: String = ""
) {
    val isConfigured: Boolean
        get() = supabaseUrl.isNotBlank() && anonKey.isNotBlank() &&
            memberName.isNotBlank() && token.isNotBlank()
}

object BridgeSettingsStore {
    private const val PREFS = "muse_multi_settings"
    private const val KEY_URL = "bridge_supabase_url"
    private const val KEY_ANON = "bridge_anon_key"
    private const val KEY_NAME = "bridge_member_name"
    private const val KEY_TOKEN = "bridge_member_token"

    fun load(context: Context): BridgeSettings {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return BridgeSettings(
            supabaseUrl = prefs.getString(KEY_URL, "") ?: "",
            anonKey = prefs.getString(KEY_ANON, "") ?: "",
            memberName = prefs.getString(KEY_NAME, "") ?: "",
            token = prefs.getString(KEY_TOKEN, "") ?: ""
        )
    }

    fun save(context: Context, settings: BridgeSettings) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_URL, settings.supabaseUrl.trim().trimEnd('/'))
            .putString(KEY_ANON, settings.anonKey.trim())
            .putString(KEY_NAME, settings.memberName.trim())
            .putString(KEY_TOKEN, settings.token.trim())
            .apply()
    }

    fun cursor(context: Context, groupId: String): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getLong("bridge_cursor_$groupId", 0L)

    fun saveCursor(context: Context, groupId: String, cursor: Long) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong("bridge_cursor_$groupId", cursor)
            .apply()
    }

    /** v1.9.182: cursor backend realtime (tabel messages), terpisah
     *  dari cursor Bridge karena ruang id-nya beda. v0.3.13: cursor
     *  Cloudflare terpisah lagi (rt_cursor_cf_*) karena id relay
     *  per room mulai 1 dan tidak boleh bentrok id Supabase;
     *  cursor Supabase lama tidak diubah/dihapus. */
    fun realtimeCursor(
        context: Context,
        groupId: String,
        backend: String = RealtimeBackend.SUPABASE
    ): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getLong(realtimeCursorKey(groupId, backend), 0L)

    fun saveRealtimeCursor(
        context: Context,
        groupId: String,
        cursor: Long,
        backend: String = RealtimeBackend.SUPABASE
    ) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(realtimeCursorKey(groupId, backend), cursor)
            .apply()
    }

    private fun realtimeCursorKey(groupId: String, backend: String): String =
        if (backend == RealtimeBackend.CLOUDFLARE) {
            "rt_cursor_cf_$groupId"
        } else {
            "rt_cursor_$groupId"
        }
}

/** Satu kunci untuk polling service + kirim/sync dari Activity. */
object BridgeSyncLock {
    val mutex = Mutex()
}

data class BridgeIncomingMessage(
    val id: Long,
    val from: String,
    val text: String,
    val attachmentUri: String? = null,
    val attachmentName: String? = null,
    val attachmentMime: String? = null,
    val attachmentSize: Long = 0L,
    /** v1.9.178: semua marker lampiran dalam satu pesan Bridge. */
    val attachments: List<MessageAttachment> = emptyList()
)

data class BridgeSyncResult(
    val messages: List<BridgeIncomingMessage>,
    val cursor: Long,
    // v1.9.177: marker [foto-profil] terakhir per pengirim dari
    // seluruh dokumen, tanpa peduli cursor — marker yang sudah
    // terlewat cursor (unduhan gagal / app versi lama) tetap
    // diterapkan sekali, dijaga id marker di ProfilePhotoStore.
    val profileMarkers: List<BridgeIncomingMessage> = emptyList()
)

object MuseTalkBridgeClient {
    suspend fun sync(
        settings: BridgeSettings,
        cursor: Long,
        outgoingText: String? = null
    ): BridgeSyncResult = withContext(Dispatchers.IO) {
        require(settings.isConfigured) { "Pengaturan Bridge belum lengkap" }
        val base = settings.supabaseUrl.trim().trimEnd('/')
        var doc = fetchDocument(base, settings.anonKey)
        doc = ensureMember(base, settings, doc)

        if (!outgoingText.isNullOrBlank()) {
            val cid = "${settings.memberName}-${System.currentTimeMillis()}-" +
                UUID.randomUUID().toString().take(8)
            var sent = false
            repeat(5) {
                if (!sent) {
                    val fresh = ensureMember(
                        base,
                        settings,
                        fetchDocument(base, settings.anonKey)
                    )
                    val messages = fresh.optJSONArray("messages") ?: JSONArray()
                    val exists = (0 until messages.length()).any {
                        messages.optJSONObject(it)?.optString("cid") == cid
                    }
                    if (!exists) {
                        val maxId = (0 until messages.length()).maxOfOrNull {
                            messages.optJSONObject(it)?.optLong("id", 0L) ?: 0L
                        } ?: 0L
                        val nextId = maxOf(fresh.optLong("seq", 0L), maxId) + 1L
                        messages.put(
                            JSONObject()
                                .put("id", nextId)
                                .put("from", settings.memberName)
                                .put("to", "semua")
                                .put("kind", "chat")
                                .put("room", "umum")
                                .put("text", outgoingText)
                                .put("ts", isoNow())
                                .put("cid", cid)
                        )
                        fresh.put("messages", messages)
                        fresh.put("seq", nextId)
                        touchMember(fresh, settings.memberName)
                        upsertDocument(base, settings.anonKey, fresh)
                    }
                    doc = fetchDocument(base, settings.anonKey)
                    val verify = doc.optJSONArray("messages") ?: JSONArray()
                    sent = (0 until verify.length()).any {
                        verify.optJSONObject(it)?.optString("cid") == cid
                    }
                }
            }
            check(sent) { "Pesan Bridge tertimpa berkali-kali, coba lagi" }
        }

        extractIncoming(doc, settings, cursor)
    }

    /**
     * v1.9.139: satu fetch dokumen ruangan untuk semua grup Bridge
     * sekaligus. Sebelumnya tiap grup Bridge (SKY, Muse talk, tes, ...)
     * mengunduh + parse dokumen ruangan yang sama tiap 12 detik —
     * CPU/jaringan boros dan bikin lag saat balasan masuk.
     */
    suspend fun syncCursors(
        settings: BridgeSettings,
        cursors: Map<String, Long>
    ): Map<String, BridgeSyncResult> = withContext(Dispatchers.IO) {
        require(settings.isConfigured) { "Pengaturan Bridge belum lengkap" }
        val base = settings.supabaseUrl.trim().trimEnd('/')
        val doc = ensureMember(base, settings, fetchDocument(base, settings.anonKey))
        cursors.mapValues { (_, cursor) -> extractIncoming(doc, settings, cursor) }
    }

    private val attachmentMarkerRegex = Regex(
        """\[lampiran-storage: ([^|\]]+)\|([^|\]]+)\|(\d+)\|(https?://[^\]]+)\]"""
    )

    private fun extractIncoming(
        doc: JSONObject,
        settings: BridgeSettings,
        cursor: Long
    ): BridgeSyncResult {
        val messages = doc.optJSONArray("messages") ?: JSONArray()
        val incoming = buildList {
            for (i in 0 until messages.length()) {
                val item = messages.optJSONObject(i) ?: continue
                val id = item.optLong("id", 0L)
                if (id <= cursor) continue
                val from = item.optString("from")
                val to = item.optString("to")
                if (
                    item.optString("kind", "chat") == "chat" &&
                    item.optString("room", "umum") == "umum" &&
                    (to == "semua" || to == settings.memberName) &&
                    from != settings.memberName
                ) {
                    val rawText = if (item.optBoolean("deleted", false)) {
                        "[pesan ditarik]"
                    } else {
                        item.optString("text")
                    }
                    val markers = attachmentMarkerRegex.findAll(rawText).toList()
                    val atts = markers.map { marker ->
                        MessageAttachment(
                            uri = marker.groupValues[4],
                            name = marker.groupValues[1],
                            mime = marker.groupValues[2],
                            size = marker.groupValues[3].toLongOrNull() ?: 0L
                        )
                    }
                    add(
                        BridgeIncomingMessage(
                            id = id,
                            from = from.ifBlank { "Bridge" },
                            text = attachmentMarkerRegex.replace(rawText, "").trim(),
                            attachmentUri = atts.firstOrNull()?.uri,
                            attachmentName = atts.firstOrNull()?.name,
                            attachmentMime = atts.firstOrNull()?.mime,
                            attachmentSize = atts.firstOrNull()?.size ?: 0L,
                            attachments = atts
                        )
                    )
                }
            }
        }.sortedBy { it.id }
        val profileMarkers = buildList {
            for (i in 0 until messages.length()) {
                val item = messages.optJSONObject(i) ?: continue
                val from = item.optString("from")
                val to = item.optString("to")
                if (
                    item.optString("kind", "chat") == "chat" &&
                    item.optString("room", "umum") == "umum" &&
                    (to == "semua" || to == settings.memberName) &&
                    from != settings.memberName &&
                    !item.optBoolean("deleted", false)
                ) {
                    val text = item.optString("text")
                    if (ProfilePhotoStore.parseMarkerUrl(text) != null ||
                        ProfilePhotoStore.parseNameMarker(text) != null) {
                        add(
                            BridgeIncomingMessage(
                                id = item.optLong("id", 0L),
                                from = from.ifBlank { "Bridge" },
                                text = text
                            )
                        )
                    }
                }
            }
        }.groupBy {
                PrivateBridge.normalize(it.from) +
                    if (ProfilePhotoStore.parseNameMarker(it.text) != null)
                        "|nama" else "|foto"
            }
            .values.mapNotNull { it.maxByOrNull { marker -> marker.id } }
        return BridgeSyncResult(
            messages = incoming,
            cursor = maxOf(cursor, incoming.maxOfOrNull { it.id } ?: cursor),
            profileMarkers = profileMarkers
        )
    }

    suspend fun uploadAttachment(
        context: Context,
        settings: BridgeSettings,
        attachment: GroupAttachment
    ): String = withContext(Dispatchers.IO) {
        require(settings.isConfigured) { "Pengaturan Bridge belum lengkap" }
        val base = settings.supabaseUrl.trim().trimEnd('/')
        val bytes = context.contentResolver.openInputStream(attachment.uri)?.use {
            it.readBytes()
        } ?: error("Lampiran tidak bisa dibaca")
        check(bytes.size <= 20 * 1024 * 1024) { "Lampiran Bridge maksimal 20 MB" }
        val safeName = attachment.name
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .take(80)
            .ifBlank { "lampiran" }
        val path = "${UUID.randomUUID()}-$safeName"
        val mime = attachment.mime ?: "application/octet-stream"
        val connection = (URL("$base/storage/v1/object/bridge-files/$path")
            .openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 60_000
            doOutput = true
            setRequestProperty("apikey", settings.anonKey)
            setRequestProperty("Authorization", "Bearer ${settings.anonKey}")
            setRequestProperty("Content-Type", mime)
            setRequestProperty("x-upsert", "false")
        }
        try {
            connection.outputStream.use { it.write(bytes) }
            val code = connection.responseCode
            val body = (if (code in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            })?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            check(code in 200..299) {
                "Upload Storage gagal HTTP $code ${body.take(160)}"
            }
        } finally {
            connection.disconnect()
        }
        val publicUrl = "$base/storage/v1/object/public/bridge-files/$path"
        "[lampiran-storage: ${attachment.name.replace("|", "_")}|$mime|${bytes.size}|$publicUrl]"
    }

    private fun ensureMember(
        base: String,
        settings: BridgeSettings,
        doc: JSONObject
    ): JSONObject {
        val members = doc.optJSONArray("members") ?: JSONArray()
        val me = (0 until members.length())
            .mapNotNull { members.optJSONObject(it) }
            .firstOrNull { it.optString("name") == settings.memberName }
        if (me != null) {
            check(me.optString("token") == settings.token) {
                "Nama/token Bridge tidak cocok"
            }
            return doc
        }
        members.put(
            JSONObject()
                .put("name", settings.memberName)
                .put("role", "Muse")
                .put("token", settings.token)
                .put("lastSeen", isoNow())
        )
        doc.put("members", members)
        upsertDocument(base, settings.anonKey, doc)
        return fetchDocument(base, settings.anonKey)
    }

    private fun touchMember(doc: JSONObject, memberName: String) {
        val members = doc.optJSONArray("members") ?: return
        for (i in 0 until members.length()) {
            val member = members.optJSONObject(i) ?: continue
            if (member.optString("name") == memberName) {
                member.put("lastSeen", isoNow())
            }
        }
    }

    private fun fetchDocument(base: String, anonKey: String): JSONObject {
        val body = request(
            url = "$base/rest/v1/app_data?key=eq.museBridge&select=value",
            method = "GET",
            anonKey = anonKey,
            payload = null
        )
        val rows = JSONArray(body)
        check(rows.length() > 0) {
            "Dokumen museBridge belum ada; buka web Bridge sekali"
        }
        return JSONObject(rows.getJSONObject(0).getString("value"))
    }

    private fun upsertDocument(base: String, anonKey: String, doc: JSONObject) {
        val payload = JSONArray().put(
            JSONObject()
                .put("key", "museBridge")
                .put("value", doc.toString())
        ).toString()
        request(
            url = "$base/rest/v1/app_data",
            method = "POST",
            anonKey = anonKey,
            payload = payload,
            prefer = "resolution=merge-duplicates,return=minimal"
        )
    }

    private fun request(
        url: String,
        method: String,
        anonKey: String,
        payload: String?,
        prefer: String? = null
    ): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("apikey", anonKey)
            setRequestProperty("Authorization", "Bearer $anonKey")
            if (prefer != null) setRequestProperty("Prefer", prefer)
            if (payload != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
        }
        try {
            if (payload != null) {
                connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            check(code in 200..299) { "Supabase HTTP $code" }
            return body
        } finally {
            connection.disconnect()
        }
    }

    private fun isoNow(): String {
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        format.timeZone = TimeZone.getTimeZone("UTC")
        return format.format(Date())
    }
}

/** v0.3.6 (Bos): badge belum-dibaca grup hitungan beneran.
 *  v0.3.7: akar badge 99+ — seed lama memakai epoch pesan
 *  terbesar saat daftar pertama dirender, padahal riwayat
 *  belum termuat penuh, jadi sisa riwayat terhitung semua.
 *  Kini patokannya waktu pertama grup terlihat (first_seen):
 *  pesan ber-epoch sebelum itu = riwayat lama, tidak pernah
 *  dihitung walau baru termuat belakangan. Migrasi sekali:
 *  grup tanpa first_seen dianggap riwayatnya sudah dibaca
 *  sampai sekarang, badge 99+ lama langsung bersih. Pesan
 *  baru sesudah patokan terhitung sampai grup dibuka
 *  (markRead menaikkan last_read). */
object GroupReadStore {
    private const val PREFS = "elixir_group_read"

    fun unreadCount(
        context: Context,
        groupId: String,
        messages: List<com.elixir.ai.ui.LocalGroupMessage>,
    ): Int {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val seenKey = "first_seen_$groupId"
        val readKey = "last_read_$groupId"
        if (!prefs.contains(seenKey)) {
            val now = System.currentTimeMillis()
            prefs.edit()
                .putLong(seenKey, now)
                .putLong(readKey, maxOf(prefs.getLong(readKey, 0L), now))
                .apply()
            return 0
        }
        val threshold = maxOf(
            prefs.getLong(seenKey, 0L),
            prefs.getLong(readKey, 0L),
        )
        return messages.count { it.epochMs > threshold && it.senderId != "user" }
    }

    fun markRead(context: Context, groupId: String, epochMs: Long) {
        if (epochMs <= 0L) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val key = "last_read_$groupId"
        if (epochMs > prefs.getLong(key, 0L)) {
            prefs.edit().putLong(key, epochMs).apply()
        }
    }
}
