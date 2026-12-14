package com.elixir.ai

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Keadaan satu lari rotasi / Mode Otomatis yang sedang berjalan.
 * Disimpan ke SharedPreferences setiap giliran selesai (dan saat lari
 * dimulai) supaya lari bisa dilanjutkan bila proses mati — mis. aplikasi
 * digeser dari recents — dan service restart (START_STICKY).
 *
 * v1.9.82: mesin rotasi pindah dari MainActivity ke AutoRelayService.
 */
data class RelayRun(
    val groupId: String,
    val groupName: String,
    /** "relay" (rotasi manual) atau "auto" (Mode Otomatis). */
    val mode: String,
    val qaMode: Boolean,
    val triggerText: String,
    /** URI lampiran pemicu sebagai string (v1.9.178: bisa banyak);
     *  setelah proses mati izin baca URI ikut mati, jadi lari lanjutan
     *  jalan teks saja (dicatat di log). */
    val triggerAttachmentUris: List<String> = emptyList(),
    /** Jumlah putaran (mode relay; qaMode selalu 1). */
    val rounds: Int,
    /** Batas giliran (mode auto). */
    val maxTurns: Int,
    /** Jeda detik antar lari (mode auto). */
    val delaySec: Int,
    /** Posisi lanjut: putaran saat ini (1-based). */
    val currentRound: Int,
    /** Posisi lanjut: indeks anggota dalam putaran saat ini. */
    val memberIndex: Int,
    /** Transkrip lari berjalan ("Kamu"/label anggota -> teks). */
    val transcript: List<Pair<String, String>>,
    /** Jumlah entri transkrip yang sudah dilihat tiap akun (id akun -> jumlah). */
    val seenCount: Map<String, Int>,
    /** Giliran anggota yang sudah selesai (mode auto). */
    val turnsUsed: Int,
    /** Pesan sistem "Rotasi dimulai / Otomatis rotasi..." sudah dikirim. */
    val startMessageSent: Boolean,
    val startedAt: Long,
    /** Lari ini hasil lanjut dari penyimpanan (bukan mulai baru). */
    val resumed: Boolean = false
) {
    val isAuto: Boolean get() = mode == MODE_AUTO

    companion object {
        const val MODE_RELAY = "relay"
        const val MODE_AUTO = "auto"
    }
}

/** Penyimpanan satu lari aktif + antrean lari berikutnya
 *  (SharedPreferences, JSON via org.json).
 *
 *  v0.4.18 (Bos: "brocast Blm bener"): antrean Broadcast/chat pribadi
 *  dulu hanya di RAM MainActivity (pendingPrivateTriggers) dan
 *  dilanjutkan receiver Activity saat lari selesai. Begitu Activity
 *  mati/digeser atau siaran selesai terlewat, antrean hilang diam-diam:
 *  pesan tampil lokal tapi tidak pernah terkirim ke akun tujuan.
 *  Sekarang antrean persisten di sini dan AutoRelayService sendiri
 *  yang melanjutkan ke lari berikutnya sampai habis. */
object RelayRunStore {
    private const val PREFS_NAME = "muse_multi_relay_run"
    private const val KEY_RUN = "run_json"
    private const val KEY_QUEUE = "queue_json"

    /** v0.4.19 (Bos: "Kasih tanda kalo pesan antre"): lari yang
     *  pesannya belum terkirim — antrean + lari aktif yang giliran
     *  pertamanya belum selesai. Observable supaya bubble/preview
     *  berubah sendiri begitu relay jalan, tanpa keluar-masuk chat. */
    private val _pendingRuns = MutableStateFlow<List<RelayRun>>(emptyList())
    val pendingRuns: StateFlow<List<RelayRun>> = _pendingRuns

    fun refreshPending(context: Context) {
        val active = load(context)?.takeIf {
            it.triggerText.isNotBlank() && it.memberIndex == 0 &&
                it.currentRound == 1 && it.turnsUsed == 0
        }
        _pendingRuns.value = listOfNotNull(active) + loadQueue(context)
    }

