package com.elixir.ai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import android.app.Activity
import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.elixir.ai.R
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze
import dev.chrisbanes.haze.hazeChild
import kotlinx.coroutines.delay

private var lastBuzzAt = 0L
fun buzzLongPress(context: android.content.Context) {
    val now = android.os.SystemClock.uptimeMillis()
    if (now - lastBuzzAt < 350) return
    lastBuzzAt = now
    try {
        val v = if (android.os.Build.VERSION.SDK_INT >= 31) {
            (context.getSystemService(android.content.Context.VIBRATOR_MANAGER_SERVICE) as android.os.VibratorManager).defaultVibrator
        } else {
            @Suppress("DEPRECATION") context.getSystemService(android.content.Context.VIBRATOR_SERVICE) as android.os.Vibrator
        }
        v.vibrate(android.os.VibrationEffect.createOneShot(35, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
    } catch (_: Exception) {}
}


// ======================================================================
// TEMA — Kaca Elegan (file desain Baru 6).
// Satu tema aktif di v0.1.0 (tanpa pemilih tema). Struktur dibuat siap
// tambah tema: tema baru tinggal ditambah sebagai entri NfdTheme di
// NfdThemes.all — layar TIDAK boleh hard-code warna di luar palet ini.
// ======================================================================

/** Semua token warna satu varian tema. Nilai persis dari file Baru 6. */
data class NfdPalette(
    val ink: Color,
    val inkSoft: Color,
    val glass: Color,
    val glassStrong: Color,
    val glassSoft: Color,
    val edge: Color,
    val edgeSoft: Color,
    val shadow: Color,
    val gold: Color,
    val gold2: Color,
    val sage: Color,
    val rose: Color,
    val field: Color,
    val track: Color,
    val btn: Color,
    val btnInk: Color,
    val bubbleMe: Color,
    val bubbleThem: Color,
    val ok: Color,
    val warn: Color,
    val bad: Color,
    // Latar: gradasi linear + 4 cahaya radial (posisi = file desain).
    val bgStart: Color,
    val bgMid: Color,
    val bgEnd: Color,
    val glow1: Color,
    val glow2: Color,
    val glow3: Color,
    val glow4: Color,
)

/** Satu tema = varian terang + gelap (mengikuti sistem). */
data class NfdTheme(
    val id: String,
    val label: String,
    val light: NfdPalette,
    val dark: NfdPalette,
)

object NfdThemes {
    val kacaElegan = NfdTheme(
        id = "kaca-elegan",
        label = "Kaca Elegan",
        light = NfdPalette(
            // Elixir v0.2.0: tema putih spek simulasi — layar
            // #E9EFF2, teks #12242F, kaca putih .45, aksen #0D9488.
            ink = Color(0xFF12242F),
            inkSoft = Color(0xFF4A6272),
            glass = Color(0xFFFFFFFF).copy(alpha = 0.45f),
            glassStrong = Color(0xFFF6FAFB).copy(alpha = 0.92f),
            glassSoft = Color(0xFFFFFFFF).copy(alpha = 0.45f),
            edge = Color(0xFF12242F).copy(alpha = 0.12f),
            edgeSoft = Color(0xFF12242F).copy(alpha = 0.10f),
            shadow = Color(0xFF12242F).copy(alpha = 0.16f),
            gold = Color.White,
            gold2 = Color.White,
            sage = Color.White,
            rose = Color(0xFFE11D48),
            field = Color(0xFFFFFFFF).copy(alpha = 0.55f),
            track = Color(0xFF12242F).copy(alpha = 0.12f),
            btn = Color.White,
            btnInk = Color(0xFFFFFFFF),
            bubbleMe = Color.White.copy(alpha = 0.14f),
            bubbleThem = Color(0xFFFFFFFF).copy(alpha = 0.70f),
            ok = Color.White,
            warn = Color(0xFF92600F),
            bad = Color(0xFFE11D48),
            bgStart = Color(0xFFF2F6F8),
            bgMid = Color(0xFFE9EFF2),
            bgEnd = Color(0xFFDCE7EC),
            glow1 = Color(0xFFE8B26A).copy(alpha = 0f),
            glow2 = Color.White.copy(alpha = 0f),
            glow3 = Color(0xFF7FB3D5).copy(alpha = 0f),
            glow4 = Color.White.copy(alpha = 0f),
        ),
        dark = NfdPalette(
            // Elixir v0.2.0: palet persis spek simulasi drawer —
            // layar #0B1218, teal #2DD4BF, teal terang #5EEAD4,
            // aksen teks #A7F3E8, amber #E8B26A/#F3CF9A.
            ink = Color(0xFFEEF4F6),
            inkSoft = Color(0xFF9DB0BA),
            glass = Color(0xFFFFFFFF).copy(alpha = 0.13f),
            glassStrong = Color.White.copy(alpha = 0.14f),
            glassSoft = Color(0xFFFFFFFF).copy(alpha = 0.10f),
            edge = Color(0xFFFFFFFF).copy(alpha = 0.20f),
            edgeSoft = Color(0xFFFFFFFF).copy(alpha = 0.09f),
            shadow = Color(0xFF000000).copy(alpha = 0.60f),
            gold = Color.White,
            gold2 = Color.White,
            sage = Color.White,
            rose = Color(0xFFFDA4AF),
            field = Color(0xFFFFFFFF).copy(alpha = 0.14f),
            track = Color(0xFFFFFFFF).copy(alpha = 0.13f),
            btn = Color.White.copy(alpha = 0.14f),
            btnInk = Color(0xFF04241F),
            bubbleMe = Color.White.copy(alpha = 0.14f),
            bubbleThem = Color(0xFFFFFFFF).copy(alpha = 0.09f),
            ok = Color.White,
            warn = Color(0xFFF3CF9A),
            bad = Color(0xFFFDA4AF),
            bgStart = Color(0xFF111111),
            bgMid = Color(0xFF0A0A0A),
            bgEnd = Color(0xFF050505),
            glow1 = Color(0xFFE8B26A).copy(alpha = 0f),
            glow2 = Color.White.copy(alpha = 0f),
            glow3 = Color(0xFF386EA0).copy(alpha = 0f),
            glow4 = Color.White.copy(alpha = 0f),
        ),
    )

    /** Daftar semua tema. Tema baru ditambah di sini saja. */
    val all: List<NfdTheme> = listOf(kacaElegan)

    /** Tema aktif v0.1.0: hanya Kaca Elegan. */
    val current: NfdTheme get() = kacaElegan
}

val LocalNfdPalette = compositionLocalOf<NfdPalette> { NfdThemes.kacaElegan.light }
val LocalHazeState = compositionLocalOf<HazeState?> { null }
val LocalDrawerShiftDp = compositionLocalOf { 0f }

/** Lab Kaca (seperti Velix): pengaturan efek kaca + background. */
data class GlassLab(
    val blurDp: Float = 30f, // 0..40 — besar blur kaca (Haze kartu/top bar; dock pakai bottomBlurDp)
    val glassAlpha: Float = 0.55f, // 0.30..0.90 — opasitas permukaan kaca
    // v0.1.7: lapis cahaya latar DIHAPUS (perintah Bos), tapi field
    // ini dipakai ulang: "Blur latar" kini mengatur blur wallpaper
    // di belakang jendela (blurBehindRadius 0..300 px, lihat
    // NfdTheme) — digeser langsung kelihatan di seluruh app.
    val glowAlpha: Float = 0.75f, // 0..1 (0..100%) — blur latar/wallpaper
    val scrimAlpha: Float = 0.28f, // 0..1 — ketebalan scrim gelap
    // v0.1.6: rentang diperlebar 0..1 (dulu 0.30..0.85 — 100% tidak
    // pernah tercapai) + default dinaikkan 0.42 -> 0.60 supaya
    // background lebih gelap dan teks lebih terbaca di semua halaman.
    /** v0.1.6: "Blur latar bawah". v0.1.7: dipakai ulang — mengatur
     *  blur latar di BELAKANG DOCK (hazeChild bar dock, lihat Dock
     *  di NfdScreens). Digeser langsung kelihatan: isi di balik
     *  dock makin buram/tajam. 0..40 dp. */
    val bottomBlurDp: Float = 16f,
    /** Tema Warna Dinamis ala Salt: aksen ngikut warna sistem
     *  (Material You, Android 12+). Default menyala di 12+, mati
     *  di bawahnya. */
    val dynamicTheme: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
    /** Elixir v0.2.0 (spek drawer): saklar Hitam/Putih — menyala
     *  = hitam (gelap), mati = putih (terang). Awal menyala. */
    val darkMode: Boolean = true,
    /** Saklar Sistem — menyala mengikuti tema HP dan mengunci
     *  saklar Hitam/Putih. Awal mati. */
    val followSystem: Boolean = false,
    /** Material ala Salt (referensi Bos): 0 Warna Solid,
     *  1 Pemburaman, 2 Kaca Standar (awal), 3 Kaca Transparan. */
    val materialMode: Int = 2,
    /** Jenis latar bilah judul ala Salt: 0 Tidak ada (awal),
     *  1 Mask, 2 Progresif. */
    val titleBarBg: Int = 0,
    val yellowAlpha: Float = 0f,
) {
    companion object { val Default = GlassLab() }

    /** v0.1.9: LANTAI blur kaca — jangan pernah 0. Bukti video Bos:
     *  slider "Besar blur" digeser ke 0 → blurRadius Haze 0 → tidak
     *  ada blur sama sekali dan kaca hilang total (panel jadi lembar
     *  datar, isi di belakang tampil tajam). Lantai 4 dp menjaga kaca
     *  tetap kaca di nilai slider berapa pun. Berlaku juga untuk blur
     *  latar di belakang dock. */
    // Elixir v0.2.0 (peringatan Bos: kaca jangan modar): lantai
    // 4dp DITAMBAHKAN, bukan max() — max() menelan perubahan
    // slider di rentang 0..4 (digeser tidak berubah apa-apa,
    // persis keluhan saga blur). Kini tiap geseran slider selalu
    // mengubah radius blur nyata: 0->4dp, 25->29dp, 40->44dp.
    val blurDpEfektif: Float get() = blurDp + 4f
    val bottomBlurDpEfektif: Float get() = bottomBlurDp + 4f

    /** Material Salt: radius blur permukaan kaca. Null = Warna
     *  Solid (opak, tanpa blur). Pemburaman = blur kuat supaya
     *  langsung kelihatan; Transparan = blur lebih ringan. */
    fun materialBlur(base: Float = blurDpEfektif): Float? = when (materialMode) {
        0 -> null
        1 -> maxOf(base * 1.8f, 40f)
        3 -> base * 0.7f
        4 -> maxOf(base * 1.25f, 34f)
        5 -> base * 0.85f
        else -> base
    }

    /** Faktor opasitas tint per Material. */
    val materialTintFactor: Float
        get() = when (materialMode) {
            1 -> 1.6f
            3 -> 0.35f
            4 -> 0.85f
            5 -> 0.45f
            else -> 1f
        }
}

private const val GLASS_LAB_PREFS = "nfd_prefs"
private const val GLASS_LAB_KEY = "glass_lab_v2"

object GlassLabStore {
    fun load(context: android.content.Context): GlassLab {
        val raw = context.applicationContext
            .getSharedPreferences(GLASS_LAB_PREFS, android.content.Context.MODE_PRIVATE)
            .getString(GLASS_LAB_KEY, null) ?: return GlassLab.Default
        val parts = raw.split(",").mapNotNull { it.toFloatOrNull() }
        if (parts.size < 4) return GlassLab.Default
        return GlassLab(
            blurDp = parts[0].coerceIn(0f, 40f),
            glassAlpha = parts[1].coerceIn(0.30f, 0.90f),
            glowAlpha = parts[2].coerceIn(0f, 1f),
            scrimAlpha = parts[3].coerceIn(0f, 1f),
            // Simpanan lama (4 nilai) = default ikut perangkat.
            dynamicTheme = if (parts.size >= 5) parts[4] > 0.5f
            else Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
            // Simpanan lama (<=5 nilai) = default blur bawah 16 dp.
            bottomBlurDp = if (parts.size >= 6) parts[5].coerceIn(0f, 40f)
            else GlassLab.Default.bottomBlurDp,
            darkMode = if (parts.size >= 7) parts[6] > 0.5f else true,
            followSystem = if (parts.size >= 8) parts[7] > 0.5f else false,
            materialMode = if (parts.size >= 9) parts[8].toInt().coerceIn(0, 5).let { if (it == 0) 2 else it } else 2,
            titleBarBg = if (parts.size >= 10) parts[9].toInt().coerceIn(0, 2) else 0,
            yellowAlpha = 0f,
        )
    }

    fun save(context: android.content.Context, lab: GlassLab) {
        context.applicationContext
            .getSharedPreferences(GLASS_LAB_PREFS, android.content.Context.MODE_PRIVATE)
            .edit()
            .putString(GLASS_LAB_KEY, "${lab.blurDp},${lab.glassAlpha},${lab.glowAlpha},${lab.scrimAlpha},${if (lab.dynamicTheme) 1f else 0f},${lab.bottomBlurDp},${if (lab.darkMode) 1f else 0f},${if (lab.followSystem) 1f else 0f},${lab.materialMode},${lab.titleBarBg},${lab.yellowAlpha}")
            .apply()
    }
}

/** State Lab Kaca yang hidup selama app jalan (dialog mengubahnya). */
object GlassLabState {
    var current by mutableStateOf(GlassLab.Default)
        private set

    fun load(context: android.content.Context) {
        current = GlassLabStore.load(context)
    }

    fun update(context: android.content.Context, next: GlassLab) {
        current = next
        GlassLabStore.save(context, next)
    }
}

val LocalGlassLab = compositionLocalOf<GlassLab> { GlassLab.Default }

/** Palet aktif di titik ini. */
val NfdColors: NfdPalette
    @Composable get() = LocalNfdPalette.current

// ---- Tipografi: SEMUA Neue Einstellung SemiBold (font Bos) ----
// v0.1.5 (perintah final Bos): SEMUA teks di app pakai SemiBold,
// tanpa kecuali — termasuk kata judul. Caranya: FontFamily hanya
// berisi file SemiBold, jadi weight apa pun yang diminta dirender
// sebagai SemiBold. Playfair Display, Jost, dan DM Mono dari
// desain Baru 6 sudah diganti semua — tidak ada sisa.
// v0.1.9 (koreksi Bos): SATU pengecualian — tulisan "NFD" di top
// bar pakai BOLD. Karena itu file Bold didaftarkan di sini dengan
// FontWeight.Bold; semua teks lain tetap SemiBold eksplisit.
val NeueEinstellung = FontFamily(
    Font(R.font.neue_einstellung_semibold),
    Font(R.font.neue_einstellung_bold, FontWeight.Bold),
)

/** Pembungkus tema aplikasi: palet (terang/gelap ikut sistem) + Haze + Lab Kaca. */
@Composable
fun NfdTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { GlassLabState.load(context) }
    val systemDark = isSystemInDarkTheme()
    val labState = GlassLabState.current
    // Elixir v0.2.0: Sistem menyala = ikut HP; mati = saklar
    // Hitam/Putih yang menentukan.
    val dark = if (labState.followSystem) systemDark else labState.darkMode
    val basePalette = if (dark) NfdThemes.current.dark else NfdThemes.current.light
    // Tema Warna Dinamis ala Salt: bila saklar menyala (default di
    // Android 12+), aksen emas diganti warna dinamis sistem
    // (Material You); mati = emas Kaca Elegan. Di bawah S, saklar
    // nonaktif dan aksen selalu emas.
    val lab = GlassLabState.current
    // v0.1.7: "Blur latar" (glowAlpha) NYATA — ngikut blur wallpaper
    // di belakang jendela (blurBehindRadius, API 31+). Dulu slider
    // ini mengatur intensitas lapis cahaya Salt; sejak cahaya
    // dihapus slidernya tidak mengubah apa pun (bukti video Bos:
    // semua slider maksimal tapi blur tidak kelihatan berubah).
    // Kini 0% = wallpaper tajam, 100% = wallpaper blur maksimal —
    // langsung kelihatan saat slider digeser, di seluruh app.
    // (Nilai awal 80 tetap dipasang di MainActivity.configureSystemBars
    // sebelum komposisi pertama; efek ini yang mengambil alih.)
    val activity = context as? Activity
    LaunchedEffect(lab.glowAlpha) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // v0.2.1: FLAG_BLUR_BEHIND wajib — tanpa flag ini
            // blurBehindRadius diabaikan sistem dan slider "Blur
            // latar" tidak mengubah apa pun (verdict Bos).
            activity?.window?.addFlags(
                android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND,
            )
            activity?.window?.attributes = activity.window.attributes.apply {
                blurBehindRadius = (lab.glowAlpha * 600).toInt() // v0.3.12: 2x lipat, slider tetap 100%
            }
        }
    }
    val palette = if (lab.dynamicTheme && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val dyn = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        // v0.1.4: aksen/pil/tombol/lingkaran tab aktif KEMBALI ke
        // v0.1.2 (commit 4a38f75) — dyn.primary/dyn.onPrimary dari
        // skema dinamis sistem, persis warna yang Bos bilang benar.
        // Perubahan v0.1.3 (primary skema terang tone 40) dibatalkan:
        // itu yang bikin aksen jadi lavender. Pink-guard v0.1.3
        // TETAP, tapi fallback-nya BUKAN emas/kuning lagi (itu yang
        // bikin v0.1.3 malah kuning): bila aksen dinamis jatuh ke
        // pink, fallback ke UNGU DINAMIS v0.1.2 (purpleFallback) —
        // tidak ada kuning/emas di mana pun.
        val accent = if (isPinkish(dyn.primary)) purpleFallback(dyn.primary) else dyn.primary
        val accentInk = dyn.onPrimary
        // Bos: Dynamic berlaku di SEMUA permukaan aksen + teks
        // kecil — pil/tombol/ikon/badge/bar kuota/bubble sendiri
        // (btn/gold/gold2/sage/ok/bubbleMe), teks utama &
        // sekunder (ink/inkSoft dari onSurface/onSurfaceVariant
        // Material You), garis (edge), dan glow latar. Tidak ada
        // teal tetap tertinggal saat Dynamic menyala; warn/bad
        // tetap semantik (peringatan/bahaya).
        basePalette.copy(
            ink = dyn.onSurface,
            inkSoft = dyn.onSurfaceVariant,
            edge = dyn.outlineVariant.copy(alpha = 0.35f),
            edgeSoft = dyn.outlineVariant.copy(alpha = 0.22f),
            btn = Color.White,
            btnInk = accentInk,
            gold = Color.White,
            gold2 = Color.White,
            sage = Color.White,
            ok = accent,
            bubbleMe = Color.White.copy(alpha = 0.14f),
            glow1 = accent.copy(alpha = 0f),
            glow2 = accent.copy(alpha = 0f),
            glow3 = dyn.secondary.copy(alpha = 0f),
            glow4 = accent.copy(alpha = 0f),
        )
    } else basePalette
    val paletteNoYellow = palette.copy(
        glow1 = palette.glow1.copy(alpha = palette.glow1.alpha * lab.yellowAlpha / 0.8f),
        warn = if (lab.yellowAlpha <= 0.01f) palette.btn else palette.warn,
    )
    val hazeState = remember { HazeState() }
    val scheme = if (dark) {
        darkColorScheme(
            primary = paletteNoYellow.gold2, onPrimary = paletteNoYellow.btnInk,
            background = paletteNoYellow.bgEnd, surface = paletteNoYellow.glassStrong,
            onBackground = paletteNoYellow.ink, onSurface = paletteNoYellow.ink,
        )
    } else {
        lightColorScheme(
            primary = palette.gold, onPrimary = paletteNoYellow.btnInk,
            background = paletteNoYellow.bgEnd, surface = paletteNoYellow.glassStrong,
            onBackground = paletteNoYellow.ink, onSurface = paletteNoYellow.ink,
        )
    }
    CompositionLocalProvider(
        LocalNfdPalette provides paletteNoYellow,
        LocalHazeState provides hazeState,
        LocalGlassLab provides GlassLabState.current,
    ) {
        // v0.1.5: semua teks SemiBold — tipografi default pun pakai
        // NeueEinstellung (yang kini hanya berisi file SemiBold),
        // jadi teks WebView/header/dialog tanpa fontFamily eksplisit
        // ikut SemiBold. (Typography di versi Compose ini tidak punya
        // parameter defaultFontFamily, jadi tiap style di-copy dengan
        // fontFamily NeueEinstellung — ukuran default tiap style tetap.)
        val baseTypography = Typography()
        val nfdTypography = Typography(
            displayLarge = baseTypography.displayLarge.copy(fontFamily = NeueEinstellung),
            displayMedium = baseTypography.displayMedium.copy(fontFamily = NeueEinstellung),
            displaySmall = baseTypography.displaySmall.copy(fontFamily = NeueEinstellung),
            headlineLarge = baseTypography.headlineLarge.copy(fontFamily = NeueEinstellung),
            headlineMedium = baseTypography.headlineMedium.copy(fontFamily = NeueEinstellung),
            headlineSmall = baseTypography.headlineSmall.copy(fontFamily = NeueEinstellung),
            titleLarge = baseTypography.titleLarge.copy(fontFamily = NeueEinstellung),
            titleMedium = baseTypography.titleMedium.copy(fontFamily = NeueEinstellung),
            titleSmall = baseTypography.titleSmall.copy(fontFamily = NeueEinstellung),
            bodyLarge = baseTypography.bodyLarge.copy(fontFamily = NeueEinstellung),
            bodyMedium = baseTypography.bodyMedium.copy(fontFamily = NeueEinstellung),
            bodySmall = baseTypography.bodySmall.copy(fontFamily = NeueEinstellung),
            labelLarge = baseTypography.labelLarge.copy(fontFamily = NeueEinstellung),
            labelMedium = baseTypography.labelMedium.copy(fontFamily = NeueEinstellung),
            labelSmall = baseTypography.labelSmall.copy(fontFamily = NeueEinstellung),
        )
        MaterialTheme(
            colorScheme = scheme,
            typography = nfdTypography,
        ) { content() }
    }
}

