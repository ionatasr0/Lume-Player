package com.interbus.ondaplayer.ui

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import kotlinx.coroutines.Dispatchers
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** Capas: carrega do MediaStore (ou da tag embutida) e guarda em cache. */
object ArtCache {
    private val cache = object : LruCache<String, ImageBitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
    }
    private val missing = HashSet<String>()

    private fun key(albumId: Long, large: Boolean) = "$albumId:${if (large) "L" else "S"}"

    fun peek(albumId: Long, large: Boolean): ImageBitmap? = cache.get(key(albumId, large))

    /** Ajustes › Bateria e desempenho › Limpar cache. */
    fun clear() = cache.evictAll()

    /** Memória usada pelas capas, em bytes. */
    fun sizeBytes(): Int = cache.size()

    suspend fun load(context: Context, albumId: Long, trackId: Long, large: Boolean): ImageBitmap? {
        val k = key(albumId, large)
        cache.get(k)?.let { return it }
        synchronized(missing) { if (k in missing) return null }
        val px = if (large) 1024 else 320
        val bmp = withContext(Dispatchers.IO) { decode(context, albumId, trackId, px) }
        if (bmp == null) {
            synchronized(missing) { missing += k }
            return null
        }
        val img = bmp.asImageBitmap()
        cache.put(k, img)
        return img
    }

    private fun decode(context: Context, albumId: Long, trackId: Long, px: Int): Bitmap? {
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val albumUri = ContentUris.withAppendedId(MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI, albumId)
            runCatching { resolver.loadThumbnail(albumUri, Size(px, px), null) }.getOrNull()?.let { return it.software() }
            if (trackId > 0) {
                val trackUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, trackId)
                runCatching { resolver.loadThumbnail(trackUri, Size(px, px), null) }.getOrNull()?.let { return it.software() }
            }
        } else {
            runCatching {
                resolver.openInputStream(com.interbus.ondaplayer.data.albumArtUri(albumId))?.use { input ->
                    val bytes = input.readBytes()
                    decodeSampled(bytes, px)
                }
            }.getOrNull()?.let { return it }
        }
        if (trackId > 0) {
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(context, ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, trackId))
                r.embeddedPicture?.let { return decodeSampled(it, px) }
            } catch (_: Exception) {
            } finally {
                runCatching { r.release() }
            }
        }
        return null
    }

    private fun decodeSampled(bytes: ByteArray, px: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= px && bounds.outHeight / (sample * 2) >= px) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private fun Bitmap.software(): Bitmap =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && config == Bitmap.Config.HARDWARE) copy(Bitmap.Config.ARGB_8888, false) else this
}

@Composable
fun rememberArt(albumId: Long, trackId: Long = 0L, large: Boolean = false): ImageBitmap? {
    val context = LocalContext.current
    val art by produceState(ArtCache.peek(albumId, large), albumId, trackId, large) {
        value = ArtCache.load(context, albumId, trackId, large)
    }
    return art
}

/** Cores de reserva quando a música não tem capa — sempre as mesmas para o mesmo álbum. */
private val palettes = listOf(
    listOf(Color(0xFF5A2A1C), Color(0xFFF4B36A)),
    listOf(Color(0xFF13262A), Color(0xFF6FB3A8)),
    listOf(Color(0xFF1B1435), Color(0xFFE25C8B)),
    listOf(Color(0xFF1F2B14), Color(0xFFC9F27A)),
    listOf(Color(0xFF0F1630), Color(0xFF4A7BD8)),
    listOf(Color(0xFF2B0B10), Color(0xFFF06B5B)),
    listOf(Color(0xFF2A2420), Color(0xFFE8D9BC)),
)

fun placeholderBrush(seed: Long): Brush {
    val p = palettes[(abs(seed) % palettes.size).toInt()]
    return Brush.radialGradient(listOf(p[1].copy(alpha = 0.9f), p[0]), radius = 600f)
}

/** Capa quadrada (ou o placeholder com nota musical). */
@Composable
fun Cover(albumId: Long, modifier: Modifier, shape: Shape, trackId: Long = 0L, large: Boolean = false) {
    val art = rememberArt(albumId, trackId, large)
    // Capa que chega depois aparece com fade; a que já estava em cache entra direto.
    val shown by animateFloatAsState(if (art != null) 1f else 0f, tween(380), label = "coverIn")
    Box(modifier.clip(shape).background(placeholderBrush(albumId)), contentAlignment = Alignment.Center) {
        if (art != null) {
            Image(art, null, Modifier.fillMaxSize().graphicsLayer { alpha = shown }, contentScale = ContentScale.Crop, filterQuality = FilterQuality.Medium)
        } else {
            Icon(OndaIcons.Note, null, Modifier.size(28.dp), tint = Color.White.copy(alpha = 0.55f))
        }
    }
}

/** Fundo feito da própria capa, bem desfocado. */
@Composable
fun BlurredBackdrop(albumId: Long, trackId: Long, modifier: Modifier = Modifier, radius: Dp = 90.dp, alpha: Float = 0.9f) {
    val art = rememberArt(albumId, trackId, large = false)
    val shown by animateFloatAsState(if (art != null) 1f else 0f, tween(700), label = "backdropIn")
    Box(modifier.clipToBounds().background(placeholderBrush(albumId))) {
        if (art != null) {
            // Modo leve: a capa reduzida a 10×10 e esticada dá o mesmo efeito sem o custo do desfoque.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !OndaLook.light) {
                Image(
                    art, null,
                    Modifier.fillMaxSize()
                        .graphicsLayer { scaleX = 1.35f; scaleY = 1.35f; this.alpha = alpha * shown }
                        .blur(radius * OndaLook.blur.factor, BlurredEdgeTreatment.Rectangle),
                    contentScale = ContentScale.Crop,
                )
            } else {
                val tiny = remember(art) {
                    Bitmap.createScaledBitmap(art.asAndroidBitmap(), 10, 10, true).asImageBitmap()
                }
                Image(
                    tiny, null,
                    Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha * shown },
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.High,
                )
            }
        }
    }
}

/** A capa ocupando a largura toda e se dissolvendo para baixo — usada no álbum e no player. */
@Composable
fun FadingCover(albumId: Long, trackId: Long, modifier: Modifier) {
    val art = rememberArt(albumId, trackId, large = true)
    val shown by animateFloatAsState(if (art != null) 1f else 0f, tween(520), label = "heroIn")
    Box(
        modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(
                    Brush.verticalGradient(0f to Color.Black, 0.55f to Color.Black, 1f to Color.Transparent),
                    blendMode = BlendMode.DstIn,
                )
            }
            .background(placeholderBrush(albumId)),
        contentAlignment = Alignment.Center,
    ) {
        if (art != null) {
            Image(
                art, null,
                Modifier.fillMaxSize().graphicsLayer {
                    alpha = shown
                    val s = 1.05f - 0.05f * shown
                    scaleX = s; scaleY = s
                },
                contentScale = ContentScale.Crop, filterQuality = FilterQuality.High,
            )
        } else {
            Icon(OndaIcons.Note, null, Modifier.size(64.dp), tint = Color.White.copy(alpha = 0.45f))
        }
    }
}
