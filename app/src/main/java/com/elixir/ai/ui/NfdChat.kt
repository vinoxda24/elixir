package com.elixir.ai.ui

import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.layout.layout
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import com.elixir.ai.R
import androidx.compose.material3.Text
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.widget.Toast
import java.util.Calendar
import android.os.Build
import com.elixir.ai.BridgeQuote
import com.elixir.ai.TeamStore
import dev.chrisbanes.haze.haze
import dev.chrisbanes.haze.hazeChild
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

// v0.4.11 (Bos: anggota duplikat FerDo/Fer do, Eosxda/eosxda,
// Blackxda/blackxda, vinoxda_9/vinoxda9): kunci kanonis nama =
// huruf+angka saja, lowercase. Spasi/underscore/kapital beda tetap
// orang yang sama; label akun (pertama) jadi nama tampil + @mention.
// v0.4.37: kunci kanonis satu sumber di MemberIdentity, dipakai
// chip/gelar/foto/kartu profil/kartu akun — ubah di grup berubah
// di akun dan sebaliknya.
internal fun canonicalMemberKey(label: String): String =
    com.elixir.ai.MemberIdentity.canonicalKey(label)

internal fun dedupMemberLabels(labels: List<String>): List<String> =
    labels.filter { it.isNotBlank() }.distinctBy { canonicalMemberKey(it) }

// v0.4.23 (Bos: klik PP vinoxda_9 tidak ada Buka akun karena di
// grup tercatat vinoxda9): cocokkan label anggota grup ke akun
// lokal secara KANONIS, bukan persis. vinoxda_9=vinoxda9,
// FerDo="Fer do", Eosxda=eosxda, Blackxda=blackxda. Alias nama
// beda total yang tercatat: Rocky=skyzthz (juga lewat nama agen
// yang accountLabel-nya menunjuk akun itu).
internal fun accountForMemberLabel(
    accounts: List<MuseAccount>,
    label: String,
    agents: List<NfdAgent> = emptyList(),
    // v0.4.42: alias nama lama -> id akun (dicatat saat rename
    // kontak) supaya nama pengirim lama tetap orang yang sama
    // sesudah Bos ganti nama kontak jadi nama beda total.
    aliases: Map<String, String> = emptyMap(),
): MuseAccount? {
    val key = canonicalMemberKey(label)
    if (key.isBlank()) return null
    aliases[key]?.let { id -> accounts.firstOrNull { it.id == id }?.let { return it } }
    accounts.firstOrNull { canonicalMemberKey(it.label) == key }?.let { return it }
    agents.firstOrNull {
        canonicalMemberKey(it.name) == key || canonicalMemberKey(it.accountLabel) == key
    }?.let { agent ->
        accounts.firstOrNull {
            canonicalMemberKey(it.label) == canonicalMemberKey(agent.accountLabel)
        }?.let { return it }
    }
    val aliasKey = mapOf("rocky" to "skyzthz", "skyzthz" to "rocky", "experimid" to "xpermind", "xpermind" to "experimid")[key] ?: return null
    return accounts.firstOrNull { canonicalMemberKey(it.label) == aliasKey }
}

// ======================================================================
// HALAMAN OBROLAN — file desain Baru 6 (.chat-shell).
// Pesan dikirim lewat chat pribadi agen (relay satu anggota, nyata).
// ======================================================================

@Composable
fun ObrolanPage(
    agents: List<NfdAgent>,
    accounts: List<MuseAccount>,
    groups: List<LocalGroup>,
    groupMessages: List<LocalGroupMessage>,
    onSendAgentMessage: (NfdAgent, String) -> Unit,
    onRunDiscussion: (String) -> Unit,
    onClearAgentLog: (NfdAgent) -> Unit,
    onOpenGlassLab: () -> Unit = {},
    searchQuery: String = "",
) {
    val p = NfdColors
    var activePeer by remember { mutableStateOf(0) }
    var input by remember { mutableStateOf("") }
    val notices = remember { mutableStateListOf<String>() }
    // v0.1.8: pencarian top bar — filter daftar agen by nama/peran.
    // activePeer tetap indeks ke daftar penuh (klik memakai indexOf).
    val shownAgents = agents.filter {
        searchQuery.isBlank() ||
            it.name.contains(searchQuery, ignoreCase = true) ||
            it.role.contains(searchQuery, ignoreCase = true)
    }
    val activeAgent = agents.getOrNull(activePeer.coerceIn(0, (agents.size - 1).coerceAtLeast(0)))
    val activeAccount = activeAgent?.let { agent ->
        accounts.firstOrNull { canonicalMemberKey(it.label) == canonicalMemberKey(agent.accountLabel) }
    }
    val privateGroup = activeAccount?.let { acc ->
        groups.firstOrNull { it.privateAccountId == acc.id }
    }
    val logMessages = privateGroup?.let { g ->
        groupMessages.filter { it.groupId == g.id }
    } ?: emptyList()

    Column(
        // Ruang di bawah dock kaca melayang (v0.1.3: 150dp — setinggi dock + jarak
        // aman): composer di dasar kartu tidak boleh ketutup dock.
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = 150.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GlassCard(shape = RoundedCornerShape(16.dp)) {
            Column {
                // Daftar agen (horizontal di HP — file: .chat-side mobile).
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    shownAgents.forEach { agent ->
                        val index = agents.indexOf(agent)
                        val on = index == activePeer
                        val color = hexColor(agent.colorHex)
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .then(
                                    // v0.1.12: baris agen aktif ikut Glass Lab.
                                    if (on) Modifier.nfdGlass(RoundedCornerShape(16.dp), p.glassStrong)
                                    else Modifier
                                )
                                .clickable { activePeer = index }
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(color)
                                    .border(1.dp, Color.White.copy(alpha = 0.55f), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = agent.name.take(2).uppercase(),
                                    fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp, color = Color.White,
                                )
                            }
                            if (on) {
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = agent.name,
                                        fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp, color = p.ink,
                                    )
                                    Text(
                                        text = agent.role,
                                        fontFamily = NeueEinstellung, fontSize = 12.sp, color = p.inkSoft,
                                    )
                                }
                            }
                        }
                    }
                }
                // Peralatan.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    NfdButton(
                        text = "Diskusi antar agen",
                        solid = true,
                        onClick = {
                            val topic = input.ifBlank { "urutan rilis dan uji isolasi berikutnya" }
                            onRunDiscussion(topic)
                            notices.add("Diskusi dimulai — balasan agen muncul di halaman Grup.")
                            input = ""
                        },
                    )
                    NfdButton(
                        text = "Bersihkan log",
                        onClick = {
                            activeAgent?.let { onClearAgentLog(it) }
                            notices.clear()
                        },
                    )
                }
                // Sebutan @agen.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    agents.filter { it.on }.forEach { agent ->
                        NfdChip(
                            text = "@${agent.name}",
                            on = false,
                            onClick = {
                                activePeer = agents.indexOf(agent)
                                input = "@${agent.name} "
                            },
                        )
                    }
                }
                // Log obrolan — SATU scrollable vertikal layar ini
                // (perbaikan crash v0.1.1): LazyColumn berbatas
                // weight(1f), BUKAN Column verticalScroll bersarang
                // di dalam LazyColumn luar (itu yang meledak dengan
                // "infinity maximum height constraints").
                val logListState = rememberLazyListState()
                val logCount = if (activeAgent == null) 1 else
                    1 + notices.size + logMessages.size + if (!activeAgent.on) 1 else 0
                LaunchedEffect(logMessages.size, notices.size, activeAgent?.id, activeAgent?.on) {
                    if (logCount > 0) logListState.scrollToItem(logCount - 1)
                }
                LazyColumn(
                    state = logListState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(11.dp),
                    contentPadding = PaddingValues(bottom = 8.dp),
                ) {
                    if (activeAgent == null) {
                        item {
                            MessageBubble(from = null, text = "Belum ada agen. Tambah agen dulu di halaman Agen.", me = false, sys = true)
                        }
                    } else {
                        item {
                            MessageBubble(
                                from = null,
                                text = "Ruang obrolan agen. Pesanmu dijawab ${activeAgent.name} lewat sesi akun ${activeAgent.accountLabel}.",
                                me = false, sys = true,
                            )
                        }
                        items(notices) { notice ->
                            MessageBubble(from = null, text = notice, me = false, sys = true)
                        }
                        items(logMessages, key = { it.id }) { msg ->
                val me = msg.senderId == "user"
                            val sys = msg.senderId == "system"
                            Box(modifier = Modifier.fillMaxWidth()) {
                                MessageBubble(
                                    from = if (sys) null else accountForMemberLabel(accounts, msg.senderLabel, agents)?.label ?: msg.senderLabel,
                                    text = msg.text,
                                    me = me,
                                    sys = sys,
                                    fromColor = agents.firstOrNull {
                                        canonicalMemberKey(it.accountLabel) == canonicalMemberKey(msg.senderLabel) || canonicalMemberKey(it.name) == canonicalMemberKey(msg.senderLabel)
                                    }?.let { hexColor(it.colorHex) },
                                    modifier = Modifier.align(if (me) Alignment.CenterEnd else Alignment.CenterStart),
                                )
                            }
                        }
                        if (!activeAgent.on) {
                            item {
                                MessageBubble(
                                    from = null,
                                    text = "${activeAgent.name} sedang mati — nyalakan dulu di halaman Agen.",
                                    me = false, sys = true,
                                )
                            }
                        }
                    }
                }
                // Composer.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    NfdField(
                        value = input,
                        onValueChange = { input = it },
                        placeholder = "Tulis pesan untuk ${activeAgent?.name ?: "agen"}…",
                        modifier = Modifier.weight(1f),
                    )
                    NfdButton(
                        text = "Kirim",
                        solid = true,
                        onClick = {
                            val text = input.trim()
                            if (text.isBlank() || activeAgent == null) return@NfdButton
                            val mention = Regex("^@(\\S+)\\s*").find(text)
                            val target = mention?.let { m ->
                                agents.firstOrNull { it.name.equals(m.groupValues[1], ignoreCase = true) }
                            } ?: activeAgent
                            val clean = mention?.let { text.removePrefix(it.value) }?.ifBlank { text } ?: text
                            onSendAgentMessage(target, clean)
                            input = ""
                        },
                    )
                }
            }
        }
    }
}

// ======================================================================
// HALAMAN AKTIVITAS — grafik 7 hari + umpan kejadian.
// ======================================================================

@Composable
fun AktivitasPage(
    accounts: List<MuseAccount>,
    agents: List<NfdAgent>,
    groupMessages: List<LocalGroupMessage>,
    dailyActivity: List<DailyActivityPoint>,
    feedItems: List<FeedItem>,
    telemetry: HomeTelemetry? = null,
    onOpenGlassLab: () -> Unit = {},
    searchQuery: String = "",
    onSyncQuotas: () -> Unit = {},
    onOpenObrolan: () -> Unit = {},
    onExportBackup: () -> Unit = {},
    onSetWebViewPower: (Boolean) -> Unit = {},
) {
    val p = NfdColors
    val webViewCtx = androidx.compose.ui.platform.LocalContext.current
    var webViewOn by remember {
        mutableStateOf(com.elixir.ai.WebViewPowerStore.isEnabled(webViewCtx))
    }
    // v0.1.8: pencarian top bar — filter umpan kejadian by teks/pengirim.
    val shownFeed = feedItems.filter {
        searchQuery.isBlank() ||
            it.text.contains(searchQuery, ignoreCase = true) ||
            it.who.contains(searchQuery, ignoreCase = true)
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // v0.1.7: judul halaman + gerigi Lab Kaca di depannya
        // (perintah Bos) — seperti judul di halaman lain.
        // Kartu statistik TETAP ADA di halaman Aktivitas (koreksi Bos):
        // 4 kartu di atas, lalu grafik 7 hari, lalu umpan kejadian.
        // v0.1.6: judul "Aktivitas tujuh hari" + subtitle-nya DIHAPUS
        // (perintah Bos, screenshot 19476_90_fd58.jpg) — grafik 7
        // hari di bawahnya TETAP ada.
        // v0.4.61 (Bos: "Seharusnya alat bantu tols di atas"):
        // Alat bantu paling atas, di atas kartu statistik.
        // Alat bantu (spek drawer): grid 2, kartu radius 22.
        Text(
            text = "Alat bantu",
            fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
            fontSize = 15.2.sp, color = p.ink,
        )
        val tools = listOf(
            Triple(painterResource(R.drawable.ic_dz_rotate), "Sinkron kuota", onSyncQuotas),
            Triple(painterResource(R.drawable.ic_dz_message_square), "Obrolan agen", onOpenObrolan),
            Triple(painterResource(R.drawable.ic_dz_sliders), "Glass Lab", onOpenGlassLab),
            Triple(painterResource(R.drawable.ic_dz_download), "Backup", onExportBackup),
        )
        tools.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { (icon, label, action) ->
                    GlassCard(
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1f),
                        onClick = action,
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Icon(
                                painter = icon,
                                contentDescription = label,
                                tint = p.gold2,
                                modifier = Modifier.size(24.dp),
                            )
                            Spacer(modifier = Modifier.height(9.dp))
                            Text(
                                text = label,
                                fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                                fontSize = 14.88.sp, color = p.ink, maxLines = 1,
                            )
                        }
                    }
                }
                if (row.size < 2) Spacer(modifier = Modifier.weight(1f))
            }
        }
        // v0.4.67 (Bos: "Tambahin di tols"): saklar on/off WebView.
        // Off = semua WebView akun dibekuin, on = dibangunin lagi.
        GlassCard(shape = RoundedCornerShape(16.dp)) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_dz_gauge),
                    contentDescription = "WebView",
                    tint = p.gold2,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "WebView",
                        fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                        fontSize = 14.88.sp, color = p.ink, maxLines = 1,
                    )
                    Text(
                        text = if (webViewOn) "Semua WebView akun jalan" else "Semua WebView dibekuin",
                        fontFamily = NeueEinstellung,
                        fontSize = 12.sp, color = p.inkSoft, maxLines = 1,
                    )
                }
                PillSwitch(
                    checked = webViewOn,
                    onCheckedChange = {
                        webViewOn = it
                        onSetWebViewPower(it)
                    },
                )
            }
        }
        // v0.4.62 urutan final Bos: Tools, Rincian (Sesi),
        // Statistik aktivitas, Grafik.
        // Kartu Sesi (telemetri lokal — WebView hangat, cookie, RAM).
        telemetry?.let { t ->
            GlassCard(shape = RoundedCornerShape(16.dp)) {
                Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                    Text(
                        text = "Sesi",
                        fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                        fontSize = 18.sp, color = p.ink,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    SessionRow(label = "WebView hangat", value = "${t.warmWebViewCount}")
                    SessionRow(label = "Profil ber-cookie", value = "${t.cookieProfileCount}")
                    SessionRow(label = "Versi WebView", value = t.webViewVersion)
                    SessionRow(label = "RAM app", value = "${t.appHeapUsedMb} / ${t.appHeapMaxMb} MB")
                    SessionRow(label = "RAM perangkat", value = "${t.deviceRamPercent}% terpakai")
                    SessionRow(
                        label = "muse.ai",
                        value = when (t.museOnline) { true -> "online"; false -> "offline"; null -> "—" },
                    )
                }
            }
        }
        StatsRow(accounts = accounts, agents = agents, groupMessages = groupMessages)
        // Grafik (file: .chart-card).
        // v0.4.61 (Bos: "Kebalik acak acakan"): dulu Row tinggi
        // tetap 130dp, kolom tertinggi (angka+batang 92+label)
        // lewat dari itu jadi kepotong/geser dan label tidak
        // pas di bawah batangnya. Sekarang tiap kolom sama
        // tinggi: angka tetap, area batang tetap 92dp batang
        // nempel bawah, label hari tepat di bawah batang.
        // Urutan data kronologis 7 hari terakhir, hari ini
        // paling kanan.
        GlassCard(shape = RoundedCornerShape(16.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val points = dailyActivity.takeLast(7)
                val max = points.maxOfOrNull { it.count }?.coerceAtLeast(1) ?: 1
                points.forEach { point ->
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = "${point.count}",
                            fontFamily = NeueEinstellung, fontSize = 12.sp, color = p.ink,
                            maxLines = 1,
                        )
                        Spacer(modifier = Modifier.height(7.dp))
                        Box(
                            modifier = Modifier.height(92.dp).fillMaxWidth(),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.85f)
                                    .height((point.count.toFloat() / max * 92).dp.coerceAtLeast(4.dp))
                                    .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp, bottomStart = 5.dp, bottomEnd = 5.dp))
                                    .nfdGlass(
                                        RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp, bottomStart = 5.dp, bottomEnd = 5.dp),
                                        Color.White.copy(alpha = 0.55f),
                                        minTintAlpha = 0.35f,
                                    )
                                    .border(1.dp, p.edgeSoft, RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp, bottomStart = 5.dp, bottomEnd = 5.dp)),
                            )
                        }
                        Spacer(modifier = Modifier.height(7.dp))
                        Text(
                            text = point.dayLabel,
                            fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp, color = p.inkSoft,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        // Umpan (file: .feed-card).
        GlassCard(shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)) {
                if (shownFeed.isEmpty()) {
                    Text(
                        text = "Belum ada kejadian.",
                        fontFamily = NeueEinstellung, fontSize = 15.sp, color = p.inkSoft,
                        modifier = Modifier.padding(vertical = 10.dp),
                    )
                }
                shownFeed.forEachIndexed { index, item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                    ) {
                        Text(
                            text = item.time,
                            fontFamily = NeueEinstellung, fontSize = 12.sp, color = p.gold,
                            modifier = Modifier.width(44.dp),
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        androidx.compose.foundation.layout.Column(modifier = Modifier.weight(1f)) {
                            Row {
                                Text(
                                    text = item.who,
                                    fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp, color = p.ink,
                                )
                                Text(
                                    text = " ${item.text}",
                                    fontFamily = NeueEinstellung, fontSize = 14.sp, color = p.ink,
                                    lineHeight = 20.sp,
                                )
                            }
                        }
                    }
                    if (index < feedItems.lastIndex) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(p.edgeSoft),
                        )
                    }
                }
            }
        }
        // Ruang di bawah dock kaca melayang (v0.1.3: 150dp — dock ~76dp + gesture bar + jarak aman, supaya item terakhir bisa di-scroll sampai terlihat utuh DI ATAS dock; dock sendiri tidak diubah).
        Spacer(modifier = Modifier.height(28.dp))
    }
}