/**
 * v0.1.8 — AKAR MASALAH BLUR (temuan audit kode, bukan klaim):
 * Haze hanya bisa blur konten DI DALAM hierarki Compose. Wallpaper
 * HP ada DI BELAKANG jendela (bukan di hierarki), dan NfdBackground
 * lama cuma scrim datar + gradien putih datar — blur warna datar =
 * tidak kelihatan sama sekali. Itu sebabnya semua slider maksimal
 * pun tidak ada yang berubah (bukti video Bos), kecuali panel Lab
 * Kaca yang kebetulan menimpa daftar bertekstur. Perbaikan: wallpaper
 * HP digambar DI DALAM hierarki sebagai lapis dasar NfdBackground
 * (WallpaperManager.getDrawable, tanpa izin khusus), jadi Haze punya
 * tekstur nyata untuk di-blur di semua kartu/pil/panel/dock.
 */
object WallpaperBitmap {
    var bitmap by mutableStateOf<Bitmap?>(null)
        private set
    private var loaded = false

    suspend fun load(context: Context) {
        if (loaded) return
        loaded = true
        bitmap = withContext(Dispatchers.IO) {
            runCatching {
                val wm = WallpaperManager.getInstance(context)
                // v0.2.1: getDrawable() tanpa izin wallpaper
                // mengembalikan wallpaper bawaan/null di banyak HP
                // (pola wallpaper Bos tidak pernah masuk hierarki;
                // yang kelihatan di drawer itu wallpaper jendela).
                // Coba file wallpaper sistem dulu, lalu peekDrawable,
                // terakhir getDrawable.
                val fromFile = runCatching {
                    wm.getWallpaperFile(WallpaperManager.FLAG_SYSTEM)?.use { pfd ->
                        android.graphics.BitmapFactory.decodeFileDescriptor(pfd.fileDescriptor)
                    }
                }.getOrNull()
                if (fromFile != null) {
                    val scale = 1080f / fromFile.width.coerceAtLeast(1)
                    return@runCatching if (scale < 1f) Bitmap.createScaledBitmap(
                        fromFile,
                        (fromFile.width * scale).toInt(),
                        (fromFile.height * scale).toInt(),
                        true,
                    ) else fromFile
                }
                val drawable = wm.peekDrawable() ?: wm.getDrawable()
                    ?: return@runCatching null
                val src: Bitmap? = if (drawable is BitmapDrawable) {
                    drawable.bitmap
                } else {
                    val w = drawable.intrinsicWidth.coerceAtLeast(1)
                    val h = drawable.intrinsicHeight.coerceAtLeast(1)
                    Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp ->
                        drawable.setBounds(0, 0, w, h)
                        drawable.draw(Canvas(bmp))
                    }
                }
                val srcBitmap = src ?: return@runCatching null
                // Turunkan ke maks 1080 px lebar — cukup untuk latar.
                val scale = 1080f / srcBitmap.width.coerceAtLeast(1)
                if (scale < 1f) Bitmap.createScaledBitmap(
                    srcBitmap,
                    (srcBitmap.width * scale).toInt(),
                    (srcBitmap.height * scale).toInt(),
                    true,
                ) else srcBitmap
            }.getOrNull()
        }
    }
}

