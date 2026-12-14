package com.elixir.ai.ui

import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import android.os.Build
import android.widget.ImageView
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.Text
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** v1.9.206 (P7): cache bitmap avatar di memori (per URI, maks 24) —
 *  scroll pergi-balik tidak lagi decode ulang dari disk tiap recompose. */
private object AvatarBitmapCache {
    private val map = object : LinkedHashMap<String, android.graphics.Bitmap>(32, 0.75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, android.graphics.Bitmap>
        ): Boolean = size > 24
    }

    @Synchronized
    fun get(key: String): android.graphics.Bitmap? = map[key]

    @Synchronized
    fun put(key: String, bitmap: android.graphics.Bitmap) {
        map[key] = bitmap
    }
}

/** v1.9.207: cache byte mentah avatar (per URI, maks 8, cap 4 MB) —
 *  scroll pergi-balik tidak baca disk lagi; decode drawable dari
 *  memori di IO tetap jauh lebih murah daripada decode full-res
 *  dari disk di main thread. */
private object AvatarBytesCache {
    private val map = object : LinkedHashMap<String, ByteArray>(16, 0.75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, ByteArray>
        ): Boolean = size > 8
    }

    @Synchronized
    fun get(key: String): ByteArray? = map[key]

    @Synchronized
    fun put(key: String, bytes: ByteArray) {
        map[key] = bytes
    }
}

private fun readCappedAvatarBytes(input: InputStream, maxBytes: Int): ByteArray? {
    return runCatching {
        input.use {
            val buf = ByteArray(32 * 1024)
            val out = java.io.ByteArrayOutputStream()
            var total = 0
            while (true) {
                val n = it.read(buf)
                if (n < 0) break
                total += n
                if (total > maxBytes) return null
                out.write(buf, 0, n)
            }
            out.toByteArray()
        }
    }.getOrNull()
}

/** v1.9.207: decode drawable avatar di IO, di-sampling ke [targetPx].
 *  Menggantikan decodeAvatarBitmap + ImageDecoder di factory/update
 *  AndroidView — keduanya jalan di main thread, full-res 2576x2576,
 *  tiap avatar masuk-keluar layar saat scroll (logcat Bos v1.9.206:
 *  SkJpegCodec onGetPixels 5x dalam 21 detik + frame skip 30-38).
 *  GIF tetap animasi (AnimatedImageDrawable); statis masuk cache
 *  bitmap per URI+target supaya scroll tidak decode ulang. */
private suspend fun decodeAvatarDrawable(
    context: android.content.Context,
    uriString: String,
    targetPx: Int
): Drawable? = withContext(Dispatchers.IO) {
    val cacheKey = "$uriString@$targetPx"
    AvatarBitmapCache.get(cacheKey)?.let {
        return@withContext BitmapDrawable(context.resources, it)
    }
    runCatching {
        val bytes = AvatarBytesCache.get(uriString) ?: run {
            val read = if (uriString.startsWith("http://") || uriString.startsWith("https://")) {
                val connection = (URL(uriString).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 10_000
                    instanceFollowRedirects = true
                }
                try {
                    check(connection.responseCode in 200..299) { "HTTP ${connection.responseCode}" }
                    readCappedAvatarBytes(connection.inputStream, 4 * 1024 * 1024)
                } finally {
                    connection.disconnect()
                }
            } else {
                context.contentResolver.openInputStream(Uri.parse(uriString))?.let {
                    readCappedAvatarBytes(it, 4 * 1024 * 1024)
                }
            }
            read?.also { AvatarBytesCache.put(uriString, it) }
                ?: return@runCatching null
        }
        val source = ImageDecoder.createSource(ByteBuffer.wrap(bytes))
        val drawable = ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
            val w = info.size.width
            val h = info.size.height
            val scale = minOf(1f, targetPx / maxOf(w, h).toFloat())
            if (scale < 1f) {
                decoder.setTargetSize(
                    maxOf(1, (w * scale).toInt()),
                    maxOf(1, (h * scale).toInt())
                )
            }
        }
        if (drawable is BitmapDrawable) {
            drawable.bitmap?.let { AvatarBitmapCache.put(cacheKey, it) }
        }
        drawable
    }.getOrNull()
}