// ======================================================================
// LAYAR CHAT GRUP (penuh) — dibuka dari kartu grup.
// ======================================================================

// v0.1.8: pilihan menu lampiran di composer chat grup (tombol "+").
enum class GroupAttachAction { CAMERA, PHOTO, VIDEO, AUDIO, FILE, POLL }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NfdGroupChat(
    group: LocalGroup,
    messages: List<LocalGroupMessage>,
    accounts: List<MuseAccount>,
    agents: List<NfdAgent>,
    relayRunning: Boolean,
    relayStatusText: String,
    onBack: () -> Unit,
    onSend: (String, LocalGroupMessage?) -> Unit,
    onToggleQa: (Boolean) -> Unit,
    onChangeGroupPhoto: (LocalGroup) -> Unit = {},
    onChangeSenderPhoto: (String) -> Unit = {},
    onEditMessage: (LocalGroupMessage, String) -> Unit = { _, _ -> },
    onDeleteMessage: (LocalGroupMessage) -> Unit = {},
    onStopRelay: () -> Unit,
    /** v0.1.8: kirim marker fitur tim (pin/polling) — MainActivity
     *  merutekan ke Bridge bila diatur + realtime bila mode SKY,
     *  supaya anggota lain menerima pin/polling Bos. */
    onSendMarkerText: (String) -> Unit = {},
    /** v0.1.8: lampiran yang sudah dipilih (tombol "+") tapi belum
     *  dikirim — ditampilkan sebagai chip di atas composer. */
    pendingAttachments: List<GroupAttachment> = emptyList(),
    onRemoveAttachment: (GroupAttachment) -> Unit = {},
    onAttachAction: (GroupAttachAction) -> Unit = {},
    onCreatePoll: (String, List<String>) -> Unit = { _, _ -> },
    /** v0.4.21: hapus poling (tekan lama kartu) — MainActivity
     *  menghapus dari TeamStore + mengirim marker deleted. */
    onDeletePoll: (String) -> Unit = {},
    /** v0.1.6: kontrol grup pindah dari kartu daftar ke layar chat
     *  (tab Grup kini ringkas ala Muse Multi; kontrol tinggal di
     *  chat seperti GroupChatView Muse Multi). */
    onSetTransportMode: (String) -> Unit = {},
    onSetRelayRounds: (Int) -> Unit = {},
    onStartAutoMode: () -> Unit = {},
    onStopAutoMode: () -> Unit = {},
    onRunQa: (String) -> Unit = {},
    autoRunning: Boolean = false,
    /** v0.1.1 "buka pesan di peringkatnya": id pesan tujuan lompat
     *  (dari notifikasi mention / ketukan kutipan / pratinjau grup).
     *  Null = perilaku lama, buka di pesan terakhir. */
    scrollToMessageId: String? = null,
    onScrollToMessageConsumed: () -> Unit = {},
    /** Elixir v0.2.0: kartu profil anggota — tombol Buka akun. */
    onOpenAccount: (MuseAccount) -> Unit = {},
    // v0.4.37: kartu profil ngikutin kartu akun, ubah di grup
    // berubah di akun (foto/nama/gelar satu data).
    onChangeAccountPhoto: (MuseAccount) -> Unit = {},
    onRenameMember: (MuseAccount, String) -> Unit = { _, _ -> },
    onSetMemberTitle: (MuseAccount, String) -> Unit = { _, _ -> },
) {
    val p = NfdColors
    val buzzCtx = androidx.compose.ui.platform.LocalContext.current
    val lab = LocalGlassLab.current
    // v0.1.8: chat grup ikut punya SUMBER Haze — sebelumnya tidak
    // ada Modifier.haze di layar ini sama sekali, jadi semua
    // permukaan kaca di chat grup tidak pernah bisa blur.
    val hazeState = LocalHazeState.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val listState = rememberLazyListState()
    val lastReadAtOpen = remember(group.id) { context.getSharedPreferences("elixir_group_read", android.content.Context.MODE_PRIVATE).getLong("last_read_" + group.id, 0L) }
    LaunchedEffect(listState.firstVisibleItemIndex, group.id) { context.getSharedPreferences("elixir_scroll", android.content.Context.MODE_PRIVATE).edit().putInt(group.id, listState.firstVisibleItemIndex).apply() }
    var input by remember(group.id) { mutableStateOf(context.getSharedPreferences("elixir_drafts", android.content.Context.MODE_PRIVATE).getString(group.id, "") ?: "") }
    LaunchedEffect(input, group.id) { context.getSharedPreferences("elixir_drafts", android.content.Context.MODE_PRIVATE).edit().putString(group.id, input).apply() }
    // v0.1.6: topik Tanya Jawab (dulu di kartu daftar grup).
    var qaTopic by remember { mutableStateOf("") }
    // v0.1.8: panel kontrol grup DISEMBUNYIKAN dari layar chat —
    // dibuka lewat ikon gerigi di header (sejajar avatar grup),
    // ketuk lagi untuk tutup. Pesan dapat ruang layar utama.
    var controlsOpen by remember { mutableStateOf(false) }
    var detailOpen by remember { mutableStateOf(false) }
    // v0.3.6 (Bos): grup dibuka = pesan sampai terbaru dianggap
    // dibaca, badge daftar grup ikut turun.
    LaunchedEffect(group.id, messages.maxOfOrNull { it.epochMs } ?: 0L) {
        com.elixir.ai.GroupReadStore.markRead(
            context, group.id, messages.maxOfOrNull { it.epochMs } ?: 0L,
        )
    }
    // v0.3.6 (Bos): panel tugas ala Muse Multi dari titik header.
    var showTaskDialog by remember { mutableStateOf(false) }
    var taskMenuFor by remember { mutableStateOf<LocalGroupMessage?>(null) }
    var hiddenTaskIds by remember {
        mutableStateOf(
            context.getSharedPreferences("elixir_hidden_tasks", android.content.Context.MODE_PRIVATE)
                .getStringSet("ids", emptySet())?.toSet() ?: emptySet()
        )
    }
    // v0.3.26 (Bos): tugas progres yang sudah lama (lebih
    // 30 menit sejak pesan tugasnya) dianggap selesai
    // otomatis — indikator tidak kuning/berkedip selamanya
    // karena tugas lama tidak pernah ditandai selesai.
    var taskNowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            taskNowMs = System.currentTimeMillis()
        }
    }
    fun taskStale(epochMs: Long): Boolean =
        epochMs <= 0L || taskNowMs - epochMs > 30L * 60L * 1000L
    // v0.3.22 (Bos): anggota yang tugas terakhirnya masih
    // berjalan (progres:, belum jadi/stuck/gagal — pemetaan
    // sama persis panel tugas, tugas disembunyikan tidak
    // dihitung) -> border bubble chatnya berdenyut kuning.
    val runningTaskLabels = remember(messages, hiddenTaskIds, taskNowMs) {
        messages
            .filter { message ->
                message.senderId.startsWith("bridge:") &&
                    message.id !in hiddenTaskIds &&
                    (message.text.contains("progres:", ignoreCase = true) ||
                        message.text.contains("jadi:", ignoreCase = true) ||
                        message.text.contains("stuck:", ignoreCase = true) ||
                        message.text.contains("gagal:", ignoreCase = true))
            }
            .groupBy { it.senderLabel }
            .values.map { it.last() }
            .filter { message ->
                val lower = message.text.lowercase()
                lower.contains("progres:") &&
                    !lower.contains("jadi:") &&
                    !lower.contains("stuck:") &&
                    !lower.contains("gagal:") &&
                    !taskStale(message.epochMs)
            }
            .map { it.senderLabel }
            .toSet()
    }
    // Elixir v0.2.0: ketuk avatar/nama anggota = kartu profil.
    var profileLabel by remember { mutableStateOf<String?>(null) }
    // v0.1.8: pencarian di chat grup (ala video M-muse Velix) —
    // ketuk ikon cari di header, kolom "Cari di grup ini" muncul
    // di bawah header dan memfilter pesan (teks/pengirim).
    var chatSearchOpen by remember { mutableStateOf(false) }
    var chatQuery by remember { mutableStateOf("") }
    // v0.4.22: baris marker vote teks tidak tampil mentah di chat;
    // teks penjelasan sesudahnya tetap tampil.
    // v0.4.24: di-remember, regex marker tidak jalan tiap recompose.
    val cleanMessages = remember(messages) { messages.mapNotNull { msg ->
        if (!TeamStore.hasTextVoteMarker(msg.text)) msg
        else {
            val stripped = TeamStore.stripTextVoteMarker(msg.text)
            if (stripped.isBlank() && msg.attachmentUri == null && msg.attachments.isEmpty()) null
            else msg.copy(text = stripped)
        }
    } }
    val shownMessages = if (chatQuery.isBlank()) cleanMessages else cleanMessages.filter {
        it.text.contains(chatQuery, ignoreCase = true) ||
            it.senderLabel.contains(chatQuery, ignoreCase = true)
    }
    // Menu long-press gelembung: Salin (+ Edit untuk pesan sendiri).
    var msgMenu by remember { mutableStateOf<LocalGroupMessage?>(null) }
    // v0.3.5 (Bos): mode Pilih teks ala Telegram — id pesan yang
    // teksnya sedang bisa diseleksi sebagian.
    var textSelectMsgId by remember { mutableStateOf<String?>(null) }
    // v0.2.4: reaksi emoji ala Telegram — persisten per grup+pesan.
    val reactionPrefs = remember { context.getSharedPreferences("elixir_reactions", android.content.Context.MODE_PRIVATE) }
    val reactions = remember(group.id) {
        androidx.compose.runtime.mutableStateMapOf<String, String>().apply {
            reactionPrefs.all.forEach { (k, v) ->
                if (k.startsWith(group.id + ":") && v is String) put(k.removePrefix(group.id + ":"), v)
            }
        }
    }
    fun setReaction(msgId: String, emoji: String) {
        if (reactions[msgId] == emoji) {
            reactions.remove(msgId)
            reactionPrefs.edit().remove(group.id + ":" + msgId).apply()
        } else {
            reactions[msgId] = emoji
            reactionPrefs.edit().putString(group.id + ":" + msgId, emoji).apply()
        }
    }
    var editMsg by remember { mutableStateOf<LocalGroupMessage?>(null) }
    var editText by remember { mutableStateOf("") }
    // v0.1.1: menu long-press ala Muse Multi (MessageActionMenu) —
    // Balas (kutip saja), Salin, Pin, Pilih (multi-pilih),
    // Edit (pesan sendiri).
    var replyTarget by remember { mutableStateOf<LocalGroupMessage?>(null) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val selectionMode = selectedIds.isNotEmpty()
    // Pin ala Muse Multi (TeamStore): dibaca ulang tiap pinTick,
    // tiap pesan baru, DAN tiap 5 detik selama chat terbuka — pin
    // dari anggota lain yang masuk lewat impor Bridge/realtime
    // (marker difilter dari pesan terlihat) kini tampil live tanpa
    // harus buka ulang chat.
    var pinTick by remember { mutableStateOf(0) }
    var refreshTick by remember { mutableStateOf(0) }
    LaunchedEffect(group.id) {
        while (true) {
            delay(5000)
            refreshTick++
        }
    }
    val pinnedMsg = remember(pinTick, refreshTick, messages.size) {
        runCatching { TeamStore.pinned(context, group.id, group.name) }.getOrNull()
    }
    // v0.1.8: polling aktif di grup ini (TeamStore) — dibaca ulang
    // tiap refreshTick supaya polling/vote dari anggota lain ikut
    // tampil live.
    // v0.4.22: vote marker teks yang sudah terlanjur masuk riwayat
    // sebelum update ini ikut diimpor (idempoten, upsert per pemilih).
    // v0.4.24: impor vote history di IO + hanya pesan marker,
    // defensif try/catch sempit, tidak blokir main thread/startup.
    LaunchedEffect(messages) {
        val markerMsgs = messages.filter { it.text.contains("[tim:polling-vote]") || it.text.contains("[vote ") }
        if (markerMsgs.isNotEmpty()) withContext(Dispatchers.IO) {
            markerMsgs.forEach { msg ->
                runCatching { TeamStore.importTextVote(context, msg.text, msg.senderLabel) }
            }
        }
    }
    val polls = remember(pinTick, refreshTick, group.id, messages) {
        runCatching { TeamStore.polls(context, group.id, group.name) }.getOrNull() ?: emptyList()
    }
    // v0.1.8: menu lampiran "+" + dialog buat polling.
    var attachMenuOpen by remember { mutableStateOf(false) }
    val keyboardController = LocalSoftwareKeyboardController.current
    var pollDialogOpen by remember { mutableStateOf(false) }
    var pollQuestion by remember { mutableStateOf("") }
    val pollOptions = remember { mutableStateListOf("", "") }
    // v0.4.21: poling yang mau dihapus (tekan lama kartu poling).
    var pollToDelete by remember { mutableStateOf<com.elixir.ai.TeamPoll?>(null) }
    // v0.4.22: dialog "Lihat hasil" poling gaya Telegram.
    var pollResultsFor by remember { mutableStateOf<com.elixir.ai.TeamPoll?>(null) }
    // v0.1.8: label anggota grup — akun grup + pengirim yang pernah
    // berkirim di grup ini (mencakup anggota Bridge tanpa akun
    // lokal). Dipakai ulang pemilih mention DAN baris chip anggota.
    val memberLabels = remember(group.memberIds, accounts) {
        // v0.4.20: chip mengikuti daftar anggota hasil Edit
        // anggota PERSIS, dedup kanonis satu orang.
        // v0.4.42 (Bos: chip "vinoxda_9" tapi kartu profil
        // "vinoxda9", "Belum bener yah ini"): nama tampil chip =
        // nama akun PERSIS sama dengan kartu profil/kartu akun.
        // Nama mentah pengirim grup (vinoxda_9, experimid,
        // ferrdo, Rocky) tidak lagi menang atas label akun —
        // satu orang satu nama tampil di semua tempat. Label
        // ini juga dipakai pemilih Mention + daftar anggota.
        dedupMemberLabels(
            accounts.filter { it.id in group.memberIds }.map { it.label }
        )
    }
    // Waktu aktif terakhir per anggota (kunci kanonis, jadi varian
    // nama pengirim tetap nyambung ke chip label akun).
    val lastActiveByLabel = remember(messages) {
        messages.groupBy { canonicalMemberKey(it.senderLabel) }
            .mapValues { (_, msgs) -> msgs.maxOf { it.epochMs } }
    }
    // v0.3.5 (Bos mau mengubah gelar anggota): gelar per label
    // anggota disimpan lokal, menimpa peran agen di chip.
    val titlePrefs = remember { context.getSharedPreferences("elixir_titles", android.content.Context.MODE_PRIVATE) }
    var titles by remember {
        mutableStateOf(
            titlePrefs.all.entries
                .filter { it.value is String }
                .associate { it.key to (it.value as String) }
        )
    }
    // v0.4.37: gelar dibaca ulang berkala — diubah dari akun
    // langsung berubah di chip grup tanpa buka ulang chat.
    LaunchedEffect(refreshTick) {
        val fresh = titlePrefs.all.entries
            .filter { it.value is String }
            .associate { it.key to (it.value as String) }
        if (fresh != titles) titles = fresh
    }
    // Peran agen per label akun (misal "senior"/Koordinator),
    // ditimpa titel akun, ditimpa gelar yang Bos tetapkan.
    val roleByLabel = remember(agents, accounts, titles) {
        agents.associate { canonicalMemberKey(it.accountLabel) to it.role } +
            accounts.filter { it.title.isNotBlank() }
                .associate { canonicalMemberKey(it.label) to it.title } +
            titles.mapKeys { canonicalMemberKey(it.key) }
    }
    // Label Bos sendiri: pesannya tersimpan sebagai "Kamu" — tampil
    // sebagai label akun agen NFD (bila ada), kalau tidak "Bos".
    val bosLabel = remember(agents) {
        agents.firstOrNull { it.name == "Elixir" }?.accountLabel ?: "Bos"
    }
    // v0.4.42: nama mentah pengirim/kutipan (vinoxda_9,
    // experimid, ferrdo, Rocky) ditampilkan sebagai nama akun
    // orang yang sama (kanonis+alias), persis kartu profil.
    val memberAliases = remember(accounts) {
        context.getSharedPreferences("elixir_member_aliases", android.content.Context.MODE_PRIVATE)
            .all.entries.filter { it.value is String }
            .associate { it.key to (it.value as String) }
    }
    fun displayMemberLabel(raw: String): String =
        if (raw == "Kamu") bosLabel
        else accountForMemberLabel(accounts, raw, agents, memberAliases)?.label ?: raw
    // v0.4.20: jumlah header = jumlah daftar anggota hasil Edit
    // anggota (dedup kanonis), sama persis dengan chip yang
    // tampil. Chat pribadi tetap 1.
    val memberCount = if (group.privateAccountId != null) 1
        else memberLabels.size.coerceAtLeast(1)
    fun lastActiveText(epochMs: Long?): String {
        if (epochMs == null) return ""
        val diffMin = ((System.currentTimeMillis() - epochMs) / 60000L).coerceAtLeast(0)
        return when {
            diffMin < 1 -> "baru saja"
            diffMin < 60 -> "${diffMin}m"
            diffMin < 24 * 60 -> "${diffMin / 60}j"
            else -> "${diffMin / (24 * 60)}h"
        }
    }
    fun toggleSelect(msg: LocalGroupMessage) {
        selectedIds = if (msg.id in selectedIds) selectedIds - msg.id else selectedIds + msg.id
    }
    fun copyMessages(toCopy: List<LocalGroupMessage>) {
        if (toCopy.isEmpty()) return
        val text = if (toCopy.size == 1) BridgeQuote.displayText(toCopy.first().text)
        else toCopy.joinToString("\n") { "${displayMemberLabel(it.senderLabel)}: ${BridgeQuote.displayText(it.text)}" }
        clipboard.setText(AnnotatedString(text))
        Toast.makeText(context, "Pesan disalin", Toast.LENGTH_SHORT).show()
    }
    // Target lompat + sorot emas sesaat pada pesan tujuan.
    var jumpTarget by remember { mutableStateOf(scrollToMessageId) }
    var highlightId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(scrollToMessageId) {
        if (scrollToMessageId != null) jumpTarget = scrollToMessageId
    }
    LaunchedEffect(jumpTarget, shownMessages) {
        val target = jumpTarget ?: return@LaunchedEffect
        val index = shownMessages.indexOfFirst { it.id == target }
        if (index >= 0) {
            listState.scrollToItem(index)
            highlightId = target
            jumpTarget = null
            onScrollToMessageConsumed()
        }
    }
    // Bila id target tidak ada di daftar (pesan belum termuat),
    // jangan gantung selamanya: 5 detik lalu kembali ke bawah.
    LaunchedEffect(jumpTarget) {
        if (jumpTarget == null) return@LaunchedEffect
        delay(5000)
        if (jumpTarget != null) {
            jumpTarget = null
            onScrollToMessageConsumed()
        }
    }
    LaunchedEffect(highlightId) {
        val id = highlightId ?: return@LaunchedEffect
        delay(2500)
        if (highlightId == id) highlightId = null
    }
    LaunchedEffect(shownMessages.size) {
        if (jumpTarget == null && shownMessages.isNotEmpty()) listState.scrollToItem(shownMessages.lastIndex)
    }
    // Keyboard ala Muse Multi v1.9.205: edge-to-edge membuat
    // adjustResize di Manifest diabaikan, jadi inset IME dipakai
    // LANGSUNG sebagai translationY (geser visual, tanpa resize /
    // reflow). Daftar pesan tidak lompat; scroll ke pesan terbaru
    // saat keyboard dibuka. Dipakai di Box isi chat di bawah.
    val density = LocalDensity.current
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    LaunchedEffect(imeBottomPx) {
        if (jumpTarget == null && imeBottomPx > 0 && shownMessages.isNotEmpty()) {
            listState.scrollToItem(shownMessages.lastIndex)
        }
    }
    // v0.4.17: sub-composable hasil pecahan NfdGroupChat
    // (method raksasa lewat batas JIT 16952 instruksi).
    @Composable
    fun androidx.compose.foundation.layout.ColumnScope.GroupHeaderSection() {
        // Header kaca — SATU BARIS ala Muse Multi (v0.1.8):
        // kembali + PP grup + Nama + Rincian (tepat tengah vertikal)
        // + ikon cari + gerigi. Toggle Tanya Jawab pindah ke panel
        // kontrol (dibuka lewat gerigi), bukan di header lagi.
        // Satu layar NfdGroupChat ini dipakai semua grup.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
        // v0.3.26 (Bos): nama + rincian grup tepat tengah layar
        // persis — overlay full-width di tengah header, bukan
        // kolom Row yang digeser isi kiri/kanan (spacer
        // penyeimbang v0.3.22 tidak cukup). Ikon kiri/kanan
        // tetap di Row di bawah overlay dan tetap bisa
        // diketuk: overlay judul tidak punya clickable.
        Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Spek drawer: logo api 34 (ketuk = balik ke daftar
            // Grup), nama->rincian teks tengah, tanpa foto grup
            // tengah, tanpa tombol kembali.
            GlassCircleButton(onClick = onBack) {
                FlameGlyph(open = false)
            }
            Spacer(modifier = Modifier.weight(1f))
            // v0.1.8: warna ikon cari + gerigi NGIKUT DYNAMIC — sama
            // seperti ikon dock: aktif = p.gold (aksen dinamis saat
            // Tema Warna Dinamis nyala, emas Kaca Elegan saat mati);
            // nonaktif = p.gold 55% saat dynamic, p.inkSoft saat mati.
            val dynamicIcons = lab.dynamicTheme && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            val iconTintIdle = if (dynamicIcons) p.gold.copy(alpha = 0.55f) else p.inkSoft
            // v0.3.6 (Bos): titik indikator header grup sama
            // seperti Muse Multi — 14dp, status tugas terakhir:
            // kuning jalan, hijau jadi, merah stuck, hitam
            // gagal, abu belum ada tugas. Ketuk = keterangan.
            val latestTask = messages.lastOrNull { message ->
                message.senderId.startsWith("bridge:") &&
                    (message.text.contains("progres:", ignoreCase = true) ||
                        message.text.contains("jadi:", ignoreCase = true) ||
                        message.text.contains("stuck:", ignoreCase = true) ||
                        message.text.contains("gagal:", ignoreCase = true))
            }
            val dotColor = when {
                relayRunning -> Color(0xFFA78BFA)
                // v0.3.26 (Bos): ngga ada tugas = warna Dynamic.
                latestTask == null -> p.btn
                latestTask.text.contains("gagal:", ignoreCase = true) -> Color.Black
                latestTask.text.contains("stuck:", ignoreCase = true) -> Color(0xFFEF4444)
                latestTask.text.contains("jadi:", ignoreCase = true) -> Color(0xFF22C55E)
                // Progres lama = selesai otomatis (hijau).
                taskStale(latestTask.epochMs) -> Color(0xFF22C55E)
                else -> Color(0xFFA78BFA)
            }
            // v0.3.22 (Bos): indikator berkedip saat tugas
            // berjalan, warna ikut status (kuning). Alpha dibaca
            // di graphicsLayer supaya tidak recompose header.
            val taskRunning = relayRunning ||
                (latestTask != null &&
                    latestTask.text.contains("progres:", ignoreCase = true) &&
                    !latestTask.text.contains("jadi:", ignoreCase = true) &&
                    !latestTask.text.contains("stuck:", ignoreCase = true) &&
                    !latestTask.text.contains("gagal:", ignoreCase = true) &&
                    !taskStale(latestTask.epochMs))
            val dotPulse = if (taskRunning) {
                val transition = androidx.compose.animation.core.rememberInfiniteTransition(
                    label = "taskDotPulse",
                )
                transition.animateFloat(
                    initialValue = 0.25f,
                    targetValue = 1f,
                    animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                        animation = androidx.compose.animation.core.tween(
                            durationMillis = 650,
                            easing = androidx.compose.animation.core.FastOutSlowInEasing,
                        ),
                        repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
                    ),
                    label = "taskDotAlpha",
                )
            } else {
                null
            }
            // v0.1.8: ikon PENCARIAN di header chat grup (ala video
            // M-muse Velix) — ketuk untuk membuka kolom pencarian
            // di bawah header; ketuk lagi untuk menutup.
            Box(
                modifier = Modifier
                    .size(ElixirSpec.GlassCircle)
                    // v0.1.12: lingkaran ikon cari ikut Glass Lab.
                    .nfdGlass(CircleShape, p.glassSoft)
                    .border(1.dp, p.edge, CircleShape)
                    .clickable {
                        if (chatSearchOpen) chatQuery = ""
                        chatSearchOpen = !chatSearchOpen
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_dz_search),
                    contentDescription = if (chatSearchOpen) "Tutup pencarian" else "Cari di grup ini",
                    tint = if (chatSearchOpen) p.gold else iconTintIdle,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            // v0.1.8: ikon seting (gerigi) SEJAJAR dengan ikon grup
            // (avatar) di header — ketuk untuk buka/tutup kontrol
            // grup. Panel kontrol disembunyikan dari layar chat.
            // v0.3.22 (Bos): titik indikator tugas pindah ke
            // bawah ikon seting; ketuk tetap membuka panel tugas.
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(ElixirSpec.GlassCircle)
                        // v0.1.12: lingkaran gerigi ikut Glass Lab.
                        .nfdGlass(CircleShape, p.glassSoft)
                        .border(1.dp, p.edge, CircleShape)
                        .clickable { controlsOpen = !controlsOpen },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_dz_gear),
                        contentDescription = if (controlsOpen) "Tutup kontrol grup" else "Buka kontrol grup",
                        tint = if (controlsOpen) p.gold else iconTintIdle,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Box(
                    modifier = Modifier
                        .size(width = 36.dp, height = 18.dp)
                        .clip(CircleShape)
                        .clickable { showTaskDialog = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            // v0.3.26 (Bos): glow kecil rapat kayak
                            // lampu di titiknya, warna ikut status;
                            // pendar 18dp saja, tidak menyebar.
                            .size(18.dp)
                            .graphicsLayer {
                                alpha = dotPulse?.value ?: 1f
                            }
                            .drawBehind {
                                drawCircle(
                                    brush = androidx.compose.ui.graphics.Brush.radialGradient(
                                        colors = listOf(
                                            dotColor.copy(alpha = 0.55f),
                                            dotColor.copy(alpha = 0f),
                                        ),
                                    ),
                                    radius = size.minDimension / 2f,
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                // v0.3.22 (Bos): titik visual
                                // dikecilin 14 -> 9dp; area sentuh
                                // 36x18 tetap.
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(dotColor),
                        )
                    }
                }
            }
        }
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                // Ruang ikon kiri (api) + kanan (cari + gerigi)
                // supaya judul panjang tidak menimpa ikon;
                // padding simetris, titik tengah tetap tengah
                // layar.
                .padding(horizontal = 104.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                modifier = Modifier.clickable { detailOpen = true },
                text = group.name,
                fontFamily = NeueEinstellung, fontWeight = FontWeight.Bold,
                fontSize = 15.68.sp, color = p.ink,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Text(
                text = "$memberCount anggota · ${when (group.transportMode) { "bridge" -> "Bridge"; "realtime" -> "Realtime"; else -> "Lokal" }} · ${if (group.qaMode) "Tanya Jawab aktif" else "Tanya Jawab mati"}",
                fontFamily = NeueEinstellung, fontSize = 10.88.sp, color = p.inkSoft,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
        }
        }
        // v0.1.8: BARIS CHIP ANGGOTA di bawah header (ala screenshot
        // M-muse Velix) — scroll horizontal, satu chip per anggota:
        // nama + waktu aktif terakhir (+ peran emas bila ada, misal
        // "senior"). Ketuk chip = sisipkan @nama ke composer.
        // v0.4.20: chip urut paling baru aktif di depan; refreshTick
        // (5 detik) ikut kunci remember supaya label waktu aktif
        // menua sendiri tanpa reopen, dan pesan baru langsung
        // menggeser chip pengirimnya ke depan.
        val chipMembers = remember(memberLabels, lastActiveByLabel, roleByLabel, bosLabel, memberAliases, refreshTick) {
            memberLabels
                .map { raw ->
                    val label = displayMemberLabel(raw)
                    // v0.4.42: waktu aktif ikut alias nama lama
                    // sesudah rename kontak, tidak hilang.
                    val epoch = (listOfNotNull(
                        lastActiveByLabel[canonicalMemberKey(raw)],
                        if (canonicalMemberKey(raw) == canonicalMemberKey(bosLabel))
                            lastActiveByLabel[canonicalMemberKey("Kamu")] else null,
                    ) + lastActiveByLabel.entries
                        .filter { displayMemberLabel(it.key) == label }
                        .map { it.value }).maxOrNull()
                    Triple(label, epoch, roleByLabel[canonicalMemberKey(label)] ?: "")
                }
                .distinctBy { canonicalMemberKey(it.first) }
                .sortedWith(
                    compareByDescending<Triple<String, Long?, String>> { it.second ?: -1L }
                        .thenBy { it.first.lowercase() }
                )
                .map { (label, epoch, role) -> Triple(label, lastActiveText(epoch), role) }
        }
        if (chipMembers.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                chipMembers.forEach { (label, activeText, role) ->
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .then(
                                if (hazeState != null) Modifier.hazeChild(state = hazeState) {
                                    blurRadius = lab.blurDpEfektif.dp
                                    // v0.1.12: opasitas chip anggota ikut "Opasitas kaca".
                                    backgroundColor = lab.scaledGlassAlpha(p.glassSoft)
                                    noiseFactor = 0.08f
                                    inputScale = dev.chrisbanes.haze.HazeInputScale.Fixed(0.5f)
                                } else Modifier.background(lab.scaledGlassAlpha(p.glassSoft), RoundedCornerShape(999.dp))
                            )
                            .border(1.dp, p.edgeSoft, RoundedCornerShape(999.dp))
                            // v0.3.5: ketuk chip = kartu profil
                            // (ubah gelar di sana); Mention ada di kartu.
                            .clickable { profileLabel = label }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        // v0.4.43 (Bos: "Keknya lebih bagus kalo
                        // di situ nama di ganti PP mreka"): chip
                        // tampil PP anggota menggantikan teks
                        // nama, dari sumber PP yang sama jadi
                        // otomatis ikut berubah; waktu + gelar
                        // tetap, ketuk chip tetap kartu profil.
                        AccountAvatar(
                            account = accountForMemberLabel(accounts, label, agents, memberAliases),
                            label = label,
                            size = 22.dp,
                            ringColor = p.edgeSoft,
                            showRing = false,
                        )
                        if (activeText.isNotBlank()) {
                            Text(
                                text = activeText,
                                fontFamily = NeueEinstellung, fontSize = 12.sp,
                                color = Color(0xFFFF2D2D), maxLines = 1,
                            )
                        }
                        if (role.isNotBlank()) {
                            Text(
                                text = role,
                                fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp, color = Color(0xFF39FF14), maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
        // Kolom pencarian — hanya muncul setelah ikon cari di
        // header diklik (ala video M-muse Velix).
        if (chatSearchOpen) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NfdField(
                    value = chatQuery,
                    onValueChange = { chatQuery = it },
                    placeholder = "Cari di grup ini",
                    leadingIcon = painterResource(R.drawable.ic_dz_search),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
    // v0.4.17: sub-composable hasil pecahan NfdGroupChat
    // (method raksasa lewat batas JIT 16952 instruksi).
    @Composable
    fun androidx.compose.foundation.layout.ColumnScope.GroupControlsSection() {
        // v0.1.8 (koreksi): panel kontrol DISEMBUNYIKAN — tidak
        // tampil di halaman chat grup. Dibuka lewat ikon gerigi di
        // header (sejajar avatar grup); ketuk lagi untuk tutup.
        // Isi kontrol sama persis, hanya tersusun lebih rapat.
        if (controlsOpen) {
        // v0.4.18 (Bos 15:51): panel kontrol wajib punya permukaan
        // glass rata seperti panel lain — dulu Column polos tanpa
        // latar, teks kontrol melayang bercampur pesan di
        // belakangnya. nfdGlass = blur lembut + tint kaca ikut
        // Glass Lab/material, border tipis (sama bar pesan dipin).
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .nfdGlass(RoundedCornerShape(16.dp), p.glass)
                .border(1.dp, p.edgeSoft, RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            // Toggle Tanya Jawab — pindah dari header ke panel
            // kontrol (v0.1.8) supaya header jadi satu baris rapi.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Tanya Jawab", fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = p.ink)
                PillSwitch(
                    checked = group.qaMode,
                    onCheckedChange = onToggleQa,
                )
            }
            // v0.4.18 (Bos 15:53): chat pribadi akun lokal tidak
            // menampilkan pilihan Jalur kirim — jalurnya terkunci
            // relay WebView ke chat utama akun itu; Bridge/
            // Cloudflare di sini hanya menjebak pesan ke room
            // realtime yang tidak pernah sampai.
            if (group.privateAccountId == null) {
                Text("Jalur kirim", fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = p.ink)
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    listOf("WebView" to "webview", "Bridge" to "bridge", "Cloudflare" to "realtime").forEach { (label, mode) ->
                        NfdChip(
                            text = label,
                            on = group.transportMode == mode,
                            onClick = { onSetTransportMode(mode) },
                        )
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Putaran relay", fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = p.ink)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NfdChip(text = "−", on = false, onClick = {
                        onSetRelayRounds((group.relayRounds - 1).coerceIn(1, 10))
                    })
                    Text(
                        text = "${group.relayRounds}×",
                        fontFamily = NeueEinstellung, fontSize = 14.sp, color = p.ink,
                        modifier = Modifier.width(36.dp),
                        textAlign = TextAlign.Center,
                    )
                    NfdChip(text = "+", on = false, onClick = {
                        onSetRelayRounds((group.relayRounds + 1).coerceIn(1, 10))
                    })
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Mode Otomatis", fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = p.ink)
                NfdButton(
                    text = if (autoRunning) "Berhenti Otomatis" else "Jalankan Otomatis",
                    onClick = { if (autoRunning) onStopAutoMode() else onStartAutoMode() },
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                NfdField(
                    value = qaTopic,
                    onValueChange = { qaTopic = it },
                    placeholder = "Topik Mode Tanya Jawab…",
                    modifier = Modifier.weight(1f),
                )
                NfdButton(text = "Jalankan Tanya Jawab", onClick = {
                    onRunQa(qaTopic.ifBlank { "topik grup" })
                    qaTopic = ""
                })
            }
            }
        }
        if (relayRunning) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = relayStatusText.ifBlank { "Rotasi berjalan…" },
                    fontFamily = NeueEinstellung, fontSize = 13.sp, color = p.inkSoft,
                    modifier = Modifier.weight(1f),
                )
                NfdButton(text = "Berhenti", onClick = onStopRelay)
            }
        }
        // Bar pesan dipin (ala Muse Multi): ketuk = lompat ke pesan
        // itu + sorot; Lepas = cabut pin.
        // v0.4.15 (Bos): permukaan glass seperti kaca lain — dulu
        // hazeChild tint glassSoft tipis + abaikan materialMode,
        // tampil kotak hitam solid opak. nfdGlass = blur Haze
        // latar + tint kaca ikut Glass Lab/material, border tipis.
        if (pinnedMsg != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp)
                    .nfdGlass(RoundedCornerShape(16.dp), p.glass)
                    .border(1.dp, p.edgeSoft, RoundedCornerShape(16.dp))
                    .clickable { jumpTarget = pinnedMsg.messageId }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(text = "📌", fontSize = 14.sp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Pesan dipin • ${pinnedMsg.label}",
                        fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp, color = p.gold,
                    )
                    Text(
                        text = pinnedMsg.text,
                        fontFamily = NeueEinstellung, fontSize = 12.sp, color = p.ink,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = "Lepas",
                    fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp, color = p.gold,
                    modifier = Modifier
                        .clickable {
                            onSendMarkerText(TeamStore.unpinMessage(context, group.name))
                            onSendMarkerText("📌 Pin dilepas oleh Bos.")
                            pinTick++
                        }
                        .padding(6.dp),
                )
            }
        }
        // v0.1.8: POLLING AKTIF di grup ini — kartu kaca per polling
        // (dari TeamStore, ikut marker anggota lain): pertanyaan +
        // pilihan yang bisa diketuk untuk vote, jumlah + bilah suara.
        if (polls.isNotEmpty()) {
            // v0.4.38 (Bos: panel vote pindah ke tengah): panel
            // kecil ringkas di tengah horizontal layar, isi sama.
            // v0.4.50 (Bos): panel vote tetap tengah tapi ambil
            // tinggi alaminya penuh di layout — tanpa cap/scroll
            // yang bikin panel menimpa pesan di bawahnya dan
            // menyisakan ruang kosong. Pesan berikutnya mulai
            // sesudah panel dengan jarak normal.
            Column(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .fillMaxWidth(0.78f)
                    .padding(bottom = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                polls.forEach { poll ->
                    GlassCard(
                        shape = RoundedCornerShape(16.dp),
                        // v0.4.21: tekan lama kartu = hapus poling.
                        modifier = Modifier.combinedClickable(
                            onClick = {},
                            onLongClick = { buzzLongPress(buzzCtx); pollToDelete = poll },
                        ),
                    ) {
                        // v0.4.25 (Bos: "Kegedean panel poling" + "Ikon poling
                        // hapus ajh"): kartu ringkas, ikon survey dihapus
                        // tanpa pengganti, pertanyaan judul di atas label.
                        // v0.4.22 (Bos kirim gambar poling gaya
                        // Telegram Quiz "Bikin kekgini"): judul besar,
                        // label Poling + avatar pemilih bertumpuk,
                        // persen kiri + teks opsi + bar tipis di
                        // bawah teks, "Lihat hasil" di bawah. Tetap
                        // tema gelap glass Elixir, tanpa confetti,
                        // Bos tidak bisa vote, tekan lama hapus.
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = poll.question.ifBlank { "Pertanyaan" },
                                fontFamily = NeueEinstellung, fontWeight = FontWeight.Bold,
                                fontSize = 14.sp, color = p.ink,
                            )
                            poll.options.forEach { opt ->
                                // Persen berdasar anggota (memberCount).
                                val fraction = (opt.votes.toFloat() / memberCount.coerceAtLeast(1))
                                    .takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .combinedClickable(
                                            onClick = {},
                                            onLongClick = { buzzLongPress(buzzCtx); pollToDelete = poll },
                                        ),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = opt.text,
                                            fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                                            fontSize = 12.sp, color = p.ink,
                                            modifier = Modifier.weight(1f),
                                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                                        )
                                        // v0.4.28 (Bos, simulasi final): avatar
                                        // pemilih bertumpuk di kanan samping
                                        // persen, di atas bar (bukan di dalam
                                        // bar), maks 3; persen saja, angka
                                        // jumlah suara dibuang.
                                        if (opt.voters.isNotEmpty()) {
                                            Row {
                                                opt.voters.distinct().take(3).forEachIndexed { vi, voter ->
                                                    AccountAvatar(
                                                        account = accountForMemberLabel(accounts, voter, agents, memberAliases),
                                                        label = displayMemberLabel(voter),
                                                        size = 16.dp,
                                                        ringColor = p.edgeSoft,
                                                        modifier = Modifier.offset(x = (-5 * vi).dp),
                                                        showRing = false,
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = "${(fraction * 100).toInt()}%",
                                            fontFamily = NeueEinstellung, fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp, color = p.ink,
                                            textAlign = androidx.compose.ui.text.style.TextAlign.End,
                                            modifier = Modifier.width(40.dp),
                                        )
                                    }
                                    // Bar tipis/kecil di bawah opsi.
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(5.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(lab.scaledGlassAlpha(p.glassSoft)),
                                    ) {
                                        if (fraction > 0f) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(fraction)
                                                    .height(5.dp)
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .background(if (lab.dynamicTheme) p.ok else p.gold),
                                            )
                                        }
                                    }
                                }
                            }
                            Text(
                                text = "Lihat hasil",
                                fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp, color = p.gold,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { pollResultsFor = poll }
                                    .padding(vertical = 0.dp),
                            )
                        }
                    }
                }
            }
        }
    }
    // v0.4.17: sub-composable hasil pecahan NfdGroupChat
    // (method raksasa lewat batas JIT 16952 instruksi).
    @Composable
    fun androidx.compose.foundation.layout.ColumnScope.GroupMessagesListSection() {
        // v0.4.19 (Bos): tanda antre live — state antrean relay
        // diobservasi, bubble berubah sendiri begitu terkirim.
        val pendingRuns by com.elixir.ai.RelayRunStore.pendingRuns
            .collectAsState()
        androidx.compose.runtime.LaunchedEffect(Unit) {
            com.elixir.ai.RelayRunStore.refreshPending(context)
        }
        val queuedIds = remember(pendingRuns, shownMessages) {
            queuedMessageIds(pendingRuns, shownMessages)
        }
        Box(modifier = Modifier.weight(1f)) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            itemsIndexed(shownMessages, key = { _, it -> it.id }) { idx, msg ->
                            val prevMsg = shownMessages.getOrNull(idx - 1)
                val dayFmt = java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale("id", "ID"))
                if (prevMsg == null || dayFmt.format(java.util.Date(prevMsg.epochMs)) != dayFmt.format(java.util.Date(msg.epochMs))) {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(text = dayFmt.format(java.util.Date(msg.epochMs)), fontFamily = NeueEinstellung, fontSize = 11.sp, color = p.inkSoft, modifier = Modifier.clip(RoundedCornerShape(999.dp)).nfdGlass(RoundedCornerShape(999.dp), p.glassSoft).border(1.dp, p.edgeSoft, RoundedCornerShape(999.dp)).padding(horizontal = 10.dp, vertical = 3.dp))
                    }
                }
                if (lastReadAtOpen > 0 && msg.epochMs > lastReadAtOpen && (prevMsg == null || prevMsg.epochMs <= lastReadAtOpen)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(modifier = Modifier.weight(1f).height(1.dp).background(p.btn.copy(alpha = 0.6f)))
                        Text(text = "Pesan baru", fontFamily = NeueEinstellung, fontWeight = FontWeight.Bold, fontSize = 11.sp, color = p.btn)
                        Box(modifier = Modifier.weight(1f).height(1.dp).background(p.btn.copy(alpha = 0.6f)))
                    }
                }
                val me = msg.senderId == "user"
                val sys = msg.senderId == "system"
                val senderColor = agents.firstOrNull {
                    canonicalMemberKey(it.accountLabel) == canonicalMemberKey(msg.senderLabel) || canonicalMemberKey(it.name) == canonicalMemberKey(msg.senderLabel)
                }?.let { hexColor(it.colorHex) }
                // v0.2.4 (Bos): geser bubble = auto kutip ala
                // WhatsApp; lepas melewati ambang masuk mode balas.
                // v0.3.5 (Bos): geser ke kanan saja, ke kiri mati.
                var swipeX by remember(msg.id) { mutableFloatStateOf(0f) }
                var swipeBuzzed by remember(msg.id) { mutableStateOf(false) }
                val swipeMod = Modifier
                    .graphicsLayer { translationX = swipeX }
                    .pointerInput(msg.id, selectionMode) {
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                swipeBuzzed = false
                                if (swipeX > 56.dp.toPx() &&
                                    msg.senderId != "system" && !selectionMode
                                ) {
                                    replyTarget = msg
                                    // v0.3.6 (Bos): kutip tanpa
                                    // mention otomatis.
                                }
                                swipeX = 0f
                            },
                            onDragCancel = { swipeX = 0f; swipeBuzzed = false },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                swipeX = (swipeX + dragAmount)
                                    .coerceIn(0f, 88.dp.toPx())
                                if (swipeX > 56.dp.toPx() && !swipeBuzzed) {
                                    swipeBuzzed = true
                                    buzzLongPress(buzzCtx)
                                } else if (swipeX <= 56.dp.toPx()) {
                                    swipeBuzzed = false
                                }
                            },
                        )
                    }
                if (sys || me) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        if (swipeX != 0f && !sys) {
                            Icon(
                                painter = painterResource(R.drawable.ic_dz_reply),
                                contentDescription = "Kutip",
                                tint = p.gold2.copy(
                                    alpha = (kotlin.math.abs(swipeX) / 56f).coerceIn(0f, 1f),
                                ),
                                modifier = Modifier
                                    .align(
                                        if (swipeX > 0) Alignment.CenterStart
                                        else Alignment.CenterEnd,
                                    )
                                    .size(22.dp),
                            )
                        }
                        MessageBubble(
                            from = if (sys) null else displayMemberLabel(msg.senderLabel),
                            displayName = { displayMemberLabel(it) },
                            text = msg.text,
                            me = me,
                            sys = sys,
                            fromColor = senderColor,
                            highlighted = msg.id == highlightId || msg.id in selectedIds,
                            replyToLabel = msg.replyToLabel,
                            replyToText = msg.replyToText,
                            reaction = reactions[msg.id],
                            attachments = msg.effectiveAttachments(),
                            textSelectable = textSelectMsgId == msg.id,
                            queued = msg.id in queuedIds,
                            onQuoteClick = {
                                // v0.1.8: kutipan diklik HARUS lompat ke
                                // pesan asal; kalau tidak ketemu, beri
                                // tahu (jangan diam saja).
                                val pq = BridgeQuote.parse(msg.text)
                                val targetId = findQuotedMessageId(messages, pq?.label ?: msg.replyToLabel, pq?.quotedText ?: msg.replyToText, excludeId = msg.id)
                                if (targetId != null) { chatSearchOpen = false; chatQuery = ""; jumpTarget = targetId }
                                else Toast.makeText(context, "Pesan asal tidak ditemukan", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier
                                .align(if (me) Alignment.CenterEnd else Alignment.CenterStart)
                                .then(if (sys || textSelectMsgId == msg.id) Modifier else swipeMod)
                                .then(if (textSelectMsgId == msg.id) Modifier else Modifier.combinedClickable(
                                    onClick = { if (selectionMode && msg.senderId != "system") toggleSelect(msg) },
                                    onLongClick = {
                                        if (msg.senderId == "system") return@combinedClickable
                                        buzzLongPress(buzzCtx)
                                        if (selectionMode) toggleSelect(msg) else msgMenu = msg
                                    },
                                ))
                        )
                    }
                } else {
                    // PP pengirim (ketuk = ganti foto anggota itu).
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                        AccountAvatar(
                            account = accountForMemberLabel(accounts, msg.senderLabel, agents, memberAliases),
                            label = displayMemberLabel(msg.senderLabel),
                            size = 32.dp,
                            ringColor = senderColor ?: p.gold2,
                            onClick = { profileLabel = msg.senderLabel },
                            showRing = false,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(modifier = Modifier.weight(1f, fill = false)) {
                        if (swipeX != 0f) {
                            Icon(
                                painter = painterResource(R.drawable.ic_dz_reply),
                                contentDescription = "Kutip",
                                tint = p.gold2.copy(
                                    alpha = (kotlin.math.abs(swipeX) / 56f).coerceIn(0f, 1f),
                                ),
                                modifier = Modifier
                                    .align(
                                        if (swipeX > 0) Alignment.CenterStart
                                        else Alignment.CenterEnd,
                                    )
                                    .size(22.dp),
                            )
                        }
                        MessageBubble(
                            from = displayMemberLabel(msg.senderLabel),
                            displayName = { displayMemberLabel(it) },
                            text = msg.text,
                            me = false,
                            sys = false,
                            fromColor = senderColor,
                            highlighted = msg.id == highlightId || msg.id in selectedIds,
                            replyToLabel = msg.replyToLabel,
                            replyToText = msg.replyToText,
                            reaction = reactions[msg.id],
                            attachments = msg.effectiveAttachments(),
                            textSelectable = textSelectMsgId == msg.id,
                            // v0.3.22 (Bos): border berdenyut
                            // kuning selama tugas anggota ini
                            // berjalan; status lain tanpa border
                            // khusus supaya tidak mengganggu.
                            taskPulseColor = if (msg.senderLabel in runningTaskLabels) {
                                Color(0xFFA78BFA)
                            } else {
                                null
                            },
                            onQuoteClick = {
                                // v0.1.8: kutipan diklik HARUS lompat ke
                                // pesan asal; kalau tidak ketemu, beri
                                // tahu (jangan diam saja).
                                val pq = BridgeQuote.parse(msg.text)
                                val targetId = findQuotedMessageId(messages, pq?.label ?: msg.replyToLabel, pq?.quotedText ?: msg.replyToText, excludeId = msg.id)
                                if (targetId != null) { chatSearchOpen = false; chatQuery = ""; jumpTarget = targetId }
                                else Toast.makeText(context, "Pesan asal tidak ditemukan", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier
                                .then(if (textSelectMsgId == msg.id) Modifier else swipeMod)
                                .then(if (textSelectMsgId == msg.id) Modifier else Modifier.combinedClickable(
                                    onClick = { if (selectionMode) toggleSelect(msg) },
                                    onLongClick = {
                                        buzzLongPress(buzzCtx)
                                        if (selectionMode) toggleSelect(msg) else msgMenu = msg
                                    },
                                )),
                        )
                        }
                    }
                }
            }
        }
        }
    }
    // v0.4.17: sub-composable hasil pecahan NfdGroupChat
    // (method raksasa lewat batas JIT 16952 instruksi).
    @Composable
    fun androidx.compose.foundation.layout.ColumnScope.GroupComposerSection() {
        // v0.3.5: bar mode Pilih teks — petunjuk + Selesai.
        if (textSelectMsgId != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .nfdGlass(RoundedCornerShape(16.dp), p.glassSoft)
                    .border(1.dp, p.edgeSoft, RoundedCornerShape(16.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Geser penanda untuk memilih sebagian teks, lalu Salin",
                    fontFamily = NeueEinstellung, fontSize = 12.sp, color = p.inkSoft,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "Selesai",
                    fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp, color = p.gold,
                    modifier = Modifier.clickable { textSelectMsgId = null }.padding(6.dp),
                )
            }
        }
        // Bar balasan (ala Muse Multi): "Membalas Nama" + kutipan.
        if (replyTarget != null) {
            val target = replyTarget!!
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .then(
                        if (hazeState != null) Modifier.hazeChild(state = hazeState) {
                            blurRadius = lab.blurDpEfektif.dp
                            // v0.1.12: opasitas bar balasan ikut "Opasitas kaca".
                            backgroundColor = lab.scaledGlassAlpha(p.glassSoft)
                            noiseFactor = 0.08f
                            inputScale = dev.chrisbanes.haze.HazeInputScale.Fixed(0.5f)
                        } else Modifier.background(lab.scaledGlassAlpha(p.glassSoft))
                    )
                    .border(1.dp, p.edgeSoft, RoundedCornerShape(16.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Membalas ${displayMemberLabel(target.senderLabel)}",
                        fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp, color = p.gold,
                    )
                    Text(
                        text = BridgeQuote.displayText(target.text).ifBlank { "Lampiran" },
                        fontFamily = NeueEinstellung, fontSize = 12.sp, color = p.inkSoft,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = "✕",
                    fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp, color = p.inkSoft,
                    modifier = Modifier.clickable { replyTarget = null }.padding(6.dp),
                )
            }
        }
        // Bar mode pilih (ala Muse Multi): "N dipilih" + Salin + Batal.
        if (selectionMode) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(16.dp))
                    // v0.1.12: bar mode pilih ikut Glass Lab.
                    .nfdGlass(RoundedCornerShape(16.dp), p.glassStrong)
                    .border(1.dp, p.gold, RoundedCornerShape(16.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "${selectedIds.size} dipilih",
                    fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp, color = p.ink,
                    modifier = Modifier.weight(1f),
                )
                NfdButton(text = "Salin", onClick = {
                    copyMessages(messages.filter { it.id in selectedIds })
                    selectedIds = emptySet()
                })
                NfdButton(text = "Batal", onClick = { selectedIds = emptySet() })
            }
        }
        // v0.1.8: pemilih mention — saat mengetik "@", muncul baris
        // chip @all + @setiap anggota di atas composer (ala screenshot
        // Bos); ketuk chip untuk menyisipkan mention ke pesan.
        // Label anggota = akun grup + pengirim yang pernah berkirim
        // di grup ini (mencakup anggota Bridge tanpa akun lokal).
        val mentionAt = input.lastIndexOf('@')
        val mentionQuery = if (mentionAt >= 0) input.substring(mentionAt + 1) else ""
        val showMentions = mentionAt >= 0 && mentionQuery.none { it == ' ' || it == '\n' }
        if (showMentions) {
            // v0.2.6 (Bos: "@all buat tag semua anggota"): chip
            // @all selalu pertama — menandai semua anggota;
            // terkirim sebagai tag @all (mode SKY/Bridge anggota
            // merespons, mode relay semua anggota bergiliran).
            // v0.3.5 (Bos: "@Anggota itu ikut muncul"): label
            // "Anggota" bukan nama — jangan tampil di saran
            // mention; yang ada @all + nama anggota saja.
            val mentionOptions = (listOf("all") + memberLabels).filter {
                !it.equals("Anggota", ignoreCase = true) &&
                    (mentionQuery.isBlank() || canonicalMemberKey(it).contains(canonicalMemberKey(mentionQuery)))
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                mentionOptions.forEach { label ->
                    NfdChip(
                        text = "@$label",
                        on = false,
                        onClick = {
                            input = input.take(mentionAt) + "@$label "
                        },
                    )
                }
            }
        }
        // v0.1.8: lampiran yang sudah dipilih (tombol "+") — chip
        // nama file + ✕ untuk batalkan, di atas composer.
        if (pendingAttachments.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                pendingAttachments.forEach { att ->
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .then(
                                if (hazeState != null) Modifier.hazeChild(state = hazeState) {
                                    blurRadius = lab.blurDpEfektif.dp
                                    // v0.1.12: opasitas chip lampiran ikut "Opasitas kaca".
                                    backgroundColor = lab.scaledGlassAlpha(p.glassSoft)
                                    noiseFactor = 0.08f
                                    inputScale = dev.chrisbanes.haze.HazeInputScale.Fixed(0.5f)
                                } else Modifier.background(lab.scaledGlassAlpha(p.glassSoft), RoundedCornerShape(999.dp))
                            )
                            .border(1.dp, p.edgeSoft, RoundedCornerShape(999.dp))
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = att.name,
                            fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp, color = p.ink, maxLines = 1,
                            modifier = Modifier.widthIn(max = 140.dp),
                        )
                        Text(
                            text = "✕",
                            fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp, color = p.inkSoft,
                            modifier = Modifier.clickable { onRemoveAttachment(att) }.padding(2.dp),
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // v0.1.8: tombol "+" di kiri composer — ketuk untuk menu
            // lampiran (Kamera, Foto, Video, Audio, File, Polling).
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .then(
                        // Composer di bawah layar: slider "Blur
                        // latar bawah" yang mengatur (v0.2.1).
                        if (hazeState != null) Modifier.hazeChild(state = hazeState) {
                            blurRadius = lab.bottomBlurDpEfektif.dp
                            backgroundColor = lab.scaledGlassAlpha(p.glass)
                            noiseFactor = 0.08f
                            inputScale = dev.chrisbanes.haze.HazeInputScale.Fixed(0.5f)
                        } else Modifier.background(lab.scaledGlassAlpha(p.glass), CircleShape)
                    )
                    .border(1.dp, p.edge, CircleShape)
                    .clickable { attachMenuOpen = true },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_dz_plus),
                    contentDescription = "Lampiran",
                    tint = p.gold,
                    modifier = Modifier.size(26.dp),
                )
            }
            NfdField(
                value = input,
                onValueChange = { input = it },
                placeholder = "Tulis pesan ke ${group.name}…",
                singleLine = false,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp, max = 120.dp),
            )
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .nfdGlass(CircleShape, p.glassStrong).border(1.dp, p.edge, CircleShape)
                    .clickable {
                        if (input.isNotBlank() || pendingAttachments.isNotEmpty()) {
                            onSend(input, replyTarget)
                            input = ""
                            replyTarget = null
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_dz_send),
                    contentDescription = "Kirim",
                    tint = p.ink,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
    // v0.4.17: pembungkus isi chat (Box geser keyboard).
    @Composable
    fun androidx.compose.foundation.layout.ColumnScope.GroupBodySection() {
        // Isi chat (daftar pesan + composer) digeser visual mengikuti
        // keyboard; header + bar Tanya Jawab tetap diam. clipToBounds
        // memotong daftar yang terangkat supaya tidak menimpa header.
        Box(
            modifier = Modifier
                .weight(1f)
                .clipToBounds()
                .graphicsLayer { translationY = -imeBottomPx.toFloat() },
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                GroupMessagesListSection()
                GroupComposerSection()
            }
        }
    }
    // v0.4.17: sub-composable hasil pecahan NfdGroupChat
    // (method raksasa lewat batas JIT 16952 instruksi).
    @Composable
    fun GroupTaskProfileSection() {
        // v0.3.6 (Bos): panel "Tugas lagi dikerjakan" sama
        // Muse Multi — daftar tugas terakhir per anggota,
        // legenda berjalan/stuk/selesai/gagal, tekan lama
        // tugas = opsi Ingatkan / Selesai / Hapus.
        if (showTaskDialog) {
            val taskMessages = messages.filter { message ->
                message.senderId.startsWith("bridge:") &&
                    (message.text.contains("progres:", ignoreCase = true) ||
                        message.text.contains("jadi:", ignoreCase = true) ||
                        message.text.contains("stuck:", ignoreCase = true) ||
                        message.text.contains("gagal:", ignoreCase = true))
            }
            val latestPerMember = taskMessages
                .filter { it.id !in hiddenTaskIds }
                .groupBy { it.senderLabel }
                .values.map { it.last() }
                .sortedByDescending { it.epochMs }
            // v0.3.21 (Bos): panel tugas jadi KACA — panel inline
            // GlassCard (pola Lab Kaca/kartu profil), bukan
            // AlertDialog solid: dialog window terpisah tidak bisa
            // di-blur Haze. Ikut Glass Lab + tint Dynamic.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .expandedScrim()
                    .background(Color.Black.copy(alpha = 0.15f))
                    .clickable { showTaskDialog = false },
                contentAlignment = Alignment.Center,
            ) {
                GlassCard(
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        // v0.3.26 (Bos): panel tugas dikecilin,
                        // maks 85% lebar layar, tetap tengah.
                        .fillMaxWidth(0.85f)
                        .padding(vertical = 24.dp)
                        .clickable { },
                ) {
                    Column(modifier = Modifier.padding(22.dp)) {
                        Text(
                            "Tugas lagi dikerjakan",
                            fontFamily = NeueEinstellung,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 22.sp,
                            color = p.ink,
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    Column(
                        modifier = Modifier
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (latestPerMember.isEmpty()) {
                            Text("Belum ada tugas yang dilaporkan.", color = p.inkSoft)
                        }
                        latestPerMember.forEach { message ->
                            val lower = message.text.lowercase()
                            val taskColor = when {
                                lower.contains("gagal:") -> Color.Black
                                lower.contains("stuck:") -> Color(0xFFEF4444)
                                lower.contains("jadi:") -> Color(0xFF22C55E)
                                // v0.3.26: progres lama = selesai.
                                taskStale(message.epochMs) -> Color(0xFF22C55E)
                                else -> Color(0xFFA78BFA)
                            }
                            Box {
                                Row(
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth().combinedClickable(
                                        onClick = {},
                                        onLongClick = { buzzLongPress(buzzCtx); taskMenuFor = message },
                                    ),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .padding(top = 4.dp)
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(taskColor)
                                            .border(0.5.dp, p.inkSoft, CircleShape),
                                    )
                                    Column {
                                        Text(
                                            text = displayMemberLabel(message.senderLabel),
                                            fontWeight = FontWeight.Bold,
                                            color = if (lower.contains("gagal:")) p.inkSoft else taskColor,
                                        )
                                        Text(message.text, color = p.inkSoft, fontSize = 13.sp)
                                    }
                                }
                                androidx.compose.material3.DropdownMenu(
                                    expanded = taskMenuFor?.id == message.id,
                                    onDismissRequest = { taskMenuFor = null },
                                    containerColor = p.solidSurface,
                                    modifier = Modifier.border(1.dp, p.edgeSoft, RoundedCornerShape(16.dp)),
                                ) {
                                    // v0.3.6 (Bos): opsi tugas ditekan
                                    // sama Muse Multi — Ingatkan,
                                    // Selesai, Hapus.
                                    androidx.compose.material3.DropdownMenuItem(
                                        text = { Text("Ingatkan", color = p.ink) },
                                        onClick = {
                                            taskMenuFor = null
                                            showTaskDialog = false
                                            onSend("@${displayMemberLabel(message.senderLabel)} udah nyampe mana prosesnya", null)
                                        },
                                    )
                                    androidx.compose.material3.DropdownMenuItem(
                                        text = { Text("Selesai", color = p.ink) },
                                        onClick = {
                                            val updated = hiddenTaskIds + message.id
                                            hiddenTaskIds = updated
                                            context.getSharedPreferences("elixir_hidden_tasks", android.content.Context.MODE_PRIVATE)
                                                .edit().putStringSet("ids", updated).apply()
                                            taskMenuFor = null
                                        },
                                    )
                                    androidx.compose.material3.DropdownMenuItem(
                                        text = { Text("Hapus", color = p.ink) },
                                        onClick = {
                                            val updated = hiddenTaskIds + message.id
                                            hiddenTaskIds = updated
                                            context.getSharedPreferences("elixir_hidden_tasks", android.content.Context.MODE_PRIVATE)
                                                .edit().putStringSet("ids", updated).apply()
                                            taskMenuFor = null
                                        },
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(44.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(
                                Triple("berjalan", Color(0xFFA78BFA), Color(0xFFA78BFA)),
                                Triple("stuk", Color(0xFFEF4444), Color(0xFFEF4444)),
                                Triple("selesai", Color(0xFF22C55E), Color(0xFF22C55E)),
                                Triple("gagal", Color.Black, p.ink),
                            ).forEach { (label, legendDot, legendText) ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Box(
                                        modifier = Modifier.size(8.dp).clip(CircleShape)
                                            .background(legendDot)
                                            .border(0.5.dp, p.inkSoft, CircleShape),
                                    )
                                    Text(text = label, color = legendText, fontSize = 11.sp)
                                }
                            }
                            Spacer(modifier = Modifier.weight(1f))
                            androidx.compose.material3.TextButton(
                                onClick = { showTaskDialog = false },
                            ) { Text("Tutup", color = p.btn) }
                        }
                    }
                    }
                }
            }
        }

        // Elixir v0.2.0: kartu profil anggota (spek drawer) —
        // avatar 72, nama, peran, kuota Weekly/Additional,
        // tombol Mention + Buka akun. Scrim ketuk = tutup.
        profileLabel?.let { label ->
            val account = accountForMemberLabel(accounts, label, agents, memberAliases)
            // v0.4.36: nama tampil label akun menang, kartu sama
            // persis dari chip anggota maupun akun.
            val displayLabel = account?.label ?: label
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.15f))
                    .clickable { profileLabel = null },
                contentAlignment = Alignment.Center,
            ) {
                GlassCard(
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth(0.65f)
                        .clickable { },
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        AccountAvatar(
                            account = account,
                            label = displayLabel,
                            size = 52.dp,
                            ringColor = p.btn,
                            showRing = false,
                            // v0.4.37: ketuk PP di kartu profil =
                            // ganti foto, langsung berubah di
                            // kartu akun (satu kunci kanonis).
                            onClick = {
                                if (account != null) onChangeAccountPhoto(account)
                                else onChangeSenderPhoto(displayLabel)
                            },
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = displayLabel,
                            fontFamily = NeueEinstellung, fontWeight = FontWeight.Bold,
                            fontSize = 18.4.sp, color = p.ink, maxLines = 1,
                        )
                        Text(
                            text = account?.let { "Akun Muse" } ?: "Anggota grup",
                            fontFamily = NeueEinstellung, fontSize = 12.8.sp, color = p.inkSoft,
                        )
                        // v0.3.5: ubah gelar anggota — kolom +
                        // Simpan, tampil di chip anggota.
                        var titleDraft by remember(label) {
                            mutableStateOf(roleByLabel[canonicalMemberKey(label)] ?: "")
                        }
                        var nameDraft by remember(label) {
                            mutableStateOf(displayLabel)
                        }
                        if (account != null) {
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = "Nama",
                                fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp, color = p.inkSoft,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            NfdField(
                                value = nameDraft,
                                onValueChange = { if (it.length <= 24) nameDraft = it },
                                placeholder = "Nama akun",
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "Gelar",
                            fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp, color = p.inkSoft,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        NfdField(
                            value = titleDraft,
                            onValueChange = { titleDraft = it },
                            placeholder = "mis. Koordinator",
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(999.dp))
                                .nfdGlass(RoundedCornerShape(999.dp), p.glassStrong).border(1.dp, p.edge, RoundedCornerShape(999.dp))
                                .clickable {
                                    val gelar = titleDraft.trim()
                                    // v0.4.37: gelar kunci kanonis,
                                    // varian lama dibuang; nama
                                    // diganti di grup langsung
                                    // berubah di kartu akun.
                                    val editor = titlePrefs.edit()
                                    titlePrefs.all.keys.filter {
                                        canonicalMemberKey(it) == canonicalMemberKey(displayLabel)
                                    }.forEach { editor.remove(it) }
                                    if (gelar.isBlank()) editor.remove(canonicalMemberKey(displayLabel))
                                    else editor.putString(canonicalMemberKey(displayLabel), gelar)
                                    editor.apply()
                                    titles = titles.filterKeys {
                                        canonicalMemberKey(it) != canonicalMemberKey(displayLabel)
                                    } + (canonicalMemberKey(displayLabel) to gelar)
                                    if (account != null) {
                                        onSetMemberTitle(account, gelar)
                                        val newName = nameDraft.trim()
                                        if (newName.isNotBlank() && newName != displayLabel) {
                                            onRenameMember(account, newName)
                                        }
                                    }
                                    Toast.makeText(context, "Disimpan", Toast.LENGTH_SHORT).show()
                                    profileLabel = null
                                }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Simpan",
                                fontFamily = NeueEinstellung, fontWeight = FontWeight.Bold,
                                fontSize = 13.sp, color = p.ink,
                            )
                        }
                        account?.usageQuota?.let { q ->
                            Spacer(modifier = Modifier.height(14.dp))
                            ProfileQuotaRow("Weekly", q.weeklyUsedPercent)
                            Spacer(modifier = Modifier.height(8.dp))
                            ProfileQuotaRow("Additional", q.additionalUsedPercent)
                        }
                        Spacer(modifier = Modifier.height(18.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(999.dp))
                                    .nfdGlass(RoundedCornerShape(999.dp), p.glassSoft)
                                    .border(1.dp, p.edgeSoft, RoundedCornerShape(999.dp))
                                    .clickable {
                                        input = if (input.isBlank()) "@$displayLabel " else "$input@$displayLabel "
                                        profileLabel = null
                                    }
                                    .padding(vertical = 11.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "Mention",
                                    fontFamily = NeueEinstellung, fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp, color = p.ink,
                                )
                            }
                            if (account != null) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(999.dp))
                                        .nfdGlass(RoundedCornerShape(999.dp), p.glassStrong).border(1.dp, p.edge, RoundedCornerShape(999.dp))
                                        .clickable {
                                            profileLabel = null
                                            onOpenAccount(account)
                                        }
                                        .padding(vertical = 11.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "Buka akun",
                                        fontFamily = NeueEinstellung, fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp, color = p.ink,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    // v0.4.17: sub-composable hasil pecahan NfdGroupChat
    // (method raksasa lewat batas JIT 16952 instruksi).
    @Composable
    fun GroupMsgMenuSection() {
        // v0.2.4: menu tekan lama ala Telegram (video Bos) —
        // baris reaksi emoji di atas, menu ringkas berikon di
        // bawahnya, kaca blur inline. Pesan orang lain: Balas,
        // Salin, Pilih, Bagikan. Pesan sendiri: Edit, Hapus, Pin.
        msgMenu?.let { msg ->
            val mine = msg.senderId == "user"
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .expandedScrim()
                    .background(Color.Black.copy(alpha = 0.15f))
                    .clickable(onClick = { msgMenu = null }),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.clickable(onClick = {}),
                ) {
                    // Baris reaksi emoji.
                    GlassCard(shape = RoundedCornerShape(999.dp)) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            listOf("👍", "❤️", "😂", "😮", "😢", "🙏", "🔥", "🎉", "👏").forEach { emoji ->
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .then(
                                            if (reactions[msg.id] == emoji)
                                                Modifier.nfdGlass(CircleShape, p.glassStrong)
                                            else Modifier
                                        )
                                        .border(1.dp, p.edgeSoft, CircleShape)
                                        .clickable {
                                            setReaction(msg.id, emoji)
                                            msgMenu = null
                                        }
                                        .padding(horizontal = 5.dp, vertical = 4.dp),
                                ) {
                                    Text(text = emoji, fontSize = 18.sp)
                                }
                            }
                        }
                    }
                    // Menu ringkas berikon.
                    GlassCard(
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.width(260.dp),
                    ) {
                        androidx.compose.foundation.layout.FlowRow(modifier = Modifier.padding(vertical = 6.dp), maxItemsInEachRow = 2) {
                            @Composable
                            fun item(
                                icon: androidx.compose.ui.graphics.painter.Painter,
                                label: String,
                                danger: Boolean = false,
                                action: () -> Unit,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .width(130.dp)
                                        .clickable { action() }
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    Icon(
                                        painter = icon,
                                        contentDescription = label,
                                        tint = if (danger) Color(0xFFF87171) else p.inkSoft,
                                        modifier = Modifier.size(17.dp),
                                    )
                                    Text(
                                        text = label,
                                        fontFamily = NeueEinstellung,
                                        fontSize = 13.5.sp,
                                        color = if (danger) Color(0xFFF87171) else p.ink,
                                    )
                                }
                            }
                            if (mine) {
                                item(painterResource(R.drawable.ic_dz_pen), "Edit") {
                                    editText = msg.text
                                    editMsg = msg
                                    msgMenu = null
                                }
                                item(painterResource(R.drawable.ic_dz_trash), "Hapus", danger = true) {
                                    onDeleteMessage(msg)
                                    msgMenu = null
                                    Toast.makeText(context, "Pesan dihapus", Toast.LENGTH_SHORT).show()
                                }
                                item(painterResource(R.drawable.ic_dz_clone), "Pilih teks") {
                                    textSelectMsgId = msg.id
                                    msgMenu = null
                                }
                                item(painterResource(R.drawable.ic_dz_thumbtack), "Pin") {
                                    onSendMarkerText(TeamStore.pinMessage(
                                        context, group.id, group.name, msg.id, msg.senderLabel,
                                        BridgeQuote.displayText(msg.text)))
                                    onSendMarkerText(
                                        "📌 Pesan dipin oleh Bos: ${displayMemberLabel(msg.senderLabel)}: ${BridgeQuote.displayText(msg.text).take(200)}")
                                    pinTick++
                                    Toast.makeText(context, "Pesan dipin", Toast.LENGTH_SHORT).show()
                                    msgMenu = null
                                }
                            } else {
                                item(painterResource(R.drawable.ic_dz_reply), "Balas") {
                                    // v0.3.6 (Bos): Balas = kutip
                                    // saja, tanpa @mention otomatis.
                                    replyTarget = msg
                                    msgMenu = null
                                }
                                item(painterResource(R.drawable.ic_dz_clone), "Salin") {
                                    copyMessages(listOf(msg))
                                    msgMenu = null
                                }
                                item(painterResource(R.drawable.ic_dz_clone), "Pilih teks") {
                                    textSelectMsgId = msg.id
                                    msgMenu = null
                                }
                                item(painterResource(R.drawable.ic_dz_circle_check), "Pilih") {
                                    selectedIds = setOf(msg.id)
                                    msgMenu = null
                                }
                                item(painterResource(R.drawable.ic_dz_thumbtack), "Pin") {
                                    onSendMarkerText(TeamStore.pinMessage(
                                        context, group.id, group.name, msg.id, msg.senderLabel,
                                        BridgeQuote.displayText(msg.text)))
                                    onSendMarkerText(
                                        "📌 Pesan dipin oleh Bos: ${displayMemberLabel(msg.senderLabel)}: ${BridgeQuote.displayText(msg.text).take(200)}")
                                    pinTick++
                                    Toast.makeText(context, "Pesan dipin", Toast.LENGTH_SHORT).show()
                                    msgMenu = null
                                }
                                item(painterResource(R.drawable.ic_dz_arrow_up_from_square), "Bagikan") {
                                    val share = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(
                                            android.content.Intent.EXTRA_TEXT,
                                            BridgeQuote.displayText(msg.text),
                                        )
                                    }
                                    context.startActivity(
                                        android.content.Intent.createChooser(share, "Bagikan pesan"),
                                    )
                                    msgMenu = null
                                }
                            }
                        }
                    }
                }
            }
        }

        // v0.1.8: MENU LAMPIRAN (tombol "+" di composer) — overlay
        // INLINE kaca kecil di atas composer: Kamera, Foto, Video,
        // Audio, File, Polling. Ketuk di luar = tutup.
        if (attachMenuOpen) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.15f))
                    .clickable(onClick = { attachMenuOpen = false }),
                contentAlignment = Alignment.BottomCenter,
            ) {
                GlassCard(
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth(0.78f)
                        .offset(y = (-(imeBottomPx / density.density)).dp)
                        // v0.3.1 (Bos: panel salah arah ke bawah +
                        // ketutup keyboard): panel muncul KE ATAS
                        // dari composer dan naik mengikuti keyboard
                        // (offset IME), jadi tidak pernah ketutup
                        // keyboard. Latar pekat solid Salt di bawah
                        // kaca supaya teks chat di belakang tidak
                        // tembus tumpang tindih (v0.3.7: bukan teal).
                        .padding(bottom = 84.dp)
                        .border(1.dp, p.edgeSoft, RoundedCornerShape(16.dp))
                        .clickable(enabled = true, onClick = {}),
                ) {
                    // v0.3.1 (Bos: "Di simulasi ngga gini perasaan"):
                    // panel lampiran persis simulasi — grid 3 gap 10,
                    // item radius 18 padding 13/8/11, lingkaran ikon
                    // 42, urutan Kamera/Foto/Video/Audio/File/Polling.
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        listOf(
                            Triple("Kamera", painterResource(R.drawable.ic_dz_camera), GroupAttachAction.CAMERA),
                            Triple("Foto", painterResource(R.drawable.ic_dz_image), GroupAttachAction.PHOTO),
                            Triple("Video", painterResource(R.drawable.ic_dz_video), GroupAttachAction.VIDEO),
                            Triple("Audio", painterResource(R.drawable.ic_dz_music), GroupAttachAction.AUDIO),
                            Triple("File", painterResource(R.drawable.ic_dz_file), GroupAttachAction.FILE),
                            Triple("Polling", painterResource(R.drawable.ic_dz_chart_bar), GroupAttachAction.POLL),
                        ).chunked(3).forEach { rowItems ->
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                rowItems.forEach { (label, icon, action) ->
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(16.dp))
                                            .nfdGlass(RoundedCornerShape(16.dp), p.glassSoft)
                                            .border(1.dp, p.edgeSoft, RoundedCornerShape(16.dp))
                                            .clickable {
                                                attachMenuOpen = false
                                                if (action == GroupAttachAction.POLL) {
                                                    pollQuestion = ""
                                                    pollOptions.clear()
                                                    pollOptions.add("")
                                                    pollOptions.add("")
                                                    pollDialogOpen = true
                                                } else {
                                                    onAttachAction(action)
                                                }
                                            }
                                            .padding(top = 10.dp, start = 6.dp, end = 6.dp, bottom = 8.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(7.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .nfdGlass(CircleShape, p.glassSoft)
                                                .border(1.dp, p.edge, CircleShape),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(painter = icon, contentDescription = null, tint = p.gold, modifier = Modifier.size(21.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

    }
    // v0.4.17: sub-composable hasil pecahan NfdGroupChat
    // (method raksasa lewat batas JIT 16952 instruksi).
    @Composable
    fun GroupPollDialogSection() {
        // v0.1.8: DIALOG BUAT POLLING — pertanyaan + 2..5 pilihan,
        // "Buat polling" menyimpan ke TeamStore dan mengirim marker
        // ke anggota lain (Bridge + realtime mode SKY).
        if (pollDialogOpen) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .expandedScrim()
                    .background(Color.Black.copy(alpha = 0.15f))
                    .clickable(onClick = { pollDialogOpen = false }),
                contentAlignment = Alignment.Center,
            ) {
                GlassCard(
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth(0.88f)
                        .clickable(enabled = true, onClick = {}),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("Buat polling", fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = p.ink)
                        NfdField(
                            value = pollQuestion,
                            onValueChange = { pollQuestion = it },
                            placeholder = "Pertanyaan polling…",
                        )
                        pollOptions.forEachIndexed { idx, opt ->
                            NfdField(
                                value = opt,
                                onValueChange = { pollOptions[idx] = it },
                                placeholder = "Pilihan ${idx + 1}",
                            )
                        }
                        if (pollOptions.size < 5) {
                            Text(
                                text = "+ Tambah pilihan",
                                fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp, color = p.gold,
                                modifier = Modifier.clickable { pollOptions.add("") }.padding(vertical = 4.dp),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            NfdButton(text = "Batal", onClick = { pollDialogOpen = false })
                            Spacer(modifier = Modifier.width(8.dp))
                            NfdButton(text = "Buat polling", solid = true, onClick = {
                                val opts = pollOptions.map { it.trim() }.filter { it.isNotBlank() }
                                if (pollQuestion.isBlank() || opts.size < 2) {
                                    Toast.makeText(context, "Isi pertanyaan + minimal 2 pilihan.", Toast.LENGTH_SHORT).show()
                                    return@NfdButton
                                }
                                onCreatePoll(pollQuestion.trim(), opts)
                                pollQuestion = ""
                                pollOptions.clear()
                                pollOptions.add("")
                                pollOptions.add("")
                                pollDialogOpen = false
                                pinTick++
                            })
                        }
                    }
                }
            }
        }
        if (detailOpen) {
            GlassDialog(onDismiss = { detailOpen = false }, title = group.name, confirmButton = { NfdButton(text = "Tutup", solid = true, onClick = { detailOpen = false }) }, dismissButton = {}) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(text = "$memberCount anggota · ${when (group.transportMode) { "bridge" -> "Bridge"; "realtime" -> "Realtime"; else -> "Lokal" }}", fontFamily = NeueEinstellung, fontSize = 13.sp, color = p.inkSoft)
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { memberLabels.chunked(5).forEach { col -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { col.forEach { label -> Text(text = "• $label", fontFamily = NeueEinstellung, fontSize = 14.sp, color = p.ink) } } } }
                }
            }
        }
        editMsg?.let { msg ->
            GlassDialog(
                onDismiss = { editMsg = null },
                title = "Edit pesan",
                confirmButton = {
                    NfdButton(text = "Simpan", solid = true, onClick = {
                        if (editText.isBlank()) return@NfdButton
                        onEditMessage(msg, editText)
                        editMsg = null
                    })
                },
                dismissButton = {
                    NfdButton(text = "Batal", onClick = { editMsg = null })
                },
            ) {
                    NfdField(value = editText, onValueChange = { editText = it }, placeholder = "Isi pesan", singleLine = false, modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp, max = 220.dp))
                
            }
        }
    }
    Box(modifier = Modifier.fillMaxSize()) {
        // v0.2.1: sumber Haze hanya lapisan latar — dulu membungkus
        // seluruh layar chat termasuk bubble/composer kaca, jadi
        // blur tidak pernah bekerja di sini (akar sama NfdHome).
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (hazeState != null) Modifier.haze(state = hazeState) else Modifier),
        ) {
            NfdBackground()
        }
        // v0.4.17 (Bos: "blurnya ilang", kartu profil solid/
        // tembus tajam): sumber Haze hanya wallpaper, isi chat
        // bukan sumber blur, jadi kaca dialog tidak pernah
        // mem-blur chat di belakangnya. Isi chat di-blur
        // langsung selama overlay/dialog terbuka (radius ikut
        // Glass Lab/Material; Warna Solid = tanpa blur),
        // permukaan dialog tetap kaca seperti semula.
        val overlayOpen = showTaskDialog || profileLabel != null ||
            msgMenu != null || attachMenuOpen || pollDialogOpen || pollToDelete != null || pollResultsFor != null ||
            detailOpen || editMsg != null
        val overlayBlurDp = if (overlayOpen) lab.materialBlur() ?: 0f else 0f
        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(if (overlayBlurDp > 0f) Modifier.blur(overlayBlurDp.dp) else Modifier)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
        GroupHeaderSection()
        GroupControlsSection()
        GroupBodySection()
        } // Column luar

        GroupTaskProfileSection()
        GroupMsgMenuSection()
        GroupPollDialogSection()
        // v0.4.21: konfirmasi hapus poling (tekan lama kartu).
        pollToDelete?.let { poll ->
            GlassDialog(
                onDismiss = { pollToDelete = null },
                title = "Hapus",
                confirmButton = {
                    NfdButton(text = "Hapus", solid = true, onClick = {
                        onDeletePoll(poll.id)
                        pollToDelete = null
                        pinTick++
                    })
                },
                dismissButton = {
                    NfdButton(text = "Batal", onClick = { pollToDelete = null })
                },
            ) {
                Text(
                    text = "\u201c${poll.question}\u201d dihapus permanen dari grup ini.",
                    fontFamily = NeueEinstellung, fontSize = 13.sp, color = p.inkSoft,
                )
            }
        }
        // v0.4.22: "Lihat hasil" — rincian siapa vote opsi apa.
        pollResultsFor?.let { poll ->
            GlassDialog(
                onDismiss = { pollResultsFor = null },
                title = poll.question,
                confirmButton = {
                    NfdButton(text = "Tutup", solid = true, onClick = { pollResultsFor = null })
                },
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    poll.options.forEach { opt ->
                        val fraction = (opt.votes.toFloat() / memberCount.coerceAtLeast(1)).takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "${opt.text} \u00b7 ${(fraction * 100).toInt()}% \u00b7 ${opt.votes} vote",
                                fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp, color = p.ink,
                            )
                            Text(
                                text = if (opt.voters.isNotEmpty()) opt.voters.map { displayMemberLabel(it) }.distinct().joinToString(", ")
                                    else if (opt.votes > 0) "Pemilih tidak tercatat"
                                    else "Belum ada yang vote",
                                fontFamily = NeueEinstellung, fontSize = 12.sp, color = p.inkSoft,
                            )
                        }
                    }
                }
            }
        }
    }
}