/**
 * Background kaca + blur di balik kartu kaca (v0.1.7: CAHAYA
 * DIHAPUS TOTAL, perintah Bos). Dulu ada 3 lapis cahaya radial
 * Salt yang berputar + pita cahaya di bawah (blur netral putih/
 * abu-abu) — semuanya dibuang, tidak ada lagi titik cahaya/glow
 * di background. Yang tersisa: wallpaper HP yang tembus SAMAR
 * (window translusen + blurBehindRadius 120 di MainActivity) +
 * scrim gelap + selubung kaca milky translusen yang DIPERKUAT
 * (v0.1.7) supaya kesan kaca buram merata di seluruh layar —
 * bukan gelap polos. Kaca + blur saja, tanpa cahaya apa pun;
 * teks tetap terbaca karena scrim gelap.
 */
/**
 * Wallpaper antarmuka pilihan Bos sendiri (cara Salt, referensi
 * Bos): gambar dipilih di Pengaturan, disimpan persisten di
 * filesDir, jadi background utama ter-blur slider "Blur latar"
 * dan sumber tekstur blur kaca semua tab. Tanpa gambar: latar
 * gelap rapi + wallpaper sistem tembus.
 */
object CustomWallpaper {
    var bitmap by mutableStateOf<Bitmap?>(null)
        private set
    private var loaded = false

