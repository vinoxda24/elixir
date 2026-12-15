package com.elixir.ai.ui

import androidx.compose.ui.res.painterResource

import com.elixir.ai.R


import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.hazeChild
import com.elixir.ai.BridgeQuote
import androidx.compose.foundation.layout.Arrangement

// ---- Komponen kecil persis file desain Baru 6 ----

/** Tombol pil. solid = gelap/emas (file: .btn.solid), ghost = kaca.
 *  glass = kaca dengan blur nyata (Haze, seperti kartu kaca) —
 *  v0.1.6, hanya untuk pil "Sinkron kuota" (perintah Bos). */
@Composable
fun NfdButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    solid: Boolean = false,
    enabled: Boolean = true,
    glass: Boolean = false,
) {
    val p = NfdColors
    val lab = LocalGlassLab.current
    val hazeState = LocalHazeState.current
    // v0.1.1: warna solid ikut palet — bila "Tema Warna Dinamis"
    // menyala, p.btn sudah berisi warna dinamis sistem (diatur di
    // NfdTheme); mati = emas Kaca Elegan.
    // v0.1.6: varian glass = kaca blur nyata (Haze) + border tipis,
    // teks p.ink supaya terbaca di atas kaca — bukan solid lavender.
    val glassModifier = if (hazeState != null) {
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .hazeChild(state = hazeState) {
                blurRadius = lab.blurDpEfektif.dp
                backgroundColor = lab.scaledGlassAlpha(p.glass)
                noiseFactor = 0.08f
                inputScale = dev.chrisbanes.haze.HazeInputScale.Fixed(0.5f)
            }
    } else {
        Modifier.background(lab.scaledGlassAlpha(p.glass), RoundedCornerShape(999.dp))
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .then(
                if (solid) Modifier.nfdGlass(RoundedCornerShape(999.dp), p.glassStrong).border(1.dp, p.edge, RoundedCornerShape(999.dp))
                else if (glass) glassModifier.then(Modifier.border(1.dp, p.edge, RoundedCornerShape(999.dp)))
                // v0.1.12: pil biasa (ghost) ikut Glass Lab — dulu
                // latarnya datar p.glassStrong tanpa Haze, jadi slider
                // blur/opasitas tidak pernah mengubah pil ini.
                else Modifier.nfdGlass(RoundedCornerShape(999.dp), p.glassStrong)
                    .border(1.dp, p.edge, RoundedCornerShape(999.dp))
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontFamily = NeueEinstellung,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            color = if (solid) p.ink else p.ink,
            // v0.1.1: teks pil tidak boleh wrap/potong ("Sinkron kuota").
            maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Chip filter pil (file: .chip). */
@Composable
fun NfdChip(
    text: String,
    on: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = NfdColors
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .then(
                if (on) Modifier.nfdGlass(RoundedCornerShape(999.dp), p.glassStrong).border(1.dp, p.edge, RoundedCornerShape(999.dp))
                // v0.1.8: pil kaca (off) ikut "Besar blur" — dulu
                // latarnya datar p.glassSoft tanpa Haze, jadi slider
                // blur tidak pernah mengubah pil apa pun.
                // v0.1.12: opasitasnya juga ngikut "Opasitas kaca".
                else Modifier.nfdGlass(RoundedCornerShape(999.dp), p.glassSoft)
                    .border(1.dp, p.edgeSoft, RoundedCornerShape(999.dp))
            )
            .clickable(onClick = onClick)
            .heightIn(min = 40.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontFamily = NeueEinstellung,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            color = if (on) p.ink else p.ink,
            // v0.1.1: teks chip satu baris, tidak wrap di tengah kata.
            maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Kolom input pil (file: .field). */
@Composable
fun NfdField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    /** v0.1.8: ikon di depan teks (misal kaca pembesar di kolom
     *  pencarian ala video M-muse Velix). Null = tanpa ikon. */
    leadingIcon: androidx.compose.ui.graphics.painter.Painter? = null,
) {
    val p = NfdColors
    val lab = LocalGlassLab.current
    val hazeState = LocalHazeState.current
    Box(
        // v0.1.8: kolom input pil ikut "Besar blur" (Haze) seperti
        // pil kaca lainnya — dulu latarnya datar p.field.
        // v0.1.12: opasitasnya juga ngikut "Opasitas kaca".
        modifier = modifier
            .clip(RoundedCornerShape(if (singleLine) 999.dp else 16.dp))
            .then(
                if (hazeState != null) Modifier.hazeChild(state = hazeState) {
                    blurRadius = lab.blurDpEfektif.dp
                    backgroundColor = lab.scaledGlassAlpha(p.field)
                    noiseFactor = 0.08f
                    inputScale = dev.chrisbanes.haze.HazeInputScale.Fixed(0.5f)
                } else Modifier.background(lab.scaledGlassAlpha(p.field), RoundedCornerShape(if (singleLine) 999.dp else 16.dp))
            )
            .border(1.dp, p.edgeSoft, RoundedCornerShape(if (singleLine) 999.dp else 16.dp))
            .padding(horizontal = 14.dp, vertical = if (singleLine) 8.dp else 12.dp),
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            textStyle = TextStyle(
                fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp, color = p.ink,
            ),
            modifier = Modifier.fillMaxWidth(),
            // v0.3.6 (Bos): kursor bawaan hitam tidak kelihatan
            // di composer gelap — ikut aksen Dynamic.
            cursorBrush = androidx.compose.ui.graphics.SolidColor(p.btn),
            decorationBox = { inner ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (leadingIcon != null) {
                        Icon(
                            painter = leadingIcon,
                            contentDescription = null,
                            tint = p.inkSoft,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        if (value.isEmpty()) {
                            Text(
                                text = placeholder,
                                fontFamily = NeueEinstellung, fontSize = 14.sp, color = p.inkSoft,
                            )
                        }
                        inner()
                    }
                }
            },
        )
    }
}

/** Bar kuota dengan gradasi sage→emas (file: .track/.fill). */
@Composable
fun QuotaBar(percent: Int, modifier: Modifier = Modifier) {
    val p = NfdColors
    val lab = LocalGlassLab.current
    val pct = percent.coerceIn(0, 100)
    // v0.4.75 (Bos: "proges juga ngikut dynamic"): Tema Warna
    // Dinamis hidup = isi progress warna dynamic teks/ikon
    // (aksen p.ok); mati = warna sekarang. Peringatan/bahaya
    // tetap semantik.
    val fill = when {
        pct >= 85 -> Brush.horizontalGradient(listOf(p.bad, p.rose))
        pct >= 70 -> Brush.horizontalGradient(listOf(p.warn, p.gold2))
        lab.dynamicTheme -> Brush.horizontalGradient(listOf(p.ok, p.ok))
        else -> Brush.horizontalGradient(listOf(p.sage, p.gold2))
    }
    // v0.4.78 (Bos: "Bar progesnya kecilin biar lebih enak, kek
    // bar vote tuh enak"): tipis 4dp tanpa border, seperti vote.
    Box(
        modifier = modifier
            .height(4.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(p.track),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(pct / 100f)
                .height(4.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(fill),
        )
    }
}

/** Titik status kecil (file: .dot). */
@Composable
fun StatusDot(status: String, modifier: Modifier = Modifier) {
    val p = NfdColors
    val color = when (status) {
        "aktif" -> p.ok
        "batas" -> p.warn
        else -> p.inkSoft.copy(alpha = 0.5f)
    }
    Box(
        modifier = modifier
            .size(9.dp)
            .clip(CircleShape)
            .background(color),
    )
}

/** Label pil status (file: .pill-tag). */
@Composable
fun StatusPill(status: String, modifier: Modifier = Modifier) {
    val p = NfdColors
    val (text, color) = when (status) {
        "aktif" -> "Aktif" to p.ok
        "batas" -> "Dekat batas" to p.bad
        else -> "Istirahat" to p.warn
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            // v0.1.12: pil status ikut Glass Lab — dulu latarnya datar
            // p.glassSoft tanpa Haze.
            .nfdGlass(RoundedCornerShape(999.dp), p.glassSoft)
            .border(1.dp, p.edgeSoft, RoundedCornerShape(999.dp))
            .padding(horizontal = 9.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontFamily = NeueEinstellung,
            fontWeight = FontWeight.SemiBold,
            fontSize = 10.sp,
            color = color,
        )
    }
}

/** Judul halaman (file: .view-head h2 + p). */
@Composable
fun SectionHead(
    title: @Composable () -> Unit,
    subtitle: String = "",
    /** v0.1.7: ikon gerigi Lab Kaca di depan judul halaman (perintah
     *  Bos) — menggantikan ikon sliders di kanan atas TopBar. */
    onOpenGlassLab: (() -> Unit)? = null,
) {
    val p = NfdColors
    val lab = LocalGlassLab.current
    val hazeState = LocalHazeState.current
    // v0.1.1: susun VERTIKAL seperti .view-head Baru 6 saat layar
    // sempit (flex-wrap: wrap) — judul dapat lebar penuh sehingga
    // tidak terjepit jadi "Grup & broadca st"; subtitle di bawahnya.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onOpenGlassLab != null) {
                // v0.1.7: gerigi dikasih BACKGROUND KACA BULAT —
                // lingkaran kaca (translusen + blur Haze + border
                // tipis, seperti kartu kaca) di belakang ikon gerigi.
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .then(
                            if (hazeState != null) {
                                Modifier.hazeChild(state = hazeState) {
                                    blurRadius = lab.blurDpEfektif.dp
                                    backgroundColor = lab.scaledGlassAlpha(p.glass)
                                    noiseFactor = 0.08f
                                    inputScale = dev.chrisbanes.haze.HazeInputScale.Fixed(0.5f)
                                }
                            } else Modifier.background(lab.scaledGlassAlpha(p.glass), CircleShape)
                        )
                        .border(1.dp, p.edge, CircleShape)
                        .clickable(onClick = onOpenGlassLab),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_dz_gear),
                        contentDescription = "Lab Kaca",
                        tint = p.gold,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
            }
            Box(modifier = Modifier.weight(1f)) { title() }
        }
        if (subtitle.isNotBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                fontFamily = NeueEinstellung,
                fontSize = 14.sp,
                color = p.inkSoft,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Judul halaman: satu font SemiBold, kata aksen warna aksen (file: h2 em). */
// v0.1.5 (perintah Bos, koreksi): kata aksen ("pilihanmu", "akun",
// "agen", "broadcast") yang dulu miring serif — DIHAPUS miringnya.
// v0.1.5 (klarifikasi final Bos): WARNANYA TETAP lavender/ungu
// aksen (p.gold), yang diganti hanya FONT-nya: dari serif miring
// jadi Neue Einstellung SemiBold seperti teks lainnya.
// Tetap SATU Text (AnnotatedString) supaya judul tidak pernah
// terpotong di tengah kata (perbaikan v0.1.1).
@Composable
fun SerifTitle(before: String, gold: String, after: String = "") {
    val p = NfdColors
    Text(
        text = buildAnnotatedString {
            append(before)
            withStyle(SpanStyle(color = p.gold)) {
                append(gold)
            }
            append(after)
        },
        fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp, color = p.ink,
        maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
    )
}

/** Gelembung pesan (file: .msg). */
@Composable
fun MessageBubble(
    from: String?,
    text: String,
    me: Boolean,
    sys: Boolean,
    fromColor: Color? = null,
    modifier: Modifier = Modifier,
    /** v0.1.1: sorot emas saat chat melompat ke pesan ini. */
    highlighted: Boolean = false,
    /** v0.1.1: kutipan di atas bubble — ketuk = lompat ke pesan dikutip. */
    replyToLabel: String? = null,
    replyToText: String? = null,
    onQuoteClick: (() -> Unit)? = null,
    /** v0.2.4: reaksi emoji menempel di pesan (ala Telegram). */
    reaction: String? = null,
    /** v0.3.0: lampiran pesan — gambar tampil thumbnail kecil. */
    attachments: List<MessageAttachment> = emptyList(),
    /** v0.3.5 (Bos): seleksi teks ala Telegram — teks bubble
     *  bisa diseleksi sebagian dengan penanda geser lalu disalin. */
    textSelectable: Boolean = false,
    /** v0.3.22 (Bos): anggota lagi tugas berjalan — border
     *  bubble berdenyut warna status tugasnya. Null = normal. */
    taskPulseColor: Color? = null,
    /** v0.4.19 (Bos: "Kasih tanda kalo pesan antre"): pesan sendiri
     *  masih antre relay — jam + "antre" menggantikan titik hijau. */
    queued: Boolean = false,
    /** v0.4.42: petakan nama mentah kutipan ke nama tampil
     *  akun orang yang sama (vinoxda_9 -> vinoxda9). */
    displayName: (String) -> String = { it },
) {
    val p = NfdColors
    val lab = LocalGlassLab.current
    // v0.2.9 (Bos: "Text warna buat seperti yg lainnya keliatan
    // beda banget"): warna teks pesan sendiri sama seperti pesan
    // anggota lain = ink utama tema (putih di tema gelap, gelap
    // di tema putih). Bukan hijau stabilo, bukan lavender.
    // Bubble tidak diubah sama sekali.
    // v0.3.0 (keputusan Bos): bubble sendiri persis simulasi
    // drawer — teal pekat rgba(45,212,191,.85), teks #04241F.
    val meText = p.ink
    if (sys) {
        Text(
            text = text,
            fontFamily = NeueEinstellung,
            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
            fontSize = 13.sp,
            color = p.inkSoft,
            textAlign = TextAlign.Center,
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
        )
        return
    }
    // v0.2.7 (Bos: "di gw ngga keliatan manual kutip pesanya"):
    // sama persis Muse Multi — marker manual [kutip: Nama|isi]
    // di-parse saat render, TIDAK PERNAH tampil mentah; jadi
    // kotak kutipan, isi pesan tampil normal di bawahnya.
    val parsedQuote = androidx.compose.runtime.remember(text) { BridgeQuote.parse(text) }
    val displayText = parsedQuote?.text?.takeIf { it.isNotBlank() } ?: if (parsedQuote != null) "" else text
    val quoteLabel = (parsedQuote?.label ?: replyToLabel)?.let(displayName)
    val quoteText = parsedQuote?.quotedText ?: replyToText
    val shape = if (me) {
        RoundedCornerShape(16.dp, 16.dp, 7.dp, 16.dp)
    } else {
        RoundedCornerShape(16.dp, 16.dp, 16.dp, 7.dp)
    }
    // v0.3.22 (Bos): denyut border tugas — alpha naik-turun
    // ~1,3 detik per siklus. Nilai animasi dibaca di fase draw
    // (drawWithContent) supaya bubble tidak recompose tiap
    // frame dan scroll tetap ringan; hanya bubble anggota
    // yang tugasnya berjalan yang punya animasi ini.
    val pulseAlpha = if (taskPulseColor != null && !me && !highlighted) {
        val transition = androidx.compose.animation.core.rememberInfiniteTransition(
            label = "taskPulse",
        )
        transition.animateFloat(
            initialValue = 0.20f,
            targetValue = 1f,
            animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                animation = androidx.compose.animation.core.tween(
                    durationMillis = 650,
                    easing = androidx.compose.animation.core.FastOutSlowInEasing,
                ),
                repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
            ),
            label = "taskPulseAlpha",
        )
    } else {
        null
    }
    Box(
        modifier = modifier
            // v0.3.1 (Bos: "space di gambar kosong buang"): bubble
            // membungkus isi persis (wrap content), bukan selalu
            // 82% lebar layar — gambar kecil tidak lagi menyisakan
            // ruang kosong besar di kanan/bawah. Maks 340dp.
            .widthIn(max = 340.dp)
            .then(
                // v0.1.12: bubble ikut Glass Lab (blur + opasitas) —
                // dulu warnanya mentah dari palet tanpa Haze, jadi
                // slider tidak pernah mengubah bubble. Sorot emas
                // (highlight) tetap solid seperti sebelumnya.
                // v0.2.6 (Bos: "Warna textnya bjir"): bubble sendiri
                // = aksen pekat (p.btn, lantai alpha 0,88) + teks
                // p.ink — pasangan kontras yang sama dengan tombol
                // utama, ikut Dynamic (accent/onPrimary). Sebelumnya
                // tint teal diskala Material Kaca Transparan jadi
                // alpha ~0,30 di atas latar gelap sementara teks
                // hard-code #04241F nyaris hitam = tidak terbaca.
                if (highlighted) Modifier.background(
                    p.gold2.copy(alpha = if (me) 0.80f else 0.45f), shape)
                else if (me) Modifier.nfdGlass(shape, p.bubbleThem)
                else Modifier.nfdGlass(shape, p.bubbleThem)
            )
            .then(
                when {
                    highlighted -> Modifier.border(2.dp, p.gold, shape)
                    !me -> Modifier.border(1.dp, p.edgeSoft, shape)
                    else -> Modifier.border(1.dp, p.edgeSoft, shape)
                }
            )
            .then(
                if (pulseAlpha != null && taskPulseColor != null) {
                    Modifier.drawWithContent {
                        drawContent()
                        val outline = shape.createOutline(size, layoutDirection, this)
                        val path = Path()
                        when (outline) {
                            is Outline.Rounded -> path.addRoundRect(outline.roundRect)
                            is Outline.Rectangle -> path.addRect(outline.rect)
                            is Outline.Generic -> path.addPath(outline.path)
                        }
                        drawPath(
                            path = path,
                            color = taskPulseColor.copy(alpha = pulseAlpha.value),
                            style = Stroke(width = 2.dp.toPx()),
                        )
                    }
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        androidx.compose.foundation.layout.Column {
            if (quoteLabel != null && quoteText != null) {
                // Kotak kutipan persis Muse Multi (QuoteBlock):
                // bar aksen tegak 3x30 di kiri, label tebal aksen
                // 11sp, isi 12sp sekunder maks 2 baris, radius 18,
                // border aksen; klik lompat ke pesan asal.
                val quoteAccent = if (me) meText else p.btn
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (me) meText.copy(alpha = 0.14f)
                            else lab.scaledGlassAlpha(p.glassSoft)
                        )
                        .border(1.dp, quoteAccent.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                        .then(if (onQuoteClick != null) Modifier.clickable(onClick = onQuoteClick) else Modifier)
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(30.dp)
                            .background(quoteAccent, RoundedCornerShape(2.dp)),
                    )
                    Column {
                        Text(
                            text = quoteLabel,
                            fontFamily = NeueEinstellung, fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = if (me) meText else p.btn,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = quoteText,
                            fontFamily = NeueEinstellung, fontSize = 12.sp,
                            color = if (me) meText.copy(alpha = 0.92f) else p.inkSoft,
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
            }
            // v0.3.14 (Bos: teks "KAMU" buang, bubble presisikan):
            // label pengirim hanya untuk pesan anggota lain. Bubble
            // sendiri tanpa label + tanpa spacer bekasnya, jadi
            // tingginya rapat mengikuti isi (padding 14/10 tetap).
            if (from != null && !me) {
                Text(
                    text = from.uppercase(),
                    fontFamily = NeueEinstellung,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.sp,
                    // v0.2.6: label pengirim di bubble sendiri ikut
                    // btnInk (inkSoft abu di atas aksen pekat pudar).
                    color = if (me) meText.copy(alpha = 0.90f)
                        else fromColor ?: p.inkSoft,
                    letterSpacing = 0.14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(4.dp))
            }
            if (attachments.isNotEmpty()) {
                BubbleAttachments(attachments, me)
                if (displayText.isNotBlank()) Spacer(modifier = Modifier.height(6.dp))
            }
            if (displayText.isNotBlank()) {
                val bubbleText: @Composable () -> Unit = {
                    Text(
                // v0.2.6: tag @all ditandai tebal berwarna di
                // bubble — kelihatan sebagai tag semua anggota.
                text = buildAnnotatedString {
                    val regex = Regex("(?i)(?<![A-Za-z0-9_.-])@all(?![A-Za-z0-9_.-])")
                    var last = 0
                    regex.findAll(displayText).forEach { match ->
                        append(displayText.substring(last, match.range.first))
                        withStyle(
                            SpanStyle(
                                color = if (me) meText else p.gold2,
                                fontWeight = FontWeight.Bold,
                            ),
                        ) { append(match.value) }
                        last = match.range.last + 1
                    }
                    append(displayText.substring(last))
                },
                fontFamily = NeueEinstellung,
                fontWeight = if (me) FontWeight.SemiBold else FontWeight.Normal,
                fontSize = 14.4.sp,
                lineHeight = 21.6.sp,
                // v0.2.6: warna teks bubble sendiri = p.ink,
                // pasangan kontras p.btn (ikut Dynamic accent/
                // onPrimary; gelap #04241F di atas teal terang,
                // putih di atas aksen tema putih) — bukan lagi
                // hard-code nyaris hitam di atas tint tembus.
                color = if (me) meText else p.ink,
                    )
                }
                if (textSelectable) {
                    androidx.compose.foundation.text.selection.SelectionContainer {
                        bubbleText()
                    }
                } else {
                    bubbleText()
                }
            }
            if (me && queued) {
                Row(
                    modifier = Modifier.align(Alignment.End).padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_dz_clock),
                        contentDescription = "Antre",
                        tint = p.inkSoft,
                        modifier = Modifier.size(11.dp),
                    )
                    Text(
                        text = "antre",
                        fontFamily = NeueEinstellung,
                        fontSize = 10.sp,
                        color = p.inkSoft,
                        maxLines = 1,
                    )
                }
            } else if (me) {
                Box(modifier = Modifier.align(Alignment.End).padding(top = 4.dp).size(7.dp).clip(CircleShape).background(Color(0xFF22C55E)).border(1.dp, p.edge, CircleShape))
            }
            if (!reaction.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(5.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .nfdGlass(RoundedCornerShape(999.dp), p.glassSoft)
                        .border(
                            1.dp,
                            if (me) meText.copy(alpha = 0.25f) else p.edge,
                            RoundedCornerShape(999.dp),
                        )
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(text = reaction, fontSize = 13.sp)
                }
            }
        }
    }
}

/**
 * v0.1.1: cari id pesan yang dikutip (label + isi kutipan) — pesan
 * kutipan hanya menyimpan label + isi, tanpa id. Cocokkan dari akhir
 * daftar (pesan terbaru dulu); isi kutipan dipotong 200 karakter
 * saat encode, jadi cocokkan prefix (min. 8 karakter supaya tidak
 * salah kena pesan pendek). Null bila tidak ketemu.
 */
fun findQuotedMessageId(
    messages: List<LocalGroupMessage>,
    label: String?,
    quoted: String?,
    excludeId: String? = null,
): String? {
    if (label.isNullOrBlank() || quoted.isNullOrBlank()) return null
    // v0.1.8: normalisasi spasi di KEDUA sisi — BridgeQuote.encode
    // memotong kutipan jadi 200 karakter DAN merapatkan spasi/baris
    // baru jadi satu spasi, sementara teks asli masih punya baris
    // baru. Tanpa normalisasi, kutipan pesan multi-baris (yang
    // paling sering) tidak pernah cocok -> klik kutipan diam saja.
    fun norm(s: String) = s.replace(Regex("\\s+"), " ").trim()
    val q = norm(quoted)
    // 1) label + teks cocok (paling baru dulu).
    for (i in messages.indices.reversed()) {
        val m = messages[i]
        if (m.id == excludeId) continue
        if (canonicalMemberKey(m.senderLabel) != canonicalMemberKey(label)) continue
        val clean = norm(com.elixir.ai.BridgeQuote.displayText(m.text))
        if (clean == q) return m.id
        if (q.length >= 8 && (clean.startsWith(q) || q.startsWith(clean))) return m.id
    }
    // 2) Fallback: teks saja (label bisa beda sebutan antar akun,
    // misal "Kamu" vs "Bos" vs nama akun) — teks kutipan cukup unik.
    for (i in messages.indices.reversed()) {
        if (messages[i].id == excludeId) continue
        val clean = norm(com.elixir.ai.BridgeQuote.displayText(messages[i].text))
        if (clean == q) return messages[i].id
        if (q.length >= 8 && (clean.startsWith(q) || q.startsWith(clean))) return messages[i].id
    }
    return null
}


// ---- v0.3.0 (Bos: "gambar ngga nampil", "gambarnya kecil saja,
// jangan gede-gede"): lampiran gambar di bubble grup tampil
// thumbnail kecil ringkas, klik = lihat besar (ACTION_VIEW).
// Sumber: link Drive (webViewLink), Supabase publicUrl, content://
// lokal. Sebelumnya MessageBubble tidak pernah menerima lampiran,
// jadi gambar anggota tidak tampil sama sekali.
private val bubbleImageCache = android.util.LruCache<String, android.graphics.Bitmap>(32)

private fun bubbleImageUrl(uri: String): String {
    // Drive webViewLink bukan file gambar langsung; pakai thumbnail.
    val drive = Regex("""drive\.google\.com/file/d/([^/]+)""").find(uri)
    if (drive != null) return "https://drive.google.com/thumbnail?id=${drive.groupValues[1]}&sz=w640"
    val driveId = Regex("""drive\.google\.com/(?:open|uc)\?[^#]*id=([^&]+)""").find(uri)
    if (driveId != null) return "https://drive.google.com/thumbnail?id=${driveId.groupValues[1]}&sz=w640"
    return uri
}

private fun decodeSampled(bytes: ByteArray, maxPx: Int = 640): android.graphics.Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (bounds.outWidth / sample > maxPx || bounds.outHeight / sample > maxPx) sample *= 2
    return BitmapFactory.decodeByteArray(
        bytes, 0, bytes.size,
        BitmapFactory.Options().apply { inSampleSize = sample },
    )
}

@Composable
private fun BubbleAttachments(attachments: List<MessageAttachment>, me: Boolean) {
    val p = NfdColors
    val lab = LocalGlassLab.current
    val context = LocalContext.current
    fun open(att: MessageAttachment) {
        runCatching {
            val uri = Uri.parse(att.uri)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, att.mime ?: "*/*")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
        }
    }
    val images = attachments.filter {
        (it.mime ?: "").startsWith("image/") ||
            it.uri.substringBefore('?').lowercase().let { u ->
                u.endsWith(".jpg") || u.endsWith(".jpeg") || u.endsWith(".png") ||
                    u.endsWith(".webp") || u.endsWith(".gif")
            } || it.uri.contains("drive.google.com")
    }
    val files = attachments - images.toSet()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        images.chunked(2).forEach { rowImages ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                rowImages.forEach { att ->
                    val url = bubbleImageUrl(att.uri)
                    val bitmap by produceState<android.graphics.Bitmap?>(bubbleImageCache.get(url), url) {
                        if (value == null) {
                            value = withContext(Dispatchers.IO) {
                                runCatching {
                                    val bytes = if (url.startsWith("http")) {
                                        val conn = URL(url).openConnection() as HttpURLConnection
                                        conn.connectTimeout = 10000
                                        conn.readTimeout = 15000
                                        conn.instanceFollowRedirects = true
                                        conn.inputStream.use { it.readBytes() }
                                    } else {
                                        context.contentResolver.openInputStream(Uri.parse(att.uri))
                                            ?.use { it.readBytes() } ?: return@runCatching null
                                    }
                                    decodeSampled(bytes)?.also { bubbleImageCache.put(url, it) }
                                }.getOrNull()
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .width(if (images.size == 1) 168.dp else 108.dp)
                            .height(if (images.size == 1) 126.dp else 96.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(lab.scaledGlassAlpha(p.glassSoft))
                            .border(1.dp, p.edgeSoft, RoundedCornerShape(16.dp))
                            .clickable { open(att) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap!!.asImageBitmap(),
                                contentDescription = att.name ?: "Gambar",
                                modifier = Modifier.fillMaxWidth().height(
                                    if (images.size == 1) 126.dp else 96.dp
                                ),
                                contentScale = ContentScale.Crop,
                            )
                        } else {
                            Text(
                                text = att.name ?: "Gambar",
                                fontFamily = NeueEinstellung, fontSize = 11.sp,
                                color = p.inkSoft, maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(8.dp),
                            )
                        }
                    }
                }
            }
        }
        files.forEach { att ->
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(lab.scaledGlassAlpha(p.glassSoft))
                    .border(1.dp, p.edgeSoft, RoundedCornerShape(16.dp))
                    .clickable { open(att) }
                    .padding(horizontal = 10.dp, vertical = 7.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(R.drawable.ic_dz_paperclip),
                        contentDescription = null,
                        tint = if (me) p.ink else p.inkSoft,
                        modifier = Modifier.size(12.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = att.name ?: "Lampiran",
                        fontFamily = NeueEinstellung, fontSize = 12.sp,
                        color = if (me) p.ink else p.inkSoft,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}


/** v0.4.19: cocokkan lari antre (RelayRunStore.pendingRuns) ke
 *  bubble pesan sendiri. triggerText bisa berawalan kutipan
 *  "[membalas ...] " dan/atau berakhiran baris "[lampiran: ...]",
 *  jadi cocokkan isi bubble di dalam trigger. Per lari hanya
 *  pesan sendiri TERBARU yang cocok yang ditandai (teks sama lama
 *  tidak ikut bertanda). */
fun queuedMessageIds(
    pending: List<com.elixir.ai.RelayRun>,
    messages: List<LocalGroupMessage>,
): Set<String> {
    if (pending.isEmpty()) return emptySet()
    val ids = mutableSetOf<String>()
    pending.forEach { run ->
        val match = messages.lastOrNull { msg ->
            msg.groupId == run.groupId && msg.senderId == "user" &&
                isQueuedTrigger(run.triggerText, msg.text)
        }
        match?.let { ids += it.id }
    }
    return ids
}

fun isQueuedTrigger(triggerText: String, messageText: String): Boolean {
    val trigger = triggerText.trim()
    val text = messageText.trim()
    if (text.isEmpty()) return trigger.contains("[lampiran:")
    return trigger == text ||
        trigger.endsWith(text) ||
        trigger.contains("$text\n[lampiran:")
}