// ======================================================================
// DIALOG
// ======================================================================

/**
 * v0.3.23 (Bos: "Ini ngga di bikin glash?"): dialog kaca
 * netral pola panel tugas/menu tekan lama v0.3.21 — panel
 * inline GlassCard + scrim ketuk-tutup, bukan AlertDialog
 * solid. Mode kaca = kaca netral tidak ikut Dynamic;
 * mode Warna Solid = balik solid (GlassCard yang mengatur).
 * Kaca ya kaca, solid ya solid.
 */
/**
 * v0.3.25 (Bos: "Lubliat kotak di panel grup?"): scrim dialog
 * inline dirender di dalam kotak konten halaman (padding 16dp),
 * jadi tepi scrim berhenti sebelum tepi layar dan terbaca
 * sebagai garis kotak mengelilingi panel halaman (Tampilan +
 * kartu grup). Scrim diperluas melewati batas wadahnya ke
 * segala arah — pusat panel tidak bergeser — supaya gelapnya
 * menyambung layar penuh tanpa tepi kotak. Berlaku semua
 * dialog inline pola ini (Grup/Chat/Akun/Agen).
 */
fun Modifier.expandedScrim(): Modifier = layout { measurable, constraints ->
    if (!constraints.hasBoundedWidth || !constraints.hasBoundedHeight) {
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    } else {
        val extraX = 32.dp.roundToPx()
        val extraY = 240.dp.roundToPx()
        val placeable = measurable.measure(
            constraints.copy(
                minWidth = constraints.maxWidth + extraX * 2,
                maxWidth = constraints.maxWidth + extraX * 2,
                minHeight = constraints.maxHeight + extraY * 2,
                maxHeight = constraints.maxHeight + extraY * 2,
            )
        )
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeable.place(-extraX, -extraY)
        }
    }
}