    private fun file(context: Context) =
        java.io.File(context.applicationContext.filesDir, "elixir_wallpaper.jpg")

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        bitmap = runCatching {
            val f = file(context)
            if (f.exists()) android.graphics.BitmapFactory.decodeFile(f.absolutePath)
            else null
        }.getOrNull()
    }

    suspend fun set(context: Context, uri: android.net.Uri): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val src = context.contentResolver.openInputStream(uri)?.use {
                    android.graphics.BitmapFactory.decodeStream(it)
                } ?: return@runCatching false
                val scale = 1440f / src.width.coerceAtLeast(1)
                val scaled = if (scale < 1f) Bitmap.createScaledBitmap(
                    src, (src.width * scale).toInt(),
                    (src.height * scale).toInt(), true,
                ) else src
                file(context).outputStream().use {
                    scaled.compress(Bitmap.CompressFormat.JPEG, 90, it)
                }
                bitmap = scaled
                true
            }.getOrDefault(false)
        }

    /** v0.3.6: muat ulang sesudah restore backup. */
    fun reload(context: Context) {
        loaded = false
        load(context)
    }

    fun clear(context: Context) {
        runCatching { file(context).delete() }
        bitmap = null
    }
}

/**
 * v0.4.15 (Bos: "Bg blur sih suka ngilang" + log LogFox): latar
 * dulu dua lapis full-screen Modifier.blur live (maks 44dp),
 * satu lapis gema alpha 0 yang tidak terlihat sama sekali.
 * Blur live sebesar itu digambar ulang/dibuang saat scroll+GC
 * (log: GC besar, tanpa error blur) sehingga latar suka hilang.
 * Sekarang blur latar = bitmap kecil ter-cache: resolusi
 * diturunkan sebanding slider "Blur latar" (0% = bitmap asli
 * tajam), lalu di-Crop full-screen (upscale bilinear = blur).
 * Langkah slider dikuantisasi 5% supaya geser slider tidak
 * regenerasi tiap pixel; generasi di IO, bitmap lama tetap
 * tampil sampai yang baru siap (tidak kedip/hilang).
 */
