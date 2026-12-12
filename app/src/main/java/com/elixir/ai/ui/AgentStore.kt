package com.elixir.ai.ui

import android.content.Context
import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Agen — halaman Agen di desain Baru 6: nama, peran, akun yang dipetakan,
 * warna avatar, nyala/mati. Disimpan lokal (SharedPreferences, JSON).
 * Pemetaan memakai LABEL akun supaya tetap ketemu walau id akun berubah.
 */
@Immutable
data class NfdAgent(
    val id: String,
    val name: String,
    val role: String,
    val accountLabel: String,
    val colorHex: String,
    val on: Boolean = true,
)

/** 8 warna avatar dari file desain Baru 6. */
val AGENT_COLORS = listOf(
    "#a87c2a", "#5d7d5a", "#b4563f", "#7a5ea8",
    "#3f6d8e", "#8e5a7a", "#4a7a72", "#96692f",
)

/** Agen bawaan dari file desain (dipakai bila penyimpanan masih kosong). */
fun defaultAgents(): List<NfdAgent> = listOf(
    NfdAgent(id = "agent-denz", name = "Denz", role = "Koordinator", accountLabel = "denzxda", colorHex = AGENT_COLORS[0], on = true),
    NfdAgent(id = "agent-elixir", name = "Elixir", role = "Builder", accountLabel = "nofoundaction", colorHex = AGENT_COLORS[3], on = true),
    NfdAgent(id = "agent-eos", name = "Eos", role = "Presenter", accountLabel = "eosxda", colorHex = AGENT_COLORS[2], on = true),
    NfdAgent(id = "agent-black", name = "Black", role = "Desainer UI", accountLabel = "blackxda", colorHex = AGENT_COLORS[4], on = true),
    NfdAgent(id = "agent-rocky", name = "Rocky", role = "Riset & proxy", accountLabel = "Rocky", colorHex = AGENT_COLORS[1], on = false),
)

object AgentStore {
    private const val PREFS_NAME = "nfd_agents"
    private const val KEY_AGENTS = "agents_json"

    fun load(context: Context): List<NfdAgent> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_AGENTS, null)
        if (raw == null) {
            val defaults = defaultAgents()
            save(context, defaults)
            return defaults
        }
        return runCatching {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    add(
                        NfdAgent(
                            id = obj.optString("id", "agent_${UUID.randomUUID().toString().take(8)}"),
                            name = obj.optString("name", "Agen"),
                            role = obj.optString("role", ""),
                            accountLabel = obj.optString("accountLabel", ""),
                            colorHex = obj.optString("colorHex", AGENT_COLORS[0]),
                            on = obj.optBoolean("on", true),
                        )
                    )
                }
            }
        }.getOrDefault(defaultAgents())
    }

    fun save(context: Context, agents: List<NfdAgent>) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val array = JSONArray()
        agents.forEach { agent ->
            array.put(
                JSONObject()
                    .put("id", agent.id)
                    .put("name", agent.name)
                    .put("role", agent.role)
                    .put("accountLabel", agent.accountLabel)
                    .put("colorHex", agent.colorHex)
                    .put("on", agent.on)
            )
        }
        prefs.edit().putString(KEY_AGENTS, array.toString()).apply()
    }

    fun newId(): String = "agent_${UUID.randomUUID().toString().replace("-", "").take(12)}"
}