/**
 * v0.4.17: host dialog di akar NfdHome. Dialog dirender di
 * luar kotak konten supaya konten (daftar/chat) bisa di-blur
 * di belakangnya tanpa ikut mem-blur dialognya sendiri.
 * Tanpa host (mis. layar chat grup) dialog tampil inline
 * seperti semula dan isi chat yang di-blur.
 */
class GlassDialogHost {
    var entry by mutableStateOf<Pair<Any, @Composable () -> Unit>?>(null)
}

val LocalGlassDialogHost = compositionLocalOf<GlassDialogHost?> { null }

@Composable
private fun HostedDialog(ui: @Composable () -> Unit): Boolean {
    val host = LocalGlassDialogHost.current ?: return false
    val token = remember { Any() }
    SideEffect { host.entry = token to ui }
    DisposableEffect(token) {
        onDispose { if (host.entry?.first === token) host.entry = null }
    }
    return true
}

@Composable
fun GlassDialog(
    onDismiss: () -> Unit,
    title: String? = null,
    confirmButton: (@Composable () -> Unit)? = null,
    dismissButton: (@Composable () -> Unit)? = null,
    // v0.4.7 (Bos): panel menu tekan lama lebih kecil/sempit.
    widthFraction: Float = 0.85f,
    content: @Composable () -> Unit = {},
) {
    val p = NfdColors
    val drawerShift = LocalDrawerShiftDp.current
    val ui: @Composable () -> Unit = {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .offset(x = (-drawerShift).dp)
            .expandedScrim()
            .background(Color.Black.copy(alpha = 0.15f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        GlassCard(
            shape = RoundedCornerShape(16.dp),
            showBorder = true,
            modifier = Modifier
                .fillMaxWidth(widthFraction)
                .padding(horizontal = 24.dp, vertical = 24.dp)
                .clickable { },
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                if (title != null) {
                    Text(
                        title,
                        fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                        fontSize = 17.sp, color = p.ink,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
                Box(modifier = Modifier.heightIn(max = 440.dp)) {
                    content()
                }
                if (confirmButton != null || dismissButton != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        dismissButton?.invoke()
                        if (dismissButton != null && confirmButton != null) {
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        confirmButton?.invoke()
                    }
                }
            }
        }
    }
    }
    if (!HostedDialog(ui)) ui()
}

@Composable
fun AddAccountDialog(
    suggestedLabel: String,
    onDismiss: () -> Unit,
    onCreate: (String, String) -> Unit,
) {
    val p = NfdColors
    var label by remember { mutableStateOf(suggestedLabel) }
    var accentId by remember { mutableStateOf(AccentPreset.GOLD.id) }
    GlassDialog(
        onDismiss = onDismiss,
        title = "Tambah akun",
        confirmButton = {
            NfdButton(text = "Buat & buka", solid = true, onClick = {
                if (label.isBlank()) return@NfdButton
                onCreate(label.trim(), accentId)
            })
        },
        dismissButton = {
            NfdButton(text = "Batal", onClick = onDismiss)
        },
    ) {
            Column {
                NfdField(value = label, onValueChange = { if (it.length <= 24) label = it }, placeholder = "Nama akun")
                Spacer(modifier = Modifier.height(12.dp))
                Text("Warna aksen", fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = p.inkSoft)
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AccentPreset.entries.forEach { preset ->
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(preset.color)
                                .border(
                                    width = if (preset.id == accentId) 2.dp else 1.dp,
                                    color = if (preset.id == accentId) p.ink else p.edgeSoft,
                                    shape = CircleShape,
                                )
                                .clickable { accentId = preset.id },
                        )
                    }
                }
            }
        
    }
}