/**
 * v0.4.16 (Bos: "Ada navy / Tipis"): garis pola navy/biru dari
 * gambar latar masih tembus tipis. Bitmap latar dinetralkan
 * grayscale saat dibuat — pola + kecerahan/kontras tetap,
 * hue-nya hilang. Hanya bitmap latar; aksen Dynamic elemen
 * UI lain tidak disentuh.
 */
private fun neutralBitmap(src: Bitmap): Bitmap {
    val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
    val paint = Paint().apply {
        colorFilter = ColorMatrixColorFilter(
            ColorMatrix().apply { setSaturation(0f) },
        )
    }
    Canvas(out).drawBitmap(src, 0f, 0f, paint)
    return out
}

private fun downscaledBlurBitmap(src: Bitmap, glowStep: Float): Bitmap {
    if (glowStep <= 0f) return neutralBitmap(src)
    // Radius lama = glow * 44dp. Pembagi sebanding radius:
    // 100% -> /16,4 (sangat blur), 50% -> /8,7, 25% -> /4,9.
    val divisor = 1f + glowStep * 44f * 0.35f
    val targetW = (src.width / divisor).toInt().coerceAtLeast(24)
    if (targetW >= src.width) return neutralBitmap(src)
    val targetH = (src.height.toFloat() * targetW / src.width)
        .toInt().coerceAtLeast(24)
    // Turun bertahap separuh-separuh (rata-rata area, tidak
    // aliasing seperti sekali lompat jauh), terakhir ke target.
    var current = src
    while (current.width > targetW * 2) {
        current = Bitmap.createScaledBitmap(
            current,
            (current.width / 2).coerceAtLeast(targetW),
            (current.height / 2).coerceAtLeast(targetH),
            true,
        )
    }
    val scaled = if (current.width == targetW && current.height == targetH) current
    else Bitmap.createScaledBitmap(current, targetW, targetH, true)
    // v0.4.18 (Bos: "Blurnya bisa di lembutin?" — setelan Lab Kaca
    // Besar blur 21dp/Blur latar 37%): bitmap kecil yang langsung
    // di-upscale full-screen hasilnya berpola kotak/pixel, tepi pola
    // wallpaper kasar. Lembutkan kualitasnya TANPA mengubah nilai
    // slider/kekuatan/kepekatan: box-blur 3 pass (mendekati Gaussian)
    // di bitmap kecil supaya tepi pola melebur, lalu upscale
    // bertahap 2x bilinear sampai ~4x target — interpolasi akhir di
    // layar jadi gradasi halus, bukan blok pixel.
    val softened = boxBlurBitmap(
        scaled,
        radius = (targetW / 16).coerceIn(3, 10),
        passes = 3,
    )
    var up = softened
    val upTargetW = minOf(src.width, targetW * 4)
    while (up.width < upTargetW) {
        val nextW = minOf(upTargetW, up.width * 2)
        val nextH = (up.height.toFloat() * nextW / up.width).toInt().coerceAtLeast(1)
        up = Bitmap.createScaledBitmap(up, nextW, nextH, true)
    }
    return neutralBitmap(up)
}

