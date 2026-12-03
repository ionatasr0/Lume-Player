package com.interbus.ondaplayer.ui

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** Capas: carrega do MediaStore (ou da tag embutida) e guarda em cache. */
object ArtCache {
    private val cache = object : LruCache<String, ImageBitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
    }
    private val missing = LruCache<String, Long>(512)
    private val loadLocks = Array(64) { Mutex() }
    private val imageIo = Dispatchers.IO.limitedParallelism(4)
    private val cacheLock = Any()
    private var generation = 0L

    private fun key(albumId: Long, trackId: Long, large: Boolean) =
        "local:${if (albumId > 0) "album:$albumId" else "track:$trackId"}:$large"

    fun peek(albumId: Long, large: Boolean, trackId: Long = 0L): ImageBitmap? =
        cache.get(key(albumId, trackId, large))

    /** Ajustes › Bateria e desempenho › Limpar cache. */
    fun clear() = synchronized(cacheLock) {
        generation++
        cache.evictAll()
        missing.evictAll()
    }

    /** Memória usada pelas capas, em bytes. */
    fun sizeBytes(): Int = cache.size()

    suspend fun load(context: Context, albumId: Long, trackId: Long, large: Boolean): ImageBitmap? {
        if (albumId <= 0 && trackId <= 0) return null
        val cacheKey = key(albumId, trackId, large)
        val px = if (large) 1024 else 320
        return loadArt(cacheKey, "$cacheKey:$trackId", cacheKey, retryAfterMs = 60_000) {
            decode(context, albumId, trackId, px)
        }
    }

    private suspend fun loadArt(
        cacheKey: String,
        failureKey: String,
        lockKey: String,
        retryAfterMs: Long,
        decode: () -> Bitmap?,
    ): ImageBitmap? {
        cache.get(cacheKey)?.let { return it }
        val lock = loadLocks[(lockKey.hashCode() and Int.MAX_VALUE) % loadLocks.size]
        return lock.withLock {
            cache.get(cacheKey)?.let { return@withLock it }
            if ((missing.get(failureKey) ?: 0L) > SystemClock.elapsedRealtime()) return@withLock null
            val started = synchronized(cacheLock) { generation }
            // O cache recebe o resultado antes de voltarmos à tela, inclusive se o item saiu da lista.
            withContext(imageIo) {
                val image = decode()?.asImageBitmap()
                synchronized(cacheLock) {
                    if (started == generation) {
                        if (image != null) cache.put(cacheKey, image)
                        else missing.put(failureKey, SystemClock.elapsedRealtime() + retryAfterMs)
                    }
                }
                image
            }
        }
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

    // ── Capas online: memória + disco (cacheDir/online_art), nunca baixadas duas vezes ──

    private fun urlKey(url: String, large: Boolean) = "url:$large:$url"

    fun peekUrl(url: String, large: Boolean): ImageBitmap? = cache.get(urlKey(url, large))

    suspend fun loadUrl(context: Context, url: String, large: Boolean): ImageBitmap? {
        val cacheKey = urlKey(url, large)
        val px = if (large) 1024 else 320
        // O arquivo em disco é compartilhado entre a miniatura e a capa grande.
        return loadArt(cacheKey, url, url, retryAfterMs = 10_000) {
            fetchUrl(context, url, px)
        }
    }

    private fun diskFile(context: Context, url: String): java.io.File {
        val dir = java.io.File(context.cacheDir, "online_art").apply { mkdirs() }
        val digest = java.security.MessageDigest.getInstance("SHA-1").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }
        return java.io.File(dir, digest)
    }

    private fun fetchUrl(context: Context, url: String, px: Int): Bitmap? {
        val file = diskFile(context, url)
        val cached = runCatching { file.takeIf { it.length() > 0 }?.readBytes() }.getOrNull()
        if (cached != null) {
            decodeSampled(cached, px)?.let { return it }
            file.delete()
        }
        val bytes = runCatching {
            val connection = java.net.URL(url).openConnection() as java.net.HttpURLConnection
            connection.connectTimeout = 8000
            connection.readTimeout = 10000
            connection.instanceFollowRedirects = true
            try {
                if (connection.responseCode !in 200..299) return null
                connection.inputStream.use { it.readBytes() }
            } finally {
                connection.disconnect()
            }
        }.getOrNull() ?: return null
        val image = decodeSampled(bytes, px) ?: return null
        runCatching {
            val tmp = java.io.File(file.parentFile, file.name + ".tmp")
            tmp.writeBytes(bytes)
            tmp.renameTo(file)
        }
        return image
    }

    /** Apaga as capas online guardadas em disco (ajustes / liberar espaço). */
    fun clearOnlineDisk(context: Context) {
        runCatching { java.io.File(context.cacheDir, "online_art").deleteRecursively() }
    }
}