@Composable
fun GroupMenuDialog(
    group: LocalGroup,
    onDismiss: () -> Unit,
    onOpen: () -> Unit = {},
    onEdit: () -> Unit,
    onEditMembers: () -> Unit = {},
    onChangePhoto: () -> Unit = {},
    onDelete: () -> Unit,
    onAdd: () -> Unit,
    onTogglePin: () -> Unit = {},
) {
    val p = NfdColors
    val drawerShift = LocalDrawerShiftDp.current
    val ui: @Composable () -> Unit = {
    // v0.3.21 (Bos): menu tekan lama kartu grup jadi KACA —
    // panel inline GlassCard (pola panel tugas/Lab Kaca),
    // bukan AlertDialog solid. Item + fungsi tidak berubah.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .offset(x = (-drawerShift).dp)
            .expandedScrim()
            .background(Color.Black.copy(alpha = 0.15f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        GlassCard(
            shape = RoundedCornerShape(16.dp),
            showBorder = true,
            modifier = Modifier
                .fillMaxWidth(0.62f)
                .padding(horizontal = 24.dp, vertical = 24.dp)
                .clickable { },
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(group.name, fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = p.ink)
                Spacer(modifier = Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                // Menu kartu grup (long-press / titik tiga): Sematkan,
                // Edit, Hapus, Tambah. Sematkan pindah ke sini saat
                // tombol pin di kartu diganti titik tiga (v0.1.6).
                // v0.4.7 (Bos): 3 baris kecil (2+2+2), sama panel lain.
                listOf(
                    "Buka" to onOpen,
                    "Edit" to onEdit,
                    // v0.4.10 (Bos): Edit anggota grup (tambah/hapus).
                    "Edit anggota" to onEditMembers,
                    "Ganti profil grup" to onChangePhoto,
                    "Hapus" to onDelete,
                    "Tambah" to onAdd,
                    (if (group.pinned) "Lepas sematan" else "Sematkan grup") to onTogglePin,
                ).chunked(2).forEach { rowItems ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        rowItems.forEach { (label, action) ->
                            Text(
                                text = label,
                                fontFamily = NeueEinstellung, fontSize = 13.5.sp,
                                color = if (label == "Hapus") p.bad else p.ink,
                                maxLines = 1,
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable(onClick = action)
                                    .padding(vertical = 5.dp),
                            )
                        }
                    }
                }
            }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    NfdButton(text = "Tutup", onClick = onDismiss)
                }
            }
        }
    }
    }
    if (!HostedDialog(ui)) ui()
}