/** Box blur separable multi-pass di bitmap kecil (cache latar).
 *  3 pass box ≈ Gaussian: tepi pola melebur halus tanpa pola kotak. */
private fun boxBlurBitmap(src: Bitmap, radius: Int, passes: Int): Bitmap {
    if (radius <= 0) return src
    val w = src.width
    val h = src.height
    var pixels = IntArray(w * h)
    src.getPixels(pixels, 0, w, 0, 0, w, h)
    val tmp = IntArray(w * h)
    repeat(passes) {
        // Horizontal
        for (y in 0 until h) {
            val row = y * w
            var a = 0; var r = 0; var g = 0; var b = 0
            for (x in -radius..radius) {
                val px = pixels[row + x.coerceIn(0, w - 1)]
                a += px ushr 24; r += (px shr 16) and 0xFF
                g += (px shr 8) and 0xFF; b += px and 0xFF
            }
            val count = radius * 2 + 1
            for (x in 0 until w) {
                tmp[row + x] = ((a / count) shl 24) or ((r / count) shl 16) or
                    ((g / count) shl 8) or (b / count)
                val outPx = pixels[row + (x - radius).coerceIn(0, w - 1)]
                val inPx = pixels[row + (x + radius + 1).coerceIn(0, w - 1)]
                a += (inPx ushr 24) - (outPx ushr 24)
                r += ((inPx shr 16) and 0xFF) - ((outPx shr 16) and 0xFF)
                g += ((inPx shr 8) and 0xFF) - ((outPx shr 8) and 0xFF)
                b += (inPx and 0xFF) - (outPx and 0xFF)
            }
        }
        // Vertikal
        for (x in 0 until w) {
            var a = 0; var r = 0; var g = 0; var b = 0
            for (y in -radius..radius) {
                val px = tmp[y.coerceIn(0, h - 1) * w + x]
                a += px ushr 24; r += (px shr 16) and 0xFF
                g += (px shr 8) and 0xFF; b += px and 0xFF
            }
            val count = radius * 2 + 1
            for (y in 0 until h) {
                pixels[y * w + x] = ((a / count) shl 24) or ((r / count) shl 16) or
                    ((g / count) shl 8) or (b / count)
                val outPx = tmp[(y - radius).coerceIn(0, h - 1) * w + x]
                val inPx = tmp[(y + radius + 1).coerceIn(0, h - 1) * w + x]
                a += (inPx ushr 24) - (outPx ushr 24)
                r += ((inPx shr 16) and 0xFF) - ((outPx shr 16) and 0xFF)
                g += ((inPx shr 8) and 0xFF) - ((outPx shr 8) and 0xFF)
                b += (inPx and 0xFF) - (outPx and 0xFF)
            }
        }
    }
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    out.setPixels(pixels, 0, w, 0, 0, w, h)
    return out
}

@Composable
private fun rememberBlurredBackground(src: Bitmap?, glowAlpha: Float): Bitmap? {
    // Kuantisasi 2,5% (v0.4.18: transisi geser slider lebih halus,
    // dulu 5% terasa patah): maks 41 tingkat, cache per bitmap+langkah.
    val step = (glowAlpha.coerceIn(0f, 1f) * 40f).let {
        kotlin.math.round(it) / 40f
    }
    // Awal kosong, bukan bitmap sumber berwarna — tint navy
    // jangan muncul sesaat sebelum bitmap netral siap.
    var displayed by remember(src) { mutableStateOf<Bitmap?>(null) }
    // Cache per identitas bitmap sumber + langkah radius.
    val cache = remember(src) { mutableMapOf<Float, Bitmap>() }
    LaunchedEffect(src, step) {
        displayed = when {
            src == null -> null
            cache.containsKey(step) -> cache[step]
            else -> withContext(Dispatchers.IO) {
                downscaledBlurBitmap(src, step)
            }.also {
                // Bitmap hasil upscale bertahap lebih besar — cache
                // dibatasi 3 langkah terakhir saja.
                while (cache.size >= 3) cache.remove(cache.keys.first())
                cache[step] = it
            }
        }
    }
    return displayed
}