@Composable
fun rememberArt(albumId: Long, trackId: Long = 0L, large: Boolean = false, artUrl: String? = null): ImageBitmap? {
    val context = LocalContext.current
    return key(albumId, trackId, large, artUrl) {
        produceState(if (artUrl != null) ArtCache.peekUrl(artUrl, large) else ArtCache.peek(albumId, large, trackId)) {
            if (value == null) {
                value = if (artUrl != null) ArtCache.loadUrl(context, artUrl, large)
                else ArtCache.load(context, albumId, trackId, large)
            }
        }.value
    }
}

/** Semente das cores de reserva: o álbum local ou, para a capa online, a própria URL. */
private fun seedOf(albumId: Long, artUrl: String?): Long = if (artUrl != null && albumId == 0L) artUrl.hashCode().toLong() else albumId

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
    val (dark, light) = palettes[abs(seed % palettes.size).toInt()]
    return Brush.radialGradient(listOf(light.copy(alpha = 0.9f), dark), radius = 600f)
}

@Composable
private fun rememberPlaceholder(seed: Long): Brush = remember(seed) { placeholderBrush(seed) }

/** Capa quadrada (ou o placeholder com nota musical). */
@Composable
fun Cover(albumId: Long, modifier: Modifier, shape: Shape, trackId: Long = 0L, large: Boolean = false, artUrl: String? = null) {
    val art = rememberArt(albumId, trackId, large, artUrl)
    // Capa que chega depois aparece com fade; a que já estava em cache entra direto.
    val shown by animateFloatAsState(if (art != null) 1f else 0f, tween(380), label = "coverIn")
    Box(modifier.clip(shape).background(rememberPlaceholder(seedOf(albumId, artUrl))), contentAlignment = Alignment.Center) {
        if (art != null) {
            Image(art, null, Modifier.fillMaxSize().graphicsLayer {
                compositingStrategy = CompositingStrategy.ModulateAlpha
                alpha = shown
            }, contentScale = ContentScale.Crop, filterQuality = FilterQuality.Medium)
        } else {
            Icon(OndaIcons.Note, null, Modifier.size(28.dp), tint = Color.White.copy(alpha = 0.55f))
        }
    }
}

/** Fundo feito da própria capa, bem desfocado. */
@Composable
fun BlurredBackdrop(albumId: Long, trackId: Long, modifier: Modifier = Modifier, radius: Dp = 90.dp, alpha: Float = 0.9f, artUrl: String? = null) {
    val art = rememberArt(albumId, trackId, large = false, artUrl = artUrl)
    val shown by animateFloatAsState(if (art != null) 1f else 0f, tween(700), label = "backdropIn")
    Box(modifier.clipToBounds().background(rememberPlaceholder(seedOf(albumId, artUrl)))) {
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
fun FadingCover(albumId: Long, trackId: Long, modifier: Modifier, artUrl: String? = null) {
    val art = rememberArt(albumId, trackId, large = true, artUrl = artUrl)
    val shown by animateFloatAsState(if (art != null) 1f else 0f, tween(520), label = "heroIn")
    Box(
        modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithCache {
                val fade = Brush.verticalGradient(0f to Color.Black, 0.55f to Color.Black, 1f to Color.Transparent)
                onDrawWithContent {
                    drawContent()
                    drawRect(fade, blendMode = BlendMode.DstIn)
                }
            }
            .background(rememberPlaceholder(seedOf(albumId, artUrl))),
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

// ── Atalhos com CoverRef: a mesma capa para música local e online ──

@Composable
fun Cover(ref: com.interbus.ondaplayer.playback.CoverRef, modifier: Modifier, shape: Shape, large: Boolean = false) =
    Cover(ref.albumId, modifier, shape, ref.trackId, large, ref.artUrl)

@Composable
fun BlurredBackdrop(ref: com.interbus.ondaplayer.playback.CoverRef, modifier: Modifier = Modifier, radius: Dp = 90.dp, alpha: Float = 0.9f) =
    BlurredBackdrop(ref.albumId, ref.trackId, modifier, radius, alpha, ref.artUrl)

@Composable
fun FadingCover(ref: com.interbus.ondaplayer.playback.CoverRef, modifier: Modifier) =
    FadingCover(ref.albumId, ref.trackId, modifier, ref.artUrl)