@Composable
fun RenameGroupDialog(
    group: LocalGroup,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    val p = NfdColors
    var name by remember { mutableStateOf(group.name) }
    GlassDialog(
        onDismiss = onDismiss,
        title = "Edit grup",
        confirmButton = {
            NfdButton(text = "Simpan", solid = true, onClick = {
                if (name.isBlank()) return@NfdButton
                onSave(name.trim())
            })
        },
        dismissButton = {
            NfdButton(text = "Batal", onClick = onDismiss)
        },
    ) {
            NfdField(value = name, onValueChange = { if (it.length <= 32) name = it }, placeholder = "Nama grup")
        
    }
}

@Composable
fun AgentMenuDialog(
    agent: NfdAgent,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onAdd: () -> Unit,
) {
    val p = NfdColors
    GlassDialog(
        onDismiss = onDismiss,
        title = agent.name,
        widthFraction = 0.62f,
        confirmButton = {
            NfdButton(text = "Tutup", onClick = onDismiss)
        },
    ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                // v0.4.7 (Bos): menu long-press kartu agen 3 baris
                // kecil: Edit, Hapus, Tambah.
                listOf("Edit agen" to onEdit, "Hapus agen" to onDelete, "Tambah agen" to onAdd).forEach { (label, action) ->
                    Text(
                        text = label,
                        fontFamily = NeueEinstellung, fontSize = 13.5.sp,
                        color = if (label == "Hapus agen") p.bad else p.ink,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = action)
                            .padding(vertical = 5.dp),
                    )
                }
            }
        
    }
}

