package com.elixir.ai

import android.content.Context
import com.elixir.ai.ui.GroupAttachment
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** v0.4.67 (Bos: "Tambahin ajah di bikin gitu tp ngga keliatan"):
 *  antre pesan gagal kirim (realtime/Bridge) persisten, dicoba
 *  ulang otomatis diam-diam di latar sampai berhasil, urutan
 *  tetap (kepala antrean dulu). Tanpa tampilan UI apa pun.
 *  Antrean relay/Broadcast lama (RelayRunStore) tetap terpisah —
 *  ini khusus kirim pesan grup yang gagal di jaringan. */
data class OutboxEntry(
    val id: String,
    val kind: String,
    val groupId: String,
    val groupName: String,
    val text: String,
    val attachments: List<GroupAttachment>,
)

object OutboxStore {
    private const val PREFS = "elixir_outbox"
    private const val KEY = "queue_json"

    fun enqueue(
        context: Context,
        kind: String,
        groupId: String,
        groupName: String,
        text: String,
        attachments: List<GroupAttachment>,
    ) {
        val entry = OutboxEntry(
            id = UUID.randomUUID().toString(),
            kind = kind,
            groupId = groupId,
            groupName = groupName,
            text = text,
            attachments = attachments,
        )
        save(context, load(context) + entry)
    }

    fun peek(context: Context): OutboxEntry? = load(context).firstOrNull()

    fun remove(context: Context, id: String) {
        save(context, load(context).filterNot { it.id == id })
    }

    private fun load(context: Context): List<OutboxEntry> = runCatching {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null) ?: return emptyList()
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val atts = o.optJSONArray("attachments") ?: JSONArray()
                add(
                    OutboxEntry(
                        id = o.getString("id"),
                        kind = o.getString("kind"),
                        groupId = o.getString("groupId"),
                        groupName = o.optString("groupName"),
                        text = o.optString("text"),
                        attachments = buildList {
                            for (j in 0 until atts.length()) {
                                val a = atts.getJSONObject(j)
                                add(
                                    GroupAttachment(
                                        uri = Uri.parse(a.getString("uri")),
                                        name = a.optString("name"),
                                        mime = a.optString("mime").ifBlank { null },
                                        size = a.optLong("size"),
                                    )
                                )
                            }
                        },
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun save(context: Context, queue: List<OutboxEntry>) {
        runCatching {
            val arr = JSONArray()
            queue.forEach { e ->
                arr.put(
                    JSONObject()
                        .put("id", e.id)
                        .put("kind", e.kind)
                        .put("groupId", e.groupId)
                        .put("groupName", e.groupName)
                        .put("text", e.text)
                        .put(
                            "attachments",
                            JSONArray().apply {
                                e.attachments.forEach { a ->
                                    put(
                                        JSONObject()
                                            .put("uri", a.uri.toString())
                                            .put("name", a.name)
                                            .put("mime", a.mime ?: "")
                                            .put("size", a.size)
                                    )
                                }
                            }
                        )
                )
            }
            context.applicationContext
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY, arr.toString()).apply()
        }
    }
}
