package com.elixir.ai.ui

import androidx.compose.ui.res.painterResource

import com.elixir.ai.R


import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.delay
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

/**
 * Layar akun (WebView muse.ai).
 *
 * v1.9.202: header WebView dibuat seperti screenshot (Rio/REX) — bar gelap
 * #1E2126 di atas WebView: tombol home bulat di kiri, pill akun di tengah
 * (avatar bulat, nama, % kuota biru, chevron dropdown untuk pindah akun),
 * lalu ikon cari (biru), refresh, dan menu titik-tiga di kanan.
 * Menggantikan floating quick-bar/pill yang melayang di atas WebView.
 * Area chat (avatar + nama + status, bubble gelap) dan composer bawah
 * adalah isi halaman muse.ai di dalam WebView itu sendiri — tidak diubah.
 * Menu titik-tiga berisi OPSI standar (Edit, Hapus, Tambah akun) plus
 * fungsi quick-bar lama — TANPA item tema. Satu tema saja: Kaca Elegan.
 */

// Warna header WebView — persis Muse Multi v1.9.202-205 / screenshot Bos
// (19234_51_k7p3.jpg). Header ini memang gelap, bukan kaca.
private val WebHeaderBg = Color(0xFF1E2126)
private val WebHeaderSurface = Color(0xFF26292E)
private val WebHeaderBorder = Color(0xFF2E3238)
private val WebHeaderText = Color(0xFFF7F7F5)
private val WebHeaderMuted = Color(0xFF8A948D)
private val WebHeaderBlue = Color(0xFF4A9EFF)
private val WebHeaderMenu = Color(0xFF141816)
private val WebHeaderMint = Color(0xFF7BF1A8)
private val WebHeaderYellow = Color(0xFFA78BFA)