@Composable
fun AccountMenuDialog(
    account: MuseAccount,
    onDismiss: () -> Unit,
    onOpen: () -> Unit = {},
    onRename: () -> Unit,
    onReset: () -> Unit,
    onDelete: () -> Unit,
    onAdd: () -> Unit = {},
) {
    val p = NfdColors
    GlassDialog(
        onDismiss = onDismiss,
        title = account.label,
        widthFraction = 0.62f,
        confirmButton = {
            NfdButton(text = "Tutup", onClick = onDismiss)
        },
    ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                // v0.4.7 (Bos): menu long-press akun 3 baris kecil
                // (2+2+1): Buka/Edit, Hapus/Tambah, Reset sesi.
                listOf("Buka" to onOpen, "Edit" to onRename, "Hapus" to onDelete, "Tambah" to onAdd, "Reset sesi" to onReset)
                    .chunked(2).forEach { rowItems ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            rowItems.forEach { (label, action) ->
                                Text(
                                    text = label,
                                    fontFamily = NeueEinstellung, fontSize = 13.5.sp,
                                    color = if (label == "Hapus") p.bad else p.ink,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable(onClick = action)
                                        .padding(vertical = 5.dp),
                                )
                            }
                            if (rowItems.size == 1) Spacer(modifier = Modifier.weight(1f))
                        }
                    }
            }
        
    }
}