@Composable
fun NfdBackground(modifier: Modifier = Modifier) {
    val p = NfdColors
    val lab = LocalGlassLab.current
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        WallpaperBitmap.load(context)
        CustomWallpaper.load(context)
    }
    // v0.1.8: "Blur latar" (glowAlpha) blur wallpaper DI DALAM
    // hierarki — langsung kelihatan saat slider digeser, di semua
    // halaman, tidak tergantung blurBehindRadius OEM. 0% = tajam,
    // 100% = 37.5 dp. (blurBehindRadius di NfdTheme tetap dipasang
    // sebagai pelengkap untuk wallpaper di belakang jendela.)
    // v0.1.12 (koreksi Bos: "background utama +50%" maksudnya
    // BLUR, bukan kontras/visibilitas): blur maksimal naik 50%,
    // 25 dp -> 37.5 dp — di nilai slider yang sama, background
    // utama 50% lebih blur. Gema wallpaper tetap 0.20.
    // v0.2.2: blur latar maks 22dp (dulu 37.5) — gambar pilihan
    // Bos dulu tenggelam jadi nyaris hitam, pola mati; latar
    // lebih tajam dari blur kaca kartu (29dp) supaya beda blur
    // kartu vs sekitarnya KELIHATAN mata, seperti Salt.
    // v0.4.15: bukan Modifier.blur live lagi — bitmap ter-blur
    // ter-cache (lihat rememberBlurredBackground). Slider yang
    // sama mengatur kekuatan blur yang sama.
    val custom = CustomWallpaper.bitmap
    val wallpaper = if (custom != null) null else WallpaperBitmap.bitmap
    val backgroundBitmap = rememberBlurredBackground(
        custom ?: wallpaper, lab.glowAlpha,
    )
    // v0.4.29 (Bos: "sekalian blur bg utama biar ngga kerja
    // 2kali", simulasi-blur mode Rata): BG utama satu lapis
    // penuh merata — dasar warna rata, bitmap wallpaper
    // ter-blur slider "Blur latar" satu lapis, scrim rata.
    // 3 cahaya radial + gradasi tepi kiri DIHAPUS (itu bercak
    // terang tidak rata walau slider blur 0). Warna Dynamic
    // hanya teks/ikon/dll, BG tidak ikut Dynamic.
    Box(modifier = modifier.fillMaxSize().background(p.bgMid)) {
        // Elixir v0.2.1 (verdict Bos: blur tidak berfungsi di semua
        // tab kecuali panel Lab Kaca): latar lama nyaris rata gelap
        // — wallpaper ter-pre-blur 28dp + scrim menelan pola, cahaya
        // radial spek simulasi tidak dipasang — jadi blur Haze di
        // kartu tidak punya tekstur/kontras untuk kelihatan. Kini
        // latar persis spek simulasi: linear #16222C->#0A1117,
        // wallpaper HP, radial amber 78%/8%, teal 8%/30%, biru
        // 88%/88%, scrim, gema wallpaper lebih kuat. Tekstur ini
        // yang di-blur kaca di semua tab.
        // v0.2.1 (verdict Bos: "Bukanya blur malah abu-abu
        // keputihan"): lapisan dasar TIDAK opak lagi — gradasi
        // tembus 45% supaya wallpaper HP asli (di-blur sistem via
        // FLAG_BLUR_BEHIND + slider Blur latar) hidup di belakang
        // semua halaman dengan warna aslinya, bukan dicuci putih.
        // Gambar wallpaper pilihan Bos (cara Salt): latar utama
        // penuh, ter-blur slider "Blur latar" — tekstur nyata di
        // belakang kaca semua tab. Tanpa gambar: wallpaper sistem.
        if (backgroundBitmap != null) {
            Image(
                bitmap = backgroundBitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                // v0.4.18: interpolasi kualitas tinggi — upscale latar
                // ter-blur halus, tidak berpola kotak.
                filterQuality = FilterQuality.High,
                modifier = Modifier
                    .fillMaxSize()
                    // v0.2.3: skala 1,12 — tepi gambar tidak
                    // memudar ke hitam di tepi layar (strip atas).
                    .graphicsLayer { scaleX = 1.12f; scaleY = 1.12f },
            )
        }
        // v0.4.30 (Bos: "Di Salt banyak titik pantes rapih" +
        // "Knapa lu ngga bikin kegitu titik blur rapih" + "Itu
        // kan ngasal"): pola titik TERATUR ala Salt — jarak sama,
        // ukuran sama, merata seluruh BG, bukan titik acak.
        // Titik lembut (inti + halo samar) di atas bitmap
        // ter-blur rata, di bawah scrim rata. Tanpa glow/cahaya.
        androidx.compose.foundation.Canvas(
            modifier = Modifier.fillMaxSize(),
        ) {
            val step = 28.dp.toPx()
            val coreR = 1.6.dp.toPx()
            val haloR = 4.dp.toPx()
            var y = step / 2f
            while (y < size.height) {
                var x = step / 2f
                while (x < size.width) {
                    val c = androidx.compose.ui.geometry.Offset(x, y)
                    drawCircle(
                        color = Color.White.copy(alpha = 0.04f),
                        radius = haloR, center = c,
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.10f),
                        radius = coreR, center = c,
                    )
                    x += step
                }
                y += step
            }
        }
        // Scrim gelap — keterbacaan. Gambar pilihan Bos digelapkan
        // lebih dalam (hasil Salt: gambar ter-blur sangat gelap,
        // samar warna aslinya); slider Scrim tetap mengatur.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    p.bgEnd.copy(
                        // v0.3.5 (Bos: slider mentok background
                        // masih kurang gelap): rentang scrim
                        // diperlebar — kurva kubik, default tetap
                        // mirip lama tapi mentok 100% = 95% hitam,
                        // jauh lebih gelap dari maks lama 38-45%.
                        alpha = if (custom != null)
                            lab.scrimAlpha * 0.38f +
                                0.57f * lab.scrimAlpha * lab.scrimAlpha * lab.scrimAlpha
                        else
                            lab.scrimAlpha * 0.45f +
                                0.50f * lab.scrimAlpha * lab.scrimAlpha * lab.scrimAlpha,
                    ),
                ),
        )
        // v0.4.15: lapis gema wallpaper di atas scrim DIHAPUS —
        // alpha-nya 0f (tidak terlihat sama sekali) tapi tetap
        // membayar blur live full-screen tiap frame.
        // v0.3.5: Material Warna Solid — latar solid Salt
        // #15121B menutup wallpaper/glow sepenuhnya.
        if (lab.materialMode == 0) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(p.solidBackground),
            )
        }
        // v0.2.1: selubung milky keputihan DIBUANG TOTAL — itu
        // yang bikin background abu-abu keputihan, bukan blur
        // (verdict Bos). Tidak ada lapisan putih di latar lagi.
    }
}

/**
 * JANGAN PINK (aturan keras Bos v0.1.3): warna masuk keluarga
 * merah/merah muda bila hue di 330-360/0-15 dengan saturasi cukup
 * (pink, merah muda, magenta kemerahan) — bukan ungu (hue ~270)
 * dan bukan oranye/terakota (hue 15-30).
 */
private fun isPinkish(color: Color): Boolean {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(color.toArgb(), hsv)
    val hue = hsv[0]
    val sat = hsv[1]
    return (hue >= 330f || hue <= 15f) && sat > 0.35f
}

/**
 * v0.1.4: fallback UNGU DINAMIS (bukan emas/kuning): bila aksen
 * dinamis jatuh ke pink, putar hue-nya ke ungu (270°) dengan
 * saturasi/value yang sama — tetap "ungu dinamis v0.1.2", tidak
 * ada kuning/emas di mana pun.
 */
private fun purpleFallback(color: Color): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(color.toArgb(), hsv)
    hsv[0] = 270f
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/** v0.3.5 (Bos, referensi Salt): warna Material Solid = Salt
 *  Player — latar hampir hitam ungu #15121B, kartu ungu gelap
 *  #221E2D (disampel dari screenshot Salt Bos), bukan teal
 *  gelap. Tema terang tetap solid terang. */
val NfdPalette.solidSurface: Color
    get() = Color.White.copy(alpha = 0.14f)

val NfdPalette.solidBackground: Color
    get() = if (ink.red > 0.5f) Color(0xFF0A0A0A) else bgEnd