@Composable
fun WebViewWorkspaceScreen(
    activeAccount: MuseAccount,
    allAccounts: List<MuseAccount>,
    renderEpoch: Int,
    webViewFactory: (Context, MuseAccount, (Int) -> Unit) -> WebView,
    onBackToAccounts: () -> Unit,
    onSwitchAccount: (MuseAccount) -> Unit,
    onSyncUsage: (WebView) -> Unit,
    onWebAction: (String) -> Unit,
    onSetTitle: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val p = NfdColors

    var loadProgress by remember(activeAccount.id) { mutableIntStateOf(0) }
    var currentWebView by remember(activeAccount.id) { mutableStateOf<WebView?>(null) }
    var switcherMenuExpanded by remember(activeAccount.id) { mutableStateOf(false) }
    var overflowMenuExpanded by remember(activeAccount.id) { mutableStateOf(false) }
    var showTitleDialog by remember(activeAccount.id) { mutableStateOf(false) }
    var titleInput by remember(activeAccount.id, activeAccount.title) {
        mutableStateOf(activeAccount.title)
    }
    val latestOnBackToAccounts by rememberUpdatedState(onBackToAccounts)
    val latestOnSwitchAccount by rememberUpdatedState(onSwitchAccount)
    val latestOnSyncUsage by rememberUpdatedState(onSyncUsage)
    val latestOnWebAction by rememberUpdatedState(onWebAction)

    // v1.9.205: WebView JANGAN di-resize saat keyboard buka/tutup —
    // v1.9.204 masih lompat di video Bos (akun NFD, 11 detik, 11:29).
    // Frame video: keyboard buka chat geser ke atas (pesan atas kepotong),
    // keyboard tutup chat balik ke posisi semula. Akar masalah v1.9.204:
    // klaim "resize SEKALI" itu salah — animateDpAsState menginterpolasi
    // ~13 tinggi perantara selama 220ms, tiap frame = satu resize viewport
    // buat halaman muse.ai (reflow + scroll-anchor dihitung ulang tiap
    // kali), ditambah 120ms jeda saat keyboard sudah meluncur menutup
    // composer sementara WebView masih setinggi penuh, jadi halaman sempat
    // focus-scroll sendiri lalu dilawan resize Compose. Di sini ukuran
    // layout WebView TIDAK PERNAH berubah (weight 1f, tanpa padding bawah):
    // inset keyboard LANGSUNG dipakai sebagai webView.translationY di blok
    // update AndroidView di bawah — murni geser visual, viewport halaman
    // tetap, jadi tidak ada reflow/scroll-anchor sama sekali. Holder
    // AndroidView (clipChildren default) memotong WebView yang terangkat
    // ke batas Box, jadi tidak menimpa header; sentuhan ikut translationY,
    // jadi tap tetap tepat. Sebagai pengaman, posisi scroll dokumen
    // (webView.scrollY) disimpan saat keyboard mulai buka dan dikembalikan
    // sekali setelah keyboard penuh buka/tutup, melawan focus-scroll
    // Chromium bila itu masih terjadi.
    val density = LocalDensity.current
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val imeIsOpen = imeBottomPx > 0
    var savedScrollY by remember { mutableIntStateOf(0) }
    var imeWasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(imeIsOpen) {
        val webView = currentWebView
        if (imeIsOpen && !imeWasOpen) {
            savedScrollY = webView?.scrollY ?: 0
            imeWasOpen = true
            delay(350)
            webView?.let { it.scrollTo(it.scrollX, savedScrollY) }
        } else if (!imeIsOpen && imeWasOpen) {
            imeWasOpen = false
            delay(150)
            webView?.let { it.scrollTo(it.scrollX, savedScrollY) }
        }
    }

    BackHandler {
        val webView = currentWebView
        if (webView != null && webView.canGoBack()) {
            webView.goBack()
        } else {
            latestOnBackToAccounts()
        }
    }

    // v1.9.141: satu-satunya inset sistem di layar akun ada di sini.
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(p.bgEnd)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Header WebView seperti screenshot: bar gelap #1E2126 full-width,
        // home bulat | pill akun | cari, refresh, menu. Tetap di atas,
        // WebView mengisi sisanya. BUKAN pil kaca — header ini memang bar
        // gelap seperti Muse Multi v1.9.202-205.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(WebHeaderBg)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Tombol home bulat (kembali ke daftar akun).
            Surface(
                onClick = { latestOnBackToAccounts() },
                shape = CircleShape,
                color = WebHeaderSurface,
                border = BorderStroke(1.dp, WebHeaderBorder),
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_dz_house_chimney_blank),
                        contentDescription = "Kembali ke daftar akun",
                        tint = WebHeaderText,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Pill akun: avatar bulat, nama, % kuota biru, chevron.
            // Ketuk untuk pindah akun (dropdown).
            Box {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = WebHeaderSurface,
                    border = BorderStroke(1.dp, WebHeaderBorder),
                    modifier = Modifier.clickable { switcherMenuExpanded = true }
                ) {
                    Row(
                        modifier = Modifier
                            .height(44.dp)
                            .padding(start = 6.dp, end = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AccountAvatar(
                            account = activeAccount,
                            label = activeAccount.label,
                            size = 32.dp,
                            ringColor = activeAccount.accentColor,
                            showRing = false
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = activeAccount.label,
                            style = MaterialTheme.typography.titleMedium,
                            color = WebHeaderText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        activeAccount.usageQuota?.weeklyUsedPercent?.let { pct ->
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "$pct%",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = p.gold2,
                                maxLines = 1
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            painter = painterResource(R.drawable.ic_dz_chevron_down),
                            contentDescription = "Pindah akun",
                            tint = WebHeaderMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                DropdownMenu(
                    expanded = switcherMenuExpanded,
                    onDismissRequest = { switcherMenuExpanded = false },
                    containerColor = WebHeaderMenu,
                    modifier = Modifier.border(1.dp, p.edgeSoft, RoundedCornerShape(16.dp))
                ) {
                    allAccounts.forEach { account ->
                        val isCurrent = account.id == activeAccount.id
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (isCurrent) "${account.label} (Aktif)" else account.label,
                                    color = if (isCurrent) p.gold2 else WebHeaderText
                                )
                            },
                            leadingIcon = {
                                // v0.4.39 (Bos: titik hijau ganti PP
                                // sesuai yg mreka pake, otomatis
                                // berubah kalo mreka ubah): foto
                                // profil akun dari sumber yang sama
                                // dengan kartu akun/grup
                                // (ProfilePhotoStore revision),
                                // jadi ikut berubah sendiri.
                                AccountAvatar(
                                    account = account,
                                    label = account.label,
                                    size = 28.dp,
                                    ringColor = account.accentColor,
                                    showRing = false
                                )
                            },
                            onClick = {
                                switcherMenuExpanded = false
                                latestOnSwitchAccount(account)
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            IconButton(
                onClick = { latestOnWebAction("hatch-nav-search") },
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_dz_search),
                    contentDescription = "Cari di muse.ai",
                    tint = p.gold2,
                    modifier = Modifier.size(24.dp)
                )
            }

            IconButton(
                onClick = { currentWebView?.reload() },
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_dz_rotate),
                    contentDescription = "Muat ulang halaman",
                    tint = WebHeaderText,
                    modifier = Modifier.size(24.dp)
                )
            }

            Box {
                IconButton(
                    onClick = { overflowMenuExpanded = true },
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_dz_dots_vertical),
                        contentDescription = "Menu akun",
                        tint = WebHeaderText,
                        modifier = Modifier.size(24.dp)
                    )
                }

                DropdownMenu(
                    expanded = overflowMenuExpanded,
                    onDismissRequest = { overflowMenuExpanded = false },
                    containerColor = WebHeaderMenu,
                    modifier = Modifier.border(1.dp, p.edgeSoft, RoundedCornerShape(16.dp))
                ) {
                    // Menu ⋮ header WebView: fungsi quick-bar lama SAJA.
                    // Menu opsi (Edit, Hapus, Tambah) HANYA di long-press
                    // kartu Agen/Akun/Grup — bukan di sini (keputusan Bos).
                    DropdownMenuItem(
                        text = { Text("Sinkronkan kuota", color = WebHeaderText) },
                        leadingIcon = {
                            Icon(painterResource(R.drawable.ic_dz_gauge), contentDescription = null, tint = p.gold2)
                        },
                        onClick = {
                            overflowMenuExpanded = false
                            currentWebView?.let { latestOnSyncUsage(it) }
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Pindah akun cepat", color = WebHeaderText) },
                        leadingIcon = {
                            Icon(painterResource(R.drawable.ic_dz_arrows_left_right), contentDescription = null, tint = p.gold2)
                        },
                        onClick = {
                            overflowMenuExpanded = false
                            switcherMenuExpanded = true
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Buka di browser", color = WebHeaderText) },
                        leadingIcon = {
                            Icon(painterResource(R.drawable.ic_dz_arrow_up_right_from_square), contentDescription = null, tint = WebHeaderText)
                        },
                        onClick = {
                            overflowMenuExpanded = false
                            currentWebView?.url?.takeIf { it.isNotBlank() }?.let { url ->
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                    )
                                }
                            }
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Salin URL", color = WebHeaderText) },
                        leadingIcon = {
                            Icon(painterResource(R.drawable.ic_dz_clone), contentDescription = null, tint = WebHeaderText)
                        },
                        onClick = {
                            overflowMenuExpanded = false
                            currentWebView?.url?.takeIf { it.isNotBlank() }?.let { url ->
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("URL", url))
                            }
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Chats", color = WebHeaderText) },
                        leadingIcon = {
                            Icon(painterResource(R.drawable.ic_dz_message_circle), contentDescription = null, tint = WebHeaderText)
                        },
                        onClick = {
                            overflowMenuExpanded = false
                            latestOnWebAction("hatch-chat-switcher-trigger")
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Settings", color = WebHeaderText) },
                        leadingIcon = {
                            Icon(painterResource(R.drawable.ic_dz_dots_horizontal), contentDescription = null, tint = WebHeaderText)
                        },
                        onClick = {
                            overflowMenuExpanded = false
                            latestOnWebAction("hatch-dock-more")
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Kasih titel", color = WebHeaderText) },
                        leadingIcon = {
                            Icon(painterResource(R.drawable.ic_dz_dots_horizontal), contentDescription = null, tint = WebHeaderText)
                        },
                        onClick = {
                            overflowMenuExpanded = false
                            showTitleDialog = true
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Kembali ke daftar akun", color = WebHeaderText) },
                        leadingIcon = {
                            Icon(painterResource(R.drawable.ic_dz_arrow_left), contentDescription = null, tint = WebHeaderText)
                        },
                        onClick = {
                            overflowMenuExpanded = false
                            latestOnBackToAccounts()
                        }
                    )
                }
            }
        }

        // WebView muse.ai mengisi sisa layar (chat + composer dari web).
        // v1.9.203 pakai imePadding() — kolom naik tapi chat lompat.
        // v1.9.204 pakai padding dari IME stabil + animasi 220ms — MASIH
        // lompat (video Bos, akun NFD): animasi itu sendiri menghasilkan
        // banyak tinggi perantara = banyak resize. v1.9.205: Box ini
        // tingginya TETAP (weight 1f, tanpa padding bawah); yang bergerak
        // hanya translationY WebView-nya (lihat update AndroidView di
        // bawah). Header di atas tidak ikut terpengaruh; AndroidView di
        // dalam tidak dibuat ulang saat keyboard bergerak (key hanya
        // akun+epoch).
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            key(activeAccount.id, renderEpoch) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        webViewFactory(ctx, activeAccount) { newProgress ->
                            loadProgress = newProgress
                        }.apply {
                            if (url.isNullOrBlank() || url == "about:blank") {
                                loadUrl(activeAccount.targetUrl)
                            }
                            currentWebView = this
                        }
                    },
                    update = { webView ->
                        currentWebView = webView
                        // v1.9.205: geser visual saja, bukan resize. Nilai
                        // inset LANGSUNG (tanpa delay/animasi) — tiap frame
                        // animasi keyboard hanya mengubah translationY,
                        // ukuran layout + viewport halaman tidak tersentuh.
                        webView.translationY = -imeBottomPx.toFloat()
                        webView.resumeTimers()
                        webView.onResume()
                    },
                    onRelease = { webView ->
                        webView.onPause()
                        (webView.parent as? ViewGroup)?.removeView(webView)
                    }
                )
            }

            if (loadProgress in 1..99) {
                LinearProgressIndicator(
                    progress = { loadProgress / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .align(Alignment.TopCenter),
                    color = p.sage,
                    trackColor = p.bgEnd
                )
            }
        }
    }

    if (showTitleDialog) {
        AlertDialog(
            onDismissRequest = { showTitleDialog = false },
            containerColor = p.solidSurface,
            modifier = Modifier.border(1.dp, p.edgeSoft, RoundedCornerShape(16.dp)),
            title = { Text("Kasih titel") },
            text = {
                OutlinedTextField(
                    value = titleInput,
                    onValueChange = { if (it.length <= 32) titleInput = it },
                    singleLine = true,
                    label = { Text("Titel ${activeAccount.label}") },
                    placeholder = { Text("Kosongkan untuk menghapus") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onSetTitle(titleInput)
                    showTitleDialog = false
                }) { Text("Simpan") }
            },
            dismissButton = {
                TextButton(onClick = { showTitleDialog = false }) { Text("Batal") }
            }
        )
    }
}