/** Avatar akun: foto profil pilihan pengguna bila ada, selain itu logo M. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AccountAvatar(
    account: MuseAccount?,
    label: String,
    size: Dp,
    ringColor: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    uriOverride: String? = null,
    // Kunci foto di ProfilePhotoStore (mis. "grup-<id>" untuk foto grup).
    // Bila diisi, foto diambil dari kunci ini dulu sebelum label/avatarUri.
    photoKey: String? = null,
    // v1.9.175: avatar di chat tanpa border ring (permintaan Bos);
    // daftar/kartu/popup profil tetap memakai ring.
    showRing: Boolean = true,
    shape: Shape = CircleShape,
    shadowElevation: Dp = 0.dp
) {
    val context = LocalContext.current
    val buzzCtx = androidx.compose.ui.platform.LocalContext.current
    // v1.9.177: baca revision state supaya avatar recompose begitu
    // marker [foto-profil] diterapkan, dan ambil foto tersimpan
    // langsung di sini (uriOverride dari parent bisa basi karena
    // parent tidak recompose saat foto berubah di latar belakang).
    val photoRevision = com.elixir.ai.ProfilePhotoStore.revision
    val storedUri = remember(photoRevision, label, account?.label, account?.detectedName, photoKey) {
        photoKey?.let { com.elixir.ai.ProfilePhotoStore.get(context, it) }
            ?: com.elixir.ai.ProfilePhotoStore.get(context, label)
            ?: account?.label?.let {
                com.elixir.ai.ProfilePhotoStore.get(context, it)
            }
            ?: account?.detectedName?.let {
                com.elixir.ai.ProfilePhotoStore.get(context, it)
            }
    }
    val uriString = storedUri ?: uriOverride ?: account?.avatarUri
    // v1.9.207: decode drawable (termasuk GIF) di IO + sampling ke
    // ukuran tampil — factory/update AndroidView di bawah TIDAK lagi
    // decode apa pun di main thread.
    val targetPx = remember(size) {
        (size.value * context.resources.displayMetrics.density)
            .toInt().coerceIn(48, 512)
    }
    val avatarDrawable by produceState<Drawable?>(
        initialValue = null, uriString, targetPx
    ) {
        value = uriString?.let { decodeAvatarDrawable(context, it, targetPx) }
    }
    Box(
        modifier = modifier
            .size(size)
            .shadow(shadowElevation, shape, clip = false)
            .clip(shape)
            .then(if (showRing) Modifier.border(2.dp, ringColor, shape) else Modifier.border(1.dp, NfdColors.edgeSoft, shape))
            .then(
                if (onClick != null || onLongClick != null) Modifier.combinedClickable(
                    onClick = { onClick?.invoke() },
                    onLongClick = { buzzLongPress(buzzCtx); onLongClick?.invoke() }
                ) else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        // v1.9.207: AndroidView hanya memasang drawable yang sudah
        // di-decode di IO (produceState di atas). Tidak ada decode di
        // factory/update — inilah yang bikin scroll avatar berat.
        val drawable = avatarDrawable
        if (uriString != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && drawable != null) {
            AndroidView(
                factory = { ctx ->
                    ImageView(ctx).apply {
                        scaleType = ImageView.ScaleType.CENTER_CROP
                    }
                },
                update = { view ->
                    val key = uriString to targetPx
                    if (view.tag != key) {
                        (view.drawable as? AnimatedImageDrawable)?.stop()
                        view.tag = key
                        view.setImageDrawable(drawable)
                        (drawable as? AnimatedImageDrawable)?.start()
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            // Tanpa foto: inisial nama di atas warna ring (gaya Baru 6).
            Box(
                modifier = Modifier.fillMaxSize().background(ringColor),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label.trim().take(2).uppercase(),
                    color = Color.White,
                    fontFamily = NeueEinstellung,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = (size.value * 0.38f).sp
                )
            }
        }
    }
}