/**
 * Kartu kaca: blur latar belakang asli (Haze) + tint kaca + border
 * terang + bayangan lembut. Bukan panel solid.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(16.dp),
    onClick: (() -> Unit)? = null,
    // v0.2.1: radius blur khusus (panel bawah layar memakai
    // slider "Blur latar bawah"); null = slider "Besar blur".
    blurDpOverride: Float? = null,
    // v0.3.25 (Bos: "Lubliat kotak di panel grup?"): panel
    // dialog/menu tanpa garis kotak border — kaca/blur tetap.
    showBorder: Boolean = true,
    content: @Composable () -> Unit,
) {
    val p = NfdColors
    val lab = LocalGlassLab.current
    val hazeState = LocalHazeState.current
    val materialBlur = lab.materialBlur(blurDpOverride ?: lab.blurDpEfektif)
    val glassModifier = if (materialBlur == null) {
        // Material Warna Solid: permukaan opak warna Salt.
        Modifier.background(p.solidSurface, shape)
    } else if (hazeState != null) {
        Modifier
            .clip(shape)
            .hazeChild(state = hazeState) {
                blurRadius = materialBlur.dp
                backgroundColor = lab.scaledGlassAlpha(p.glass)
                noiseFactor = 0f
            }
    } else {
        // Fallback tanpa Haze: permukaan translusen + border terang.
        Modifier.background(lab.scaledGlassAlpha(p.glass), shape)
    }
    Box(
        modifier = modifier
            .shadow(
                elevation = 8.dp,
                shape = shape,
                ambientColor = p.gold.copy(alpha = 0.0875f * lab.yellowAlpha),
                spotColor = p.gold.copy(alpha = 0.10f * lab.yellowAlpha),
            )
            .clip(shape)
            .then(glassModifier)
            .background(
                Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.03f),
                        Color.Transparent,
                        p.gold.copy(alpha = 0.031f * lab.yellowAlpha),
                    )
                ),
                shape,
            )
            .then(
                if (showBorder) Modifier.border(
                    1.dp,
                    Brush.linearGradient(
                        listOf(
                            Color.White.copy(alpha = 0.15f),
                            p.gold.copy(alpha = 0.5625f * lab.yellowAlpha),
                            Color.White.copy(alpha = 0.03f),
                        )
                    ),
                    shape,
                ) else Modifier
            )
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        content()
    }
}

/** Radius kartu kaca standar file desain (26dp untuk panel besar). */
fun glassShape(radius: Dp = 16.dp): Shape = RoundedCornerShape(radius)

/**
 * v0.1.12: SEMUA permukaan kaca ngikutin Glass Lab — bukan cuma dock.
 * Bukti video Bos: kartu/pil/bubble lain kelihatan datar, tidak berubah
 * saat slider Lab Kaca digeser. Akarnya: banyak permukaan masih pakai
 * warna kaca palet mentah (p.glassStrong/p.glassSoft/p.field) tanpa
 * Haze dan tanpa membaca Lab Kaca sama sekali — hanya dock, top bar,
 * dan GlassCard yang terhubung.
 *
 * Aturan baru: tiap permukaan kaca memakai salah satu dari dua ini —
 * [Modifier.nfdGlass] (blur Haze + opasitas ngikut slider, untuk
 * permukaan yang duduk langsung di atas background/konten) atau
 * [GlassLab.scaledGlassAlpha] (opasitas ngikut slider saja, untuk
 * permukaan yang bersarang di dalam kartu kaca lain atau dirender di
 * window terpisah seperti dialog/menu — Haze tidak bisa blur di sana).
 * Pada nilai slider default, hasilnya IDENTIK dengan sebelumnya.
 */
fun GlassLab.scaledGlassAlpha(base: Color, minAlpha: Float = 0f): Color {
    val factor = (glassAlpha / GlassLab.Default.glassAlpha).coerceIn(0f, 1.25f) *
        materialTintFactor
    // v0.2.6: lantai alpha opsional — bubble pesan sendiri tidak
    // boleh jadi nyaris tembus oleh Material Kaca Transparan
    // (faktor tint 0,35) sementara teksnya mengasumsikan latar
    // aksen pekat; itulah akar teks Bos gelap-di-atas-gelap.
    return base.copy(alpha = maxOf(base.alpha * factor, minAlpha).coerceIn(0f, 1f))
}

/** Permukaan kaca standar v0.1.12: blur "Besar blur" + tint yang
 *  opasitasnya ngikut "Opasitas kaca". Tanpa Haze = tint saja. */
@Composable
fun Modifier.nfdGlass(shape: Shape, tint: Color, minTintAlpha: Float = 0f): Modifier {
    val p = NfdColors
    val lab = LocalGlassLab.current
    val hazeState = LocalHazeState.current
    val materialBlur = lab.materialBlur()
    return shadow(
        elevation = 6.dp,
        shape = shape,
        ambientColor = p.gold.copy(alpha = 0.075f * lab.yellowAlpha),
        spotColor = p.gold.copy(alpha = 0.094f * lab.yellowAlpha),
    ).clip(shape).then(
        if (materialBlur == null) {
            // Warna Solid: permukaan ber-lantai alpha (bubble sendiri)
            // tetap warna aksennya sendiri, bukan glassStrong —
            // kalau tidak, teks btnInk gelap di atas glassStrong
            // gelap dan bubble sendiri kehilangan pembeda.
            if (minTintAlpha > 0f) {
                Modifier.background(tint.copy(alpha = maxOf(minTintAlpha, 0.96f)), shape)
            } else {
                Modifier.background(p.solidSurface, shape)
            }
        } else if (hazeState != null) {
            Modifier
                .clip(shape)
                .hazeChild(state = hazeState) {
                    blurRadius = materialBlur.dp
                    backgroundColor = lab.scaledGlassAlpha(tint, minTintAlpha)
                    noiseFactor = 0f
                }
        } else {
            Modifier.background(lab.scaledGlassAlpha(tint, minTintAlpha), shape)
        }
    ).background(
        Brush.linearGradient(
            listOf(
                Color.White.copy(alpha = 0.03f),
                Color.Transparent,
                p.gold.copy(alpha = 0.025f * lab.yellowAlpha),
            )
        ),
        shape,
    ).border(
        1.dp,
        Brush.linearGradient(
            listOf(
                Color.White.copy(alpha = 0.15f),
                p.gold.copy(alpha = 0.50f * lab.yellowAlpha),
                Color.White.copy(alpha = 0.15f),
            )
        ),
        shape,
    )
}
