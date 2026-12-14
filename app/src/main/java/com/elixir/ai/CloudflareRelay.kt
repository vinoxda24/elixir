package com.elixir.ai

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * v0.3.13: backend realtime relay Cloudflare (Worker + Durable
 * Object per room), alternatif Supabase. Dipilih dari Pengaturan >
 * Server Muse Talk > Cloudflare (prefs "elixir_server": type,
 * cf_url, cf_token). Bentuk baris pesan sama dengan Supabase
 * (id, room, sender, text, attachment) jadi RealtimeRow dan
 * parse attachment MuseRealtimeClient dipakai ulang. Id per room
 * mulai 1, karena itu cursor-nya terpisah (rt_cursor_cf_*).
 */
data class CloudflareSettings(
    val url: String = "",
    val token: String = ""
) {
    val isConfigured: Boolean get() = url.isNotBlank()
}

object RealtimeBackend {
    const val SUPABASE = "supabase"
    const val CLOUDFLARE = "cloudflare"

    /** Pengaturan Cloudflare bila Bos memilihnya di Pengaturan dan
     *  URL Worker terisi; null = jalur Supabase seperti biasa. */
    fun cloudflare(context: Context): CloudflareSettings? {
        val prefs = context.getSharedPreferences("elixir_server", Context.MODE_PRIVATE)
        if (prefs.getString("type", null) != "Cloudflare") return null
        val url = (prefs.getString("cf_url", "") ?: "").trim().trimEnd('/')
        if (url.isBlank()) return null
        return CloudflareSettings(
            url = url,
            token = (prefs.getString("cf_token", "") ?: "").trim()
        )
    }
}

object CloudflareRelayClient {

    suspend fun post(
        cf: CloudflareSettings,
        memberName: String,
        text: String,
        attachment: JSONObject? = null,
        room: String = MuseRealtimeClient.ROOM
    ): Long = withContext(Dispatchers.IO) {
        require(cf.isConfigured) { "URL Worker Cloudflare belum diisi" }
        require(memberName.isNotBlank()) { "Nama anggota belum diisi" }
        val payload = JSONObject()
            .put("room", room)
            .put("sender", memberName)
            .put("text", text)
        if (attachment != null) payload.put("attachment", attachment)
        val body = request(
            url = "${cf.url}/messages?room=${encode(room)}",
            method = "POST",
            token = cf.token,
            payload = payload.toString()
        )
        JSONObject(body).optJSONObject("row")?.optLong("id", 0L) ?: 0L
    }

    suspend fun fetchAfter(
        cf: CloudflareSettings,
        cursor: Long,
        room: String = MuseRealtimeClient.ROOM
    ): List<RealtimeRow> = withContext(Dispatchers.IO) {
        val body = request(
            url = "${cf.url}/messages?room=${encode(room)}&after=$cursor&limit=200",
            method = "GET",
            token = cf.token,
            payload = null
        )
        parseRows(body)
    }

    suspend fun fetchLatest(
        cf: CloudflareSettings,
        limit: Int = 100,
        room: String = MuseRealtimeClient.ROOM
    ): List<RealtimeRow> = withContext(Dispatchers.IO) {
        val body = request(
            url = "${cf.url}/messages?room=${encode(room)}&latest=$limit",
            method = "GET",
            token = cf.token,
            payload = null
        )
        parseRows(body)
    }

    private fun parseRows(body: String): List<RealtimeRow> {
        val array = JSONObject(body).optJSONArray("rows") ?: return emptyList()
        return (0 until array.length())
            .mapNotNull { array.optJSONObject(it)?.let { row -> MuseRealtimeClient.parseRow(row) } }
            .sortedBy { it.id }
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun request(
        url: String,
        method: String,
        token: String,
        payload: String?
    ): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10_000
            readTimeout = 15_000
            if (token.isNotBlank()) {
                setRequestProperty("Authorization", "Bearer $token")
            }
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
            check(code in 200..299) { "Cloudflare HTTP $code ${body.take(160)}" }
            return body
        } finally {
            connection.disconnect()
        }
    }
}

/**
 * Satu WebSocket relay Cloudflare untuk satu room (Durable Object
 * per room di server). onRow untuk tiap {type:"message",row};
 * heartbeat mengirim {"type":"ping"}; onDisconnected sekali saja
 * supaya service fallback poll + reconnect seperti Supabase.
 */
class CloudflareRelaySocket(
    private val cf: CloudflareSettings,
    private val room: String,
    private val onRow: (RealtimeRow) -> Unit,
    private val onDisconnected: (String) -> Unit
) {
    private val client = OkHttpClient.Builder()
        .pingInterval(30, TimeUnit.SECONDS)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()
    private val closed = AtomicBoolean(false)
    private val disconnectNotified = AtomicBoolean(false)
    @Volatile
    private var webSocket: WebSocket? = null

    fun connect() {
        val wsBase = cf.url.trim().trimEnd('/')
            .replaceFirst("https://", "wss://")
            .replaceFirst("http://", "ws://")
        val roomParam = URLEncoder.encode(room, "UTF-8")
        val tokenParam = URLEncoder.encode(cf.token, "UTF-8")
        val request = Request.Builder()
            .url("$wsBase/ws?room=$roomParam&token=$tokenParam")
            .apply {
                if (cf.token.isNotBlank()) {
                    header("Authorization", "Bearer ${cf.token}")
                }
            }
            .build()
        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                val message = runCatching { JSONObject(text) }.getOrNull() ?: return
                if (message.optString("type") == "message") {
                    message.optJSONObject("row")
                        ?.let { MuseRealtimeClient.parseRow(it) }
                        ?.let(onRow)
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                notifyDisconnected(t.message ?: t.javaClass.simpleName)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                notifyDisconnected("tertutup $code $reason".trim())
            }
        })
    }

    fun heartbeat(): Boolean {
        val socket = webSocket ?: return false
        return socket.send("""{"type":"ping"}""")
    }

    fun close() {
        if (!closed.compareAndSet(false, true)) return
        runCatching { webSocket?.close(1000, "berhenti") }
        webSocket = null
        client.dispatcher.executorService.shutdown()
    }

    private fun notifyDisconnected(reason: String) {
        if (closed.get()) return
        if (disconnectNotified.compareAndSet(false, true)) {
            onDisconnected(reason)
        }
    }
}
