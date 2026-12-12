package com.elixir.ai

import android.content.Context
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Codex API Fosta (OpenAI-compatible) — key milik user, disimpan di prefs elixir_fosta. */
object FostaClient {
    const val BASE = "https://codex.fosta.app/v1"
    val MODELS = listOf(
        "gpt-6.3-astra", "gpt-6.2-sol", "gpt-6.2-astra", "gpt-6-luna",
        "claude-opus-5-5", "claude-sonnet-5", "claude-fable-5-1",
    )
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .build()

    fun prefs(context: Context) =
        context.getSharedPreferences("elixir_fosta", Context.MODE_PRIVATE)

    fun apiKey(context: Context): String = prefs(context).getString("api_key", "") ?: ""
    fun model(context: Context): String =
        prefs(context).getString("model", "gpt-6.2-sol") ?: "gpt-6.2-sol"

    fun save(context: Context, apiKey: String, model: String) {
        prefs(context).edit().putString("api_key", apiKey.trim())
            .putString("model", model).apply()
    }

    /** Tes koneksi: GET /models. Balik jumlah model. */
    fun test(apiKey: String): Int {
        val req = Request.Builder().url("$BASE/models")
            .header("Authorization", "Bearer ${apiKey.trim()}").build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string() ?: ""
            require(resp.isSuccessful) { "Fosta menjawab ${resp.code}" }
            return JSONObject(body).optJSONArray("data")?.length() ?: 0
        }
    }

    /** Chat satu putaran. Balik teks jawaban. */
    fun chat(apiKey: String, model: String, prompt: String): String {
        val payload = JSONObject()
            .put("model", model)
            .put("messages", JSONArray().put(
                JSONObject().put("role", "user").put("content", prompt)
            ))
        val req = Request.Builder().url("$BASE/chat/completions")
            .header("Authorization", "Bearer ${apiKey.trim()}")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string() ?: ""
            require(resp.isSuccessful) { "Fosta menjawab ${resp.code}: ${body.take(160)}" }
            val choices = JSONObject(body).optJSONArray("choices")
            val text = choices?.optJSONObject(0)?.optJSONObject("message")
                ?.optString("content") ?: ""
            require(text.isNotBlank()) { "Fosta balas kosong" }
            return text
        }
    }
}
