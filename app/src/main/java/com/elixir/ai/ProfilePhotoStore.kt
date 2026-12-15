package com.elixir.ai

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.elixir.ai.ui.MuseAccount
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Foto profil per nama anggota Bridge (v1.9.173). Anggota mengganti
 * foto profilnya sendiri lewat format Bridge:
 *   [foto-profil: https://.../foto.jpg]
 * Bos juga bisa mengubah foto anggota dari app (ketuk avatar di
 * popup profil). Tersimpan lokal di HP Bos.
 *
 * v1.9.177: [revision] adalah state Compose — setiap foto berubah,
 * semua AccountAvatar (bubble grup/pribadi, daftar Chat pribadi,
 * kartu akun, popup profil) recompose dan membaca foto terbaru
 * tanpa restart app. Sebelumnya foto dibaca dari SharedPreferences
 * biasa saat komposisi, jadi marker yang diterapkan service latar
 * tidak pernah tampil di layar yang sedang terbuka.
 */
object ProfilePhotoStore {
    private const val PREFS = "muse_multi_profile_photos"
    private const val KEY = "photos_json"
    private const val KEY_APPLIED = "applied_marker_ids_json"
    private const val KEY_APPLIED_NAME = "applied_name_marker_ids_json"
    // v0.4.68: dedup unduhan marker per URL (hash), bukan per id —
    // jalur realtime/rescan memanggil applyMarker markerId 0, jadi
    // cek id tidak pernah jalan dan marker yang sama diunduh ulang
    // tiap siklus; yang gagal 404 dicoba terus dan menyampah log
    // Aktivitas (laporan Bos 2026-12-15). URL yang sudah berhasil
    // diterapkan dilewati; URL gagal permanen (HTTP 4xx) tidak
    // dicoba lagi sampai URL-nya berubah, gagal jaringan dicoba
    // lagi sesudah 6 jam.
    private const val KEY_APPLIED_URL = "applied_marker_url_json"
    private const val KEY_FAILED_URL = "failed_marker_url_json"

    var revision by mutableIntStateOf(0)
        private set

    private val markerRegex = Regex(
        """^\[(?:foto-profil|profil-foto)\s*:\s*(https?://[^\]\s]+)\]""",
        RegexOption.IGNORE_CASE
    )

    fun parseMarkerUrl(text: String): String? =
        markerRegex.find(text.trimStart())?.groupValues?.getOrNull(1)

    // v0.4.64 (Bos: anggota ganti nama sendiri lewat rt.py):
    // [nama-profil: Nama Baru] dari pengirim = nama tampilnya.
    private val nameMarkerRegex = Regex(
        """^\[nama-profil\s*:\s*([^\]\n]{1,40})\]""",
        RegexOption.IGNORE_CASE
    )

    fun parseNameMarker(text: String): String? =
        nameMarkerRegex.find(text.trimStart())?.groupValues?.getOrNull(1)
            ?.trim()?.takeIf { it.isNotBlank() }

    // v0.4.37: foto orang disimpan kunci kanonis+alias
    // (MemberIdentity), sama untuk grup dan akun. Kunci grup
    // ("grup-<id>") tetap cara lama. Baca jatuh ke varian kunci
    // lama supaya foto yang sudah tersimpan tidak hilang.
    private fun storageKey(name: String): String =
        if (name.startsWith("grup-")) PrivateBridge.normalize(name)
        else MemberIdentity.canonicalKey(name)

    private fun readKeys(name: String): List<String> =
        if (name.startsWith("grup-")) listOf(PrivateBridge.normalize(name))
        else MemberIdentity.variantKeys(name)

    fun get(context: Context, name: String): String? {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            readKeys(name).firstNotNullOfOrNull { key ->
                obj.optString(key).takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }

    /**
     * v0.4.66: akun lokal orang ini, alias nama lama dulu
     * (elixir_member_aliases: kunci nama lama -> id akun), baru
     * cocok label/detected. Satu resolusi untuk set/applyMarker/
     * applyNameMarker — sebelumnya applyMarker tidak resolve
     * alias, jadi sesudah rename (experimid -> soekarno) marker
     * foto pengirim lama tidak pernah menyentuh akun/kunci label
     * baru dan foto basi di kunci label menang saat tampil.
     */
    private fun resolveAccount(
        context: Context,
        name: String,
        accounts: List<MuseAccount>
    ): MuseAccount? {
        val aliasId = context.getSharedPreferences(
            "elixir_member_aliases", Context.MODE_PRIVATE
        ).getString(MemberIdentity.canonicalKey(name), null)
        return accounts.firstOrNull { it.id == aliasId }
            ?: accounts.firstOrNull {
                MemberIdentity.samePerson(it.label, name) ||
                    MemberIdentity.samePerson(it.detectedName.orEmpty(), name)
            }
    }

    fun set(context: Context, name: String, uriString: String) {
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val obj = runCatching {
            JSONObject(prefs.getString(KEY, null) ?: "{}")
        }.getOrDefault(JSONObject())
        if (name.startsWith("grup-")) {
            obj.put(storageKey(name), uriString)
        } else {
            // v0.4.66 dual-write alias-aware: URI yang sama ditulis
            // ke SEMUA kunci orang itu — nama ini, label akun,
            // detectedName, dan semua kunci alias ber-id akun sama.
            // Kunci terbelah (foto baru di kunci pengirim lama,
            // foto basi di kunci label baru yang dibaca duluan)
            // tidak bisa terjadi lagi, dari jalur mana pun set()
            // dipanggil (marker, foto manual Bos, migrasi rename).
            val accounts = runCatching {
                AccountRepository(context).loadAccounts()
            }.getOrDefault(emptyList())
            val matched = resolveAccount(context, name, accounts)
            val aliasPrefs = context.getSharedPreferences(
                "elixir_member_aliases", Context.MODE_PRIVATE)
            val aliasId = matched?.id ?: aliasPrefs.getString(
                MemberIdentity.canonicalKey(name), null)
            val aliasKeys = if (aliasId != null) {
                aliasPrefs.all.entries
                    .filter { it.value == aliasId }
                    .map { it.key }
            } else {
                emptyList()
            }
            val names = listOfNotNull(
                name, matched?.label, matched?.detectedName
            ) + aliasKeys
            names.flatMap { readKeys(it) }
                .filter { it.isNotBlank() }
                .distinct()
                .forEach { obj.put(it, uriString) }
        }
        prefs.edit().putString(KEY, obj.toString()).apply()
        revision++
    }

    /** v0.4.37: nama tampil diganti — foto ikut pindah kunci. */
    fun migrate(context: Context, oldName: String, newName: String) {
        if (storageKey(oldName) == storageKey(newName)) return
        val uri = get(context, oldName) ?: return
        set(context, newName, uri)
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val obj = runCatching {
            JSONObject(prefs.getString(KEY, null) ?: "{}")
        }.getOrDefault(JSONObject())
        readKeys(oldName).forEach { obj.remove(it) }
        prefs.edit().putString(KEY, obj.toString()).apply()
        revision++
    }

    private fun appliedMarkerId(context: Context, name: String, key: String = KEY_APPLIED): Long {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(key, null) ?: return 0L
        return runCatching {
            readKeys(name).maxOfOrNull { JSONObject(raw).optLong(it, 0L) } ?: 0L
        }.getOrDefault(0L)
    }

    private fun saveAppliedMarkerId(context: Context, name: String, markerId: Long, key: String = KEY_APPLIED) {
        if (markerId <= 0L) return
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val obj = runCatching {
            JSONObject(prefs.getString(key, null) ?: "{}")
        }.getOrDefault(JSONObject())
        obj.put(storageKey(name), markerId)
        prefs.edit().putString(key, obj.toString()).apply()
    }

    private fun urlHash(url: String): String =
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(url.toByteArray())
            .joinToString("") { "%02x".format(it) }
            .take(16)

    private fun readMarkerJson(context: Context, key: String): JSONObject {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(key, null) ?: return JSONObject()
        return runCatching { JSONObject(raw) }.getOrDefault(JSONObject())
    }

    private fun writeMarkerJson(context: Context, key: String, obj: JSONObject) {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(key, obj.toString()).apply()
    }

    /**
     * Terapkan marker foto profil dari pesan Bridge: unduh gambar,
     * simpan lokal, pasang ke nama pengirim + akun lokal bila cocok.
     * Panggil dari thread IO. True bila foto berubah.
     *
     * v1.9.177: unduhan memakai HttpURLConnection + User-Agent +
     * timeout + validasi gambar (sebelumnya URL.openStream() tanpa
     * header/timeout dan kegagalan ditelan diam-diam — marker
     * Pikachu dari raw.githubusercontent tidak pernah tampil).
     * Marker yang sudah pernah diterapkan (id sama/lebih lama)
     * dilewati supaya pemindaian ulang tidak menimpa foto manual Bos.
     *
     * v1.9.206 (P10): timeout dipendekkan (10/20 detik);
     * direktori avatars dipangkas (maks 40 file, hapus yang
     * >30 hari) supaya tidak tumbuh tanpa batas. JANGAN panggil
     * dari dalam mutex poll — unduhan lambat menahan seluruh
     * poll Bridge/realtime.
     *
     * v0.4.66 cache-busting: nama file unik per penerapan
     * (timestamp+marker) dan marker SELALU diunduh — cara lama
     * (nama dari hash URL, file lama dipakai ulang) membuat URL
     * yang sama menunjuk isi lama, jadi PP yang diunggah ulang
     * tidak pernah berubah di layar.
     */
    fun applyMarker(
        context: Context,
        senderName: String,
        text: String,
        markerId: Long = 0L
    ): Boolean {
        val url = parseMarkerUrl(text) ?: return false
        if (markerId > 0L && markerId <= appliedMarkerId(context, senderName)) {
            return false
        }
        // v0.4.68: dedup per URL — sudah diterapkan / gagal
        // permanen / baru gagal jaringan: lewati diam-diam.
        val hash = urlHash(url)
        val senderKey = storageKey(senderName)
        if (readMarkerJson(context, KEY_APPLIED_URL)
                .optString(senderKey) == hash
        ) {
            return false
        }
        val failedParts = readMarkerJson(context, KEY_FAILED_URL)
            .optString(senderKey).split(":")
        if (failedParts.size == 3 && failedParts[0] == hash) {
            val failedCode = failedParts[1].toIntOrNull() ?: 0
            val failedAt = failedParts[2].toLongOrNull() ?: 0L
            if (failedCode in 400..499 ||
                System.currentTimeMillis() - failedAt < 6 * 60 * 60 * 1000L
            ) {
                return false
            }
        }
        var httpCode = 0
        val result = runCatching {
            val dir = File(context.filesDir, "avatars").apply { mkdirs() }
            // v0.4.66: file unik per penerapan + selalu unduh,
            // jangan pernah pakai ulang file/URL lama (cache basi).
            val out = File(
                dir,
                "bridge_${PrivateBridge.normalize(senderName)}_" +
                    "${System.currentTimeMillis()}_$markerId.img"
            )
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 20_000
                instanceFollowRedirects = true
                useCaches = false
                setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android) Elixir"
                )
                setRequestProperty("Accept", "image/*")
                setRequestProperty("Cache-Control", "no-cache")
            }
            try {
                val code = connection.responseCode
                httpCode = code
                check(code in 200..299) { "HTTP $code" }
                connection.inputStream.use { input ->
                    out.outputStream().use { input.copyTo(it) }
                }
            } finally {
                connection.disconnect()
            }
            check(out.length() > 0L) { "gambar kosong" }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(out.absolutePath, bounds)
            check(bounds.outWidth > 0 && bounds.outHeight > 0) {
                "bukan gambar valid"
            }
            val uriString = Uri.fromFile(out).toString()
            set(context, senderName, uriString)
            saveAppliedMarkerId(context, senderName, markerId)
            val accountRepository = AccountRepository(context)
            val accounts = accountRepository.loadAccounts()
            // v0.4.66: resolusi akun sama persis applyNameMarker
            // (alias nama lama dulu) supaya avatarUri akun ikut
            // berubah sesudah rename, bukan cuma kunci pengirim.
            val matched = resolveAccount(context, senderName, accounts)
            if (matched != null) {
                accountRepository.saveAccounts(
                    accounts.map {
                        if (it.id == matched.id) it.copy(avatarUri = uriString) else it
                    }
                )
            }
            pruneAvatars(dir)
            RelayLog.add("FOTO", "foto profil $senderName diganti dari marker Bridge")
        }
        if (result.isSuccess) {
            val appliedObj = readMarkerJson(context, KEY_APPLIED_URL)
            appliedObj.put(senderKey, hash)
            writeMarkerJson(context, KEY_APPLIED_URL, appliedObj)
            val failedObj = readMarkerJson(context, KEY_FAILED_URL)
            if (failedObj.has(senderKey)) {
                failedObj.remove(senderKey)
                writeMarkerJson(context, KEY_FAILED_URL, failedObj)
            }
        }
        result.onFailure { error ->
            val failedObj = readMarkerJson(context, KEY_FAILED_URL)
            failedObj.put(
                senderKey,
                "$hash:$httpCode:${System.currentTimeMillis()}"
            )
            writeMarkerJson(context, KEY_FAILED_URL, failedObj)
            RelayLog.add(
                "FOTO",
                "gagal unduh foto profil $senderName: " +
                    (error.message ?: error.javaClass.simpleName)
            )
        }
        return result.isSuccess
    }


    /**
     * Terapkan marker [nama-profil: Nama] (v0.4.64): anggota
     * mengganti nama tampilnya sendiri lewat rt.py nama. Akun
     * lokal yang cocok (label/detected/alias nama lama) di-rename
     * persis rename manual Bos: alias nama lama -> id akun, foto +
     * gelar + label agen ikut pindah, jadi chip/kartu profil/
     * bubble/kartu akun sinkron satu kontak. Marker id yang sudah
     * diterapkan dilewati, jadi edit manual Bos yang lebih baru
     * tidak ditimpa pemindaian ulang. True bila nama berubah.
     */
    fun applyNameMarker(
        context: Context,
        senderName: String,
        text: String,
        markerId: Long = 0L
    ): Boolean {
        val newName = parseNameMarker(text) ?: return false
        if (markerId > 0L &&
            markerId <= appliedMarkerId(context, senderName, KEY_APPLIED_NAME)
        ) {
            return false
        }
        val accountRepository = AccountRepository(context)
        val accounts = accountRepository.loadAccounts()
        val aliasPrefs = context.getSharedPreferences(
            "elixir_member_aliases", Context.MODE_PRIVATE)
        val matched = resolveAccount(context, senderName, accounts)
        saveAppliedMarkerId(context, senderName, markerId, KEY_APPLIED_NAME)
        if (matched == null || matched.label == newName) return false
        accountRepository.saveAccounts(
            accounts.map {
                if (it.id == matched.id) it.copy(label = newName) else it
            }
        )
        val aliasEditor = aliasPrefs.edit()
        aliasEditor.putString(
            MemberIdentity.canonicalKey(matched.label), matched.id)
        aliasEditor.putString(
            MemberIdentity.canonicalKey(senderName), matched.id)
        matched.detectedName?.takeIf { it.isNotBlank() }?.let {
            aliasEditor.putString(MemberIdentity.canonicalKey(it), matched.id)
        }
        aliasEditor.apply()
        migrate(context, matched.label, newName)
        val titlePrefs = context.getSharedPreferences(
            "elixir_titles", Context.MODE_PRIVATE)
        val gelar = titlePrefs.all.entries.firstOrNull {
            it.value is String &&
                MemberIdentity.samePerson(it.key, matched.label)
        }?.value as? String
        if (gelar != null) {
            val editor = titlePrefs.edit()
            titlePrefs.all.keys
                .filter { MemberIdentity.samePerson(it, matched.label) }
                .forEach { editor.remove(it) }
            editor.putString(MemberIdentity.canonicalKey(newName), gelar)
            editor.apply()
        }
        runCatching {
            val agents = com.elixir.ai.ui.AgentStore.load(context)
            if (agents.any {
                    MemberIdentity.samePerson(it.accountLabel, matched.label)
                }
            ) {
                com.elixir.ai.ui.AgentStore.save(
                    context,
                    agents.map {
                        if (MemberIdentity.samePerson(
                                it.accountLabel, matched.label)
                        ) it.copy(accountLabel = newName) else it
                    }
                )
            }
        }
        revision++
        RelayLog.add(
            "NAMA", "nama profil $senderName diganti jadi $newName dari marker")
        return true
    }

    /** Pangkas direktori avatars: maks 40 file, buang yang >30 hari. */
    private fun pruneAvatars(dir: File) {
        runCatching {
            val files = dir.listFiles()?.filter { it.isFile } ?: return
            val cutoff = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000
            files.filter { it.lastModified() < cutoff }.forEach { it.delete() }
            val remaining = dir.listFiles()?.filter { it.isFile }
                ?.sortedBy { it.lastModified() } ?: return
            if (remaining.size > 40) {
                remaining.take(remaining.size - 40).forEach { it.delete() }
            }
        }
    }
}
