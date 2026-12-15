package com.elixir.ai.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.painterResource
import com.elixir.ai.R
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.hazeChild

// ======================================================================
// Elixir v0.2.0 — token presisi simulasi drawer (sumber:
// ~/workspace/nfd-simulasi-spek.md, 1px CSS = 1dp, 1rem = 16sp).
// ======================================================================

object ElixirSpec {
    // v0.2.4 (verdict Bos "Ketinggian" + teks Tools kepotong):
    // drawer panel melayang ala Salt, sedikit lebih lebar.
    val DrawerWidthFraction = 0.48f
    val DrawerMaxWidth = 184.dp
    val DrawerRadius = 16.dp
    // v0.2.4 (Bos: "Besarin"): lingkaran bilah atas 34->42dp,
    // semua sama besar, ikon ikut proporsional.
    val GlassCircle = 42.dp
    val FlameIcon = 22.dp
    val TopIcon = 20.dp
    val PageTitle = 20.48.sp
    val PageSub = 13.12.sp
    val MenuText = 13.44.sp
    val ToolsMenuText = 10.4.sp
    val MenuRowMinHeight = 48.dp
    val CardRadius = 16.dp
    val BubbleRadius = 20.dp
    val BubbleTail = 7.dp
    val BubbleText = 14.4.sp
    val Avatar = 46.dp

    val Teal = Color(0xFF2DD4BF)
    val TealLight = Color(0xFF5EEAD4)
    val AccentText = Color(0xFFA7F3E8)
    val Amber = Color(0xFFE8B26A)
    val AmberLight = Color(0xFFF3CF9A)
    val Screen = Color.Transparent
    val TopIconTint = Color(0xFFDFF7F2)
}

/**
 * Ikon menu pembuka drawer (file ic_menu dari Bos, v0.2.4:
 * "Logo api ganti") — vector drawable res/drawable/ic_menu.xml,
 * glyph di dalam lingkaran kaca bilah atas, background tetap.
 * Drawer terbuka: scale 1.12.
 */
@Composable
fun FlameGlyph(open: Boolean, modifier: Modifier = Modifier) {
    val scl by animateFloatAsState(if (open) 1.12f else 1f, tween(420), label = "menuScale")
    Icon(
        painter = painterResource(R.drawable.ic_dz_menu),
        contentDescription = "Menu",
        tint = ElixirSpec.TopIconTint,
        modifier = modifier
            .size(ElixirSpec.FlameIcon)
            .scale(scl),
    )
}

/** Lingkaran kaca 34dp seragam top bar/header (api, sinkron,
 *  pencarian, gear) — semua sama besar persis spek. */
@Composable
fun GlassCircleButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = ElixirSpec.GlassCircle,
    content: @Composable () -> Unit,
) {
    val p = NfdColors
    val lab = LocalGlassLab.current
    val hazeState = LocalHazeState.current
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .then(
                if (lab.materialBlur() == null) {
                    Modifier.background(p.solidSurface, CircleShape) // v0.3.8 Bos: lingkaran solid Salt, bukan teal
                } else if (hazeState != null) {
                    Modifier.hazeChild(state = hazeState) {
                        blurRadius = lab.materialBlur()!!.dp
                        backgroundColor = lab.scaledGlassAlpha(p.glass)
                        noiseFactor = 0.08f
                        inputScale = dev.chrisbanes.haze.HazeInputScale.Fixed(0.5f)
                    }
                } else Modifier.background(lab.scaledGlassAlpha(p.glass), CircleShape)
            )
            // v0.4.16 (Bos: garis navy tipis di tombol hamburger):
            // border dulu p.edge = outlineVariant Dynamic dari
            // wallpaper, tint navy/birunya kelihatan sebagai garis
            // lingkaran. Kini putih netral tipis seperti kaca lain.
            .border(1.dp, Color.White.copy(alpha = 0.20f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/**
 * Saklar pil kaca (spek): 46×27 radius 999, knob 21 geser 22,
 * trek+knob glass ngikut material, nonaktif opacity .38.
 * Satu-satunya saklar app — jangan pakai Switch Material
 * (treknya putih solid, tidak ikut kaca).
 */
@Composable
fun PillSwitch(
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    val p = NfdColors
    val lab = LocalGlassLab.current
    val knobX by animateFloatAsState(if (checked) 22f else 1f, tween(220), label = "knob")
    // v0.4.7 (Bos: "Kenapa ngga ikut glas"): trek saklar kaca
    // ngikut material + slider Glass Lab (nfdGlass), bukan putih
    // solid. Menyala tint lebih pekat, mati lebih tipis.
    Box(
        modifier = Modifier
            .size(width = 46.dp, height = 27.dp)
            .alpha(if (enabled) 1f else 0.38f)
            .nfdGlass(
                RoundedCornerShape(999.dp),
                if (checked) p.glassStrong else p.glassSoft,
            )
            .clickable(enabled = enabled) { onCheckedChange(!checked) },
    ) {
        Box(
            modifier = Modifier
                // v0.4.55: knob persis tengah trek (27-21=6, /2=3),
                // tadinya y=2 jadi saklar kelihatan miring ke atas.
                .offset(x = knobX.dp, y = 3.dp)
                .size(21.dp)
                .clip(CircleShape)
                .background(
                    lab.scaledGlassAlpha(
                        Color.White.copy(alpha = if (checked) 0.35f else 0f),
                    ),
                )
                .border(1.dp, Color.White.copy(alpha = 0.85f), CircleShape),
        )
    }
}