@Composable
fun RenameAccountDialog(
    account: MuseAccount,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    val p = NfdColors
    var label by remember { mutableStateOf(account.label) }
    GlassDialog(
        onDismiss = onDismiss,
        title = "Ganti nama",
        confirmButton = {
            NfdButton(text = "Simpan", solid = true, onClick = {
                if (label.isBlank()) return@NfdButton
                onSave(label.trim())
            })
        },
        dismissButton = {
            NfdButton(text = "Batal", onClick = onDismiss)
        },
    ) {
            NfdField(value = label, onValueChange = { if (it.length <= 24) label = it }, placeholder = "Nama akun")
        
    }
}

/** v0.4.18 (Bos: "Semua penanda pilihan bikin bulat yg ada di app",
 *  "Jangan kotak"): penanda pilihan lingkaran — terpilih lingkaran
 *  terisi + centang gelap di dalamnya, tidak terpilih lingkaran
 *  kosong. Mengganti Checkbox kotak di semua dialog (Buat grup,
 *  Edit anggota, Broadcast); centang putih di kotak putih lama
 *  membuat status terpilih kelihatan kosong. */
@Composable
private fun RoundSelectMark(checked: Boolean) {
    val p = NfdColors
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(if (checked) p.gold else Color.Transparent)
            .border(
                1.5.dp,
                if (checked) p.gold else p.inkSoft,
                CircleShape
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Icon(
                painter = painterResource(R.drawable.ic_dz_check),
                contentDescription = null,
                tint = Color.Black,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@Composable
fun CreateGroupDialog(
    accounts: List<MuseAccount>,
    onDismiss: () -> Unit,
    onCreate: (String, List<String>) -> Unit,
) {
    val p = NfdColors
    var name by remember { mutableStateOf("") }
    val selected = remember { mutableStateListOf<String>() }
    GlassDialog(
        onDismiss = onDismiss,
        title = "Buat grup",
        confirmButton = {
            NfdButton(text = "Buat grup", solid = true, onClick = {
                if (name.isBlank() || selected.isEmpty()) return@NfdButton
                onCreate(name.trim(), selected.toList())
            })
        },
        dismissButton = {
            NfdButton(text = "Batal", onClick = onDismiss)
        },
    ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                NfdField(value = name, onValueChange = { if (it.length <= 32) name = it }, placeholder = "Nama grup")
                Spacer(modifier = Modifier.height(12.dp))
                Text("Anggota", fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = p.inkSoft)
                accounts.forEach { account ->
                    val checked = account.id in selected
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (checked) selected.remove(account.id) else selected.add(account.id)
                            }
                            .padding(vertical = 4.dp),
                    ) {
                        RoundSelectMark(checked = checked)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = account.label,
                            fontFamily = NeueEinstellung, fontSize = 15.sp, color = p.ink,
                        )
                    }
                }
            }
        
    }
}


@Composable
fun EditMembersDialog(
    group: LocalGroup,
    accounts: List<MuseAccount>,
    onDismiss: () -> Unit,
    onSave: (List<String>) -> Unit,
) {
    val p = NfdColors
    // v0.4.10 (Bos): tambah/hapus anggota grup yang sudah ada,
    // centang awal = anggota sekarang.
    val selected = remember(group.id) {
        mutableStateListOf<String>().apply { addAll(group.memberIds) }
    }
    GlassDialog(
        onDismiss = onDismiss,
        title = "Edit anggota",
        confirmButton = {
            NfdButton(text = "Simpan", solid = true, onClick = {
                if (selected.isEmpty()) return@NfdButton
                onSave(selected.toList())
            })
        },
        dismissButton = {
            NfdButton(text = "Batal", onClick = onDismiss)
        },
    ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                Text(group.name, fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = p.inkSoft)
                Spacer(modifier = Modifier.height(8.dp))
                accounts.forEach { account ->
                    val checked = account.id in selected
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (checked) selected.remove(account.id) else selected.add(account.id)
                            }
                            .padding(vertical = 4.dp),
                    ) {
                        RoundSelectMark(checked = checked)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = account.label,
                            fontFamily = NeueEinstellung, fontSize = 15.sp, color = p.ink,
                        )
                    }
                }
            }
    }
}

/** v0.4.12 (Bos): dialog Broadcast halaman Chat — pilih akun
 *  (default semua tercentang), tulis pesan, kirim sekali ke
 *  chat pribadi tiap akun terpilih lewat broadcastPrivate. */
@Composable
fun BroadcastDialog(
    accounts: List<MuseAccount>,
    onDismiss: () -> Unit,
    onSend: (List<String>, String) -> Unit,
) {
    val p = NfdColors
    var text by remember { mutableStateOf("") }
    val selected = remember {
        mutableStateListOf<String>().apply { addAll(accounts.map { it.id }) }
    }
    val allSelected = accounts.isNotEmpty() && selected.size == accounts.size
    GlassDialog(
        onDismiss = onDismiss,
        title = "Broadcast",
        confirmButton = {
            NfdButton(
                text = "Kirim ke ${selected.size} akun",
                solid = true,
                enabled = selected.isNotEmpty() && text.isNotBlank(),
                onClick = {
                    if (selected.isEmpty() || text.isBlank()) return@NfdButton
                    onSend(selected.map { "acc:$it" }, text.trim())
                },
            )
        },
        dismissButton = {
            NfdButton(text = "Batal", onClick = onDismiss)
        },
    ) {
        // v0.4.14 (Bos): kolom pesan di atas, daftar akun grid 3
        // kolom di bawahnya (scroll di dalam dialog), tombol tetap.
        Column {
            Text(
                "Kirim ke chat pribadi akun terpilih",
                fontFamily = NeueEinstellung, fontSize = 13.sp, color = p.inkSoft,
            )
            Spacer(modifier = Modifier.height(8.dp))
            NfdField(
                value = text,
                onValueChange = { text = it },
                placeholder = "Tulis pesan broadcast…",
                singleLine = false,
                modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
            )
            Spacer(modifier = Modifier.height(12.dp))
            Column(
                modifier = Modifier
                    .heightIn(max = 264.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                val items: List<MuseAccount?> = listOf(null) + accounts
                items.chunked(3).forEach { rowItems ->
                    Row(modifier = Modifier.fillMaxWidth()) {
                        rowItems.forEach { account ->
                            val isAll = account == null
                            val checked = if (isAll) allSelected else account!!.id in selected
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        if (isAll) {
                                            if (allSelected) selected.clear()
                                            else {
                                                selected.clear()
                                                selected.addAll(accounts.map { it.id })
                                            }
                                        } else if (checked) selected.remove(account!!.id)
                                        else selected.add(account!!.id)
                                    }
                                    .padding(vertical = 2.dp),
                            ) {
                                RoundSelectMark(checked = checked)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isAll) "Semua akun" else account!!.label,
                                    fontFamily = NeueEinstellung,
                                    fontWeight = if (isAll) FontWeight.SemiBold else FontWeight.Normal,
                                    fontSize = 14.sp, color = p.ink,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        repeat(3 - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatsRow(
    accounts: List<MuseAccount>,
    agents: List<NfdAgent>,
    groupMessages: List<LocalGroupMessage>,
) {
    val p = NfdColors
    val active = accounts.count { accountStatusOf(it) == "aktif" }
    val avgWeekly = accounts.mapNotNull { it.usageQuota?.weeklyUsedPercent }.let {
        if (it.isEmpty()) null else it.average().toInt()
    }
    val todayStart = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val todayCount = groupMessages.count { it.epochMs >= todayStart }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard(num = "$active", numSmall = "/${accounts.size}", label = "Akun aktif", modifier = Modifier.weight(1f))
            StatCard(num = if (avgWeekly == null) "—" else "$avgWeekly%", numSmall = "", label = "Rata-rata kuota Weekly terpakai", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard(num = "${agents.count { it.on }}", numSmall = "", label = "Agen menyala", modifier = Modifier.weight(1f))
            StatCard(num = "$todayCount", numSmall = "", label = "Pesan hari ini", modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun StatCard(num: String, numSmall: String, label: String, modifier: Modifier = Modifier) {
    val p = NfdColors
    GlassCard(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = num,
                    fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                    fontSize = 26.sp, color = p.ink, lineHeight = 26.sp,
                )
                if (numSmall.isNotEmpty()) {
                    Text(
                        text = numSmall,
                        fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp, color = p.inkSoft,
                    )
                }
            }
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = label,
                fontFamily = NeueEinstellung, fontSize = 13.sp, color = p.inkSoft,
                letterSpacing = 0.5.sp,
            )
        }
    }
}

@Composable
private fun SessionRow(label: String, value: String) {
    val p = NfdColors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, fontFamily = NeueEinstellung, fontSize = 14.sp, color = p.inkSoft)
        Text(text = value, fontFamily = NeueEinstellung, fontSize = 13.sp, color = p.ink)
    }
}

// ======================================================================
// LAB KACA (seperti Velix): atur blur, opasitas kaca, glow, scrim.
// Perubahan langsung tersimpan + diterapkan ke seluruh UI.
// ======================================================================

@Composable
fun GlassLabDialog(onDismiss: () -> Unit) {
    val p = NfdColors
    val context = LocalContext.current
    val lab = GlassLabState.current
    // Panel INLINE (bukan AlertDialog): dialog memakai window terpisah
    // sehingga Haze tidak bisa blur latar di baliknya. Panel ini
    // dirender di window yang sama dengan sumber Haze (NfdHome),
    // jadi blur backdrop di balik kartu kacanya NYATA.
    Box(modifier = Modifier.fillMaxSize()) {
        // Scrim redup — ketuk untuk tutup.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.15f))
                .clickable(onClick = onDismiss),
        )
        GlassCard(
            shape = RoundedCornerShape(16.dp),
            // Panel di bawah layar: blur-nya slider "Blur latar
            // bawah" (dock sudah dibuang di UI drawer, slider itu
            // kini mengatur panel bawah + composer — nyata berubah).
            blurDpOverride = lab.bottomBlurDpEfektif,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 24.dp),
        ) {
            Column(
                modifier = Modifier
                    .padding(22.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Lab Kaca", fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, color = p.ink)
                GlassLabSlider(
                    label = "Besar blur",
                    valueText = "${lab.blurDp.toInt()} dp",
                    value = lab.blurDp,
                    range = 0f..40f,
                    onChange = { GlassLabState.update(context, lab.copy(blurDp = it)) },
                )
                GlassLabSlider(
                    label = "Opasitas kaca",
                    valueText = "${(lab.glassAlpha * 100).toInt()}%",
                    value = lab.glassAlpha,
                    range = 0.30f..0.90f,
                    onChange = { GlassLabState.update(context, lab.copy(glassAlpha = it)) },
                )
                // v0.3.12 (Bos): tulisan tetap 0..100%, kekuatan
                // efeknya yang dua kali lipat (lihat NfdTheme).
                GlassLabSlider(
                    label = "Blur latar",
                    valueText = "${(lab.glowAlpha * 100).toInt()}%",
                    value = lab.glowAlpha,
                    range = 0f..1f,
                    onChange = { GlassLabState.update(context, lab.copy(glowAlpha = it)) },
                )
                // v0.1.6: blur wallpaper/background area bawah layar
                // (di belakang dock), terpisah dari "Blur latar".
                GlassLabSlider(
                    label = "Blur latar bawah",
                    valueText = "${lab.bottomBlurDp.toInt()} dp",
                    value = lab.bottomBlurDp,
                    range = 0f..40f,
                    onChange = { GlassLabState.update(context, lab.copy(bottomBlurDp = it)) },
                )
                GlassLabSlider(
                    label = "Bayangan kartu (ngambang)",
                    valueText = "${lab.shadowDp.toInt()} dp",
                    value = lab.shadowDp,
                    range = 0f..36f,
                    onChange = { GlassLabState.update(context, lab.copy(shadowDp = it)) },
                )
                GlassLabSlider(
                    label = "Cahaya tepi atas",
                    valueText = "${(lab.edgeHighlight * 100).toInt()}%",
                    value = lab.edgeHighlight,
                    range = 0f..0.9f,
                    onChange = { GlassLabState.update(context, lab.copy(edgeHighlight = it)) },
                )
                GlassLabSlider(
                    label = "Scrim gelap",
                    valueText = "${(lab.scrimAlpha * 100).toInt()}%",
                    value = lab.scrimAlpha,
                    range = 0f..1f,
                    onChange = { GlassLabState.update(context, lab.copy(scrimAlpha = it)) },
                )
                Text(
                    text = "Scrim tebal + kaca pekat = teks tetap terbaca walau wallpaper tembus samar.",
                    fontFamily = NeueEinstellung, fontSize = 13.sp, color = p.inkSoft,
                    modifier = Modifier.padding(top = 6.dp),
                )
                // Tema Warna Dinamis ala Salt: saklar, default menyala
                // di Android 12+; mati = aksen kembali ke emas tema.
                // Di bawah 12 saklar nonaktif + keterangan seperti Salt.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Tema Warna Dinamis",
                            fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp, color = p.ink,
                        )
                        Text(
                            text = "Hanya mendukung sistem Android versi 12 atau lebih baru",
                            fontFamily = NeueEinstellung, fontSize = 13.sp, color = p.inkSoft,
                        )
                    }
                    PillSwitch(
                        checked = lab.dynamicTheme,
                        onCheckedChange = { GlassLabState.update(context, lab.copy(dynamicTheme = it)) },
                        enabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    NfdButton(
                        text = "Reset",
                        onClick = { GlassLabState.update(context, GlassLab.Default) },
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    NfdButton(text = "Tutup", solid = true, onClick = onDismiss)
                }
            }
        }
    }
}

@Composable
private fun GlassLabSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    val p = NfdColors
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text = label, fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = p.ink)
            Text(text = valueText, fontFamily = NeueEinstellung, fontSize = 13.sp, color = p.gold)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = androidx.compose.material3.SliderDefaults.colors(
                thumbColor = p.gold2,
                activeTrackColor = p.gold2,
                inactiveTrackColor = p.track,
            ),
        )
    }
}

@Composable
private fun ProfileQuotaRow(label: String, percent: Int?) {
    val p = NfdColors
    val lab = LocalGlassLab.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = label,
            fontFamily = NeueEinstellung, fontSize = 11.52.sp, color = p.inkSoft,
            modifier = Modifier.width(74.dp), maxLines = 1,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(4.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(Color.White.copy(alpha = 0.13f)),
        ) {
            if (percent != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(percent.coerceIn(0, 100) / 100f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(
                            Brush.horizontalGradient(
                                if (lab.dynamicTheme) listOf(p.ok, p.ok)
                                else listOf(p.gold, p.gold2)
                            )
                        ),
                )
            }
        }
        Text(
            text = percent?.let { "$it%" } ?: "—",
            fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
            fontSize = 11.52.sp, color = p.ink,
            modifier = Modifier.width(38.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
        )
    }
}