    private fun runToJson(run: RelayRun): JSONObject {
        val obj = JSONObject()
            .put("groupId", run.groupId)
            .put("groupName", run.groupName)
            .put("mode", run.mode)
            .put("qaMode", run.qaMode)
            .put("triggerText", run.triggerText)
            .put("triggerAttachmentUris", JSONArray(run.triggerAttachmentUris))
            .put("rounds", run.rounds)
            .put("maxTurns", run.maxTurns)
            .put("delaySec", run.delaySec)
            .put("currentRound", run.currentRound)
            .put("memberIndex", run.memberIndex)
            .put("turnsUsed", run.turnsUsed)
            .put("startMessageSent", run.startMessageSent)
            .put("startedAt", run.startedAt)
        val transcript = JSONArray()
        run.transcript.forEach { (label, text) ->
            transcript.put(JSONObject().put("label", label).put("text", text))
        }
        obj.put("transcript", transcript)
        val seen = JSONObject()
        run.seenCount.forEach { (id, count) -> seen.put(id, count) }
        obj.put("seenCount", seen)
        return obj
    }

    fun save(context: Context, run: RelayRun) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_RUN, runToJson(run).toString()).apply()
        refreshPending(context)
    }

    private fun runFromJson(obj: JSONObject): RelayRun {
            val transcript = buildList {
                val arr = obj.optJSONArray("transcript") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val entry = arr.getJSONObject(i)
                    add(entry.optString("label", "Kamu") to entry.optString("text", ""))
                }
            }
            val seenCount = buildMap {
                val seen = obj.optJSONObject("seenCount") ?: JSONObject()
                val keys = seen.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    put(key, seen.optInt(key, 0))
                }
            }
            return RelayRun(
                groupId = obj.getString("groupId"),
                groupName = obj.optString("groupName", "Grup"),
                mode = obj.optString("mode", RelayRun.MODE_RELAY),
                qaMode = obj.optBoolean("qaMode", false),
                triggerText = obj.optString("triggerText", ""),
                triggerAttachmentUris = run {
                    val arr = obj.optJSONArray("triggerAttachmentUris")
                    if (arr != null) {
                        buildList(arr.length()) {
                            for (i in 0 until arr.length()) {
                                arr.optString(i).takeIf { it.isNotEmpty() }?.let { add(it) }
                            }
                        }
                    } else {
                        listOfNotNull(
                            obj.optString("triggerAttachmentUri").takeIf { it.isNotEmpty() }
                        )
                    }
                },
                rounds = obj.optInt("rounds", 1),
                maxTurns = obj.optInt("maxTurns", 50),
                delaySec = obj.optInt("delaySec", 15),
                currentRound = obj.optInt("currentRound", 1),
                memberIndex = obj.optInt("memberIndex", 0),
                transcript = transcript,
                seenCount = seenCount,
                turnsUsed = obj.optInt("turnsUsed", 0),
                startMessageSent = obj.optBoolean("startMessageSent", false),
                startedAt = obj.optLong("startedAt", 0L)
            )
    }

    fun load(context: Context): RelayRun? {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_RUN, null) ?: return null
        return runCatching { runFromJson(JSONObject(raw)) }.getOrNull()
    }

    /** Antrean lari berikutnya (Broadcast ke banyak akun berurutan). */
    fun loadQueue(context: Context): List<RelayRun> {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_QUEUE, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    runCatching { runFromJson(arr.getJSONObject(i)) }
                        .getOrNull()?.let { add(it) }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveQueue(context: Context, queue: List<RelayRun>) {
        val arr = JSONArray()
        queue.forEach { arr.put(runToJson(it)) }
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_QUEUE, arr.toString()).apply()
        refreshPending(context)
    }

    /** Masukkan lari ke antrean. Teks+grup yang sama yang sudah
     *  berjalan/terantre tidak didobel (Broadcast ulang saat antrean
     *  belum jalan tidak menggandakan kiriman). True bila masuk. */
    @Synchronized
    fun enqueue(context: Context, run: RelayRun): Boolean {
        if (isQueuedOrRunning(context, run.groupId, run.triggerText)) return false
        saveQueue(context, loadQueue(context) + run)
        return true
    }

    fun isQueuedOrRunning(context: Context, groupId: String, triggerText: String): Boolean {
        val active = load(context)
        if (active != null && active.groupId == groupId &&
            active.triggerText == triggerText
        ) return true
        return loadQueue(context).any {
            it.groupId == groupId && it.triggerText == triggerText
        }
    }

    /** Ambil lari antrean terdepan (dan hapus dari antrean). */
    @Synchronized
    fun dequeueNext(context: Context): RelayRun? {
        val queue = loadQueue(context)
        if (queue.isEmpty()) return null
        saveQueue(context, queue.drop(1))
        return queue.first()
    }

    fun clearQueue(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().remove(KEY_QUEUE).apply()
        refreshPending(context)
    }

    fun clear(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().remove(KEY_RUN).apply()
        refreshPending(context)
    }
}
