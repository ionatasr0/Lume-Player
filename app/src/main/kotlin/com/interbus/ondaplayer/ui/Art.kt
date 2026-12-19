package com.interbus.ondaplayer.ui

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import androidx.core.graphics.scale
import java.io.File
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.interbus.ondaplayer.playback.Playback
import androidx.compose.material3.Icon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.updateTransition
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
        "local:${if (trackId > 0) "track:$trackId" else "album:$albumId"}:$large"

    fun peek(albumId: Long, large: Boolean, trackId: Long = 0L): ImageBitmap? =
        cache.get(key(albumId, trackId, large))

    /**
     * Muda quando capas são esquecidas (limpar cache, capa editada): as capas na tela leem de novo
     * do cache, e a que mudou carrega a imagem nova em vez de ficar com a antiga.
     */
    var version by androidx.compose.runtime.mutableIntStateOf(0)
        private set

    /** Ajustes › Bateria e desempenho › Limpar cache. */
    fun clear() {
        synchronized(cacheLock) {
            generation++
            cache.evictAll()
            missing.evictAll()
            folderPicks.evictAll()
        }
        version++
    }

    /**
     * Esquece a capa de uma faixa (depois de editar a capa ou apagar o arquivo): miniatura, capa
     * grande, fundo desfocado e os mosaicos que a usavam.
     */
    fun forget(trackId: Long) {
        synchronized(cacheLock) {
            generation++
            val id = trackId.toString()
            cache.snapshot().keys.filter { k ->
                k.startsWith("local:track:$id:") || k.startsWith("blur:$id:") ||
                    (k.startsWith("mosaic:") && k.removePrefix("mosaic:").substringBeforeLast(':').split(',').contains(id))
            }.forEach { cache.remove(it) }
            missing.snapshot().keys.filter { it.startsWith("local:track:$id:") }.forEach { missing.remove(it) }
            folderPicks.evictAll()
        }
        version++
    }

    /** Pasta → imagem escolhida como capa ("" = nenhuma). Evita listar a pasta inteira a cada faixa. */
    private val folderPicks = LruCache<String, String>(256)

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

    /**
     * A capa é sempre a da própria faixa. O Android junta no mesmo "álbum" os arquivos sem essa tag
     * que estão na mesma pasta, então buscar por albumId repetiria a capa de um em todos.
     */
    private fun decode(context: Context, albumId: Long, trackId: Long, px: Int): Bitmap? {
        val resolver = context.contentResolver
        if (trackId <= 0) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
            val albumUri = ContentUris.withAppendedId(MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI, albumId)
            return runCatching { resolver.loadThumbnail(albumUri, Size(px, px), null).software() }.getOrNull()
        }
        val trackUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, trackId)
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(context, trackUri)
            r.embeddedPicture?.let { bytes -> decodeSampled(bytes, px)?.let { return it } }
        } catch (_: Exception) {
        } finally {
            runCatching { r.release() }
        }
        // Sem capa dentro do arquivo: procura a imagem na pasta da faixa.
        folderCover(resolver, trackUri, px)?.let { return it }
        // Por último, o sistema ainda pode achar alguma coisa.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return runCatching { resolver.loadThumbnail(trackUri, Size(px, px), null).software() }.getOrNull()
        }
        return null
    }

    /**
     * cover/folder/front/album em jpg ou png ao lado da música. Sem um desses nomes, vale a única
     * imagem da pasta (menos em Download, Music e na raiz, onde ela pode ser qualquer coisa).
     * No Android 13+ isso precisa da permissão de fotos.
     */
    private fun folderCover(resolver: ContentResolver, trackUri: Uri, px: Int): Bitmap? = runCatching {
        val path = resolver.query(trackUri, arrayOf(MediaStore.Audio.Media.DATA), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: return@runCatching null
        val folder = File(path).parentFile ?: return@runCatching null
        val picked = folderPicks.get(folder.path) ?: pickFolderImage(folder).also { folderPicks.put(folder.path, it) }
        if (picked.isEmpty()) return@runCatching null
        val chosen = File(picked)
        chosen.takeIf { it.length() <= 20L * 1024 * 1024 }?.let { decodeSampled(it.readBytes(), px) }
    }.getOrNull()

    /** Caminho da imagem que vale como capa da pasta, ou "" se não houver. */
    private fun pickFolderImage(folder: File): String {
        val images = folder.listFiles { f ->
            f.isFile && f.extension.lowercase() in setOf("jpg", "jpeg", "png")
        } ?: return ""
        val generic = folder.name.lowercase() in setOf("0", "download", "downloads", "music")
        val chosen = listOf("cover", "folder", "front", "album")
            .firstNotNullOfOrNull { name -> images.find { it.nameWithoutExtension.equals(name, ignoreCase = true) } }
            ?: images.singleOrNull()?.takeUnless { generic }
        return chosen?.path.orEmpty()
    }

    /**
     * Mosaico 2×2 com as quatro primeiras capas diferentes entre [trackIds] (olha no máximo 24).
     * Com menos de quatro, devolve a primeira capa encontrada.
     */
    suspend fun mosaic(context: Context, trackIds: List<Long>, large: Boolean): ImageBitmap? {
        val cacheKey = "mosaic:${trackIds.take(24).joinToString(",")}:$large"
        cache.get(cacheKey)?.let { return it }
        val started = synchronized(cacheLock) { generation }
        val covers = ArrayList<Bitmap>(4)
        for (id in trackIds.take(24)) {
            val art = load(context, 0L, id, large = false)?.asAndroidBitmap() ?: continue
            if (covers.none { it.sameAs(art) }) covers += art
            if (covers.size == 4) break
        }
        if (covers.size < 4) {
            val first = trackIds.take(24).firstOrNull { peek(0L, false, it) != null } ?: return null
            return load(context, 0L, first, large)
        }
        return withContext(imageIo) {
            val half = if (large) 512 else 160
            val out = Bitmap.createBitmap(half * 2, half * 2, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            covers.forEachIndexed { i, b ->
                val side = minOf(b.width, b.height)
                val x = (b.width - side) / 2
                val y = (b.height - side) / 2
                val left = (i % 2) * half
                val top = (i / 2) * half
                canvas.drawBitmap(b, Rect(x, y, x + side, y + side), Rect(left, top, left + half, top + half), paint)
            }
            out.asImageBitmap().also { image ->
                synchronized(cacheLock) { if (started == generation) cache.put(cacheKey, image) }
            }
        }
    }

    /**
     * Decodifica já perto do tamanho pedido e encolhe o resto: uma capa de 3000 px vira 1024
     * (ou 320 nas listas) em vez de 1500 — menos memória, menos tempo de envio para a GPU.
     */
    private fun decodeSampled(bytes: ByteArray, px: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= px && bounds.outHeight / (sample * 2) >= px) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        return decoded.fitInside(px).also { it.prepareToDraw() }
    }

    /** Encolhe para o lado menor ficar em [px] (só quando passa bem disso). */
    private fun Bitmap.fitInside(px: Int): Bitmap {
        val side = minOf(width, height)
        if (side <= px * 5 / 4) return this
        val k = px.toFloat() / side
        val scaled = scale((width * k).toInt().coerceAtLeast(1), (height * k).toInt().coerceAtLeast(1), filter = true)
        if (scaled !== this) recycle()
        return scaled
    }

    /**
     * Fundo desfocado pronto: a capa pequena encolhida para ~96 px e borrada na CPU (três passadas
     * de caixa ≈ gaussiano). Desenhar isso esticado custa quase nada, ao contrário do blur da GPU,
     * que refaz o desfoque da tela inteira a cada quadro (ao abrir o player, arrastar, rolar).
     * [sigma] é a força do desfoque em fração da largura da imagem.
     */
    suspend fun blurred(context: Context, albumId: Long, trackId: Long, sigma: Float): ImageBitmap? {
        if (albumId <= 0 && trackId <= 0) return null
        val level = (sigma * 1000).toInt()
        val cacheKey = "blur:${if (trackId > 0) trackId else "a$albumId"}:$level"
        cache.get(cacheKey)?.let { return it }
        val base = load(context, albumId, trackId, large = false) ?: return null
        val started = synchronized(cacheLock) { generation }
        return withContext(imageIo) {
            val image = boxBlur(base.asAndroidBitmap(), sigma).asImageBitmap()
            synchronized(cacheLock) { if (started == generation) cache.put(cacheKey, image) }
            image
        }
    }

    fun peekBlurred(albumId: Long, trackId: Long, sigma: Float): ImageBitmap? =
        cache.get("blur:${if (trackId > 0) trackId else "a$albumId"}:${(sigma * 1000).toInt()}")

    private fun boxBlur(src: Bitmap, sigma: Float): Bitmap {
        val target = 96
        val k = target.toFloat() / maxOf(src.width, src.height)
        val w = (src.width * k).toInt().coerceAtLeast(8)
        val h = (src.height * k).toInt().coerceAtLeast(8)
        val small = src.software().scale(w, h, filter = true)
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        if (small !== src) small.recycle()
        // Três caixas seguidas com desvio σ/√3 cada dão um desfoque quase gaussiano de desvio σ.
        val s = sigma * maxOf(w, h) / kotlin.math.sqrt(3f)
        val r = ((kotlin.math.sqrt(12f * s * s + 1f) - 1f) / 2f).toInt().coerceIn(1, 24)
        val tmp = IntArray(w * h)
        repeat(3) {
            boxPass(px, tmp, w, h, r, horizontal = true)
            boxPass(tmp, px, w, h, r, horizontal = false)
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888).also { it.prepareToDraw() }
    }

    /** Média móvel de largura 2r+1 numa direção, com a borda repetida. */
    private fun boxPass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val lines = if (horizontal) h else w
        val len = if (horizontal) w else h
        val step = if (horizontal) 1 else w
        val div = 2 * r + 1
        for (line in 0 until lines) {
            val start = if (horizontal) line * w else line
            var a = 0; var rr = 0; var g = 0; var b = 0
            for (i in -r..r) {
                val c = src[start + i.coerceIn(0, len - 1) * step]
                a += c ushr 24; rr += (c shr 16) and 0xFF; g += (c shr 8) and 0xFF; b += c and 0xFF
            }
            for (i in 0 until len) {
                dst[start + i * step] = ((a / div) shl 24) or ((rr / div) shl 16) or ((g / div) shl 8) or (b / div)
                val out = src[start + (i - r).coerceIn(0, len - 1) * step]
                val inn = src[start + (i + r + 1).coerceIn(0, len - 1) * step]
                a += (inn ushr 24) - (out ushr 24)
                rr += ((inn shr 16) and 0xFF) - ((out shr 16) and 0xFF)
                g += ((inn shr 8) and 0xFF) - ((out shr 8) and 0xFF)
                b += (inn and 0xFF) - (out and 0xFF)
            }
        }
    }

    private fun Bitmap.software(): Bitmap =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && config == Bitmap.Config.HARDWARE) copy(Bitmap.Config.ARGB_8888, false) else this
}

@Composable
fun rememberArt(albumId: Long, trackId: Long = 0L, large: Boolean = false): ImageBitmap? {
    val context = LocalContext.current
    return key(albumId, trackId, large, ArtCache.version) {
        produceState(ArtCache.peek(albumId, large, trackId)) {
            if (value == null) value = ArtCache.load(context, albumId, trackId, large)
        }.value
    }
}

@Composable
private fun rememberMosaic(trackIds: List<Long>, large: Boolean): ImageBitmap? {
    val context = LocalContext.current
    return key(trackIds, large, ArtCache.version) {
        produceState<ImageBitmap?>(null) {
            if (trackIds.isNotEmpty()) value = ArtCache.mosaic(context, trackIds, large)
        }.value
    }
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
    val (dark, light) = palettes[abs(seed % palettes.size).toInt()]
    return Brush.radialGradient(listOf(light.copy(alpha = 0.9f), dark), radius = 600f)
}

@Composable
private fun rememberPlaceholder(seed: Long): Brush = remember(seed) { placeholderBrush(seed) }

/**
 * Capa quadrada (ou o placeholder com nota musical). Com [fit], a imagem aparece inteira, sem
 * cortes: uma capa que não é quadrada sobra com o fundo de trás aparecendo nas bordas.
 */
@Composable
fun Cover(albumId: Long, modifier: Modifier, shape: Shape, trackId: Long = 0L, large: Boolean = false, fit: Boolean = false, mosaic: List<Long> = emptyList()) {
    val art = if (mosaic.isEmpty()) rememberArt(albumId, trackId, large) else rememberMosaic(mosaic, large)
    // Capa que chega depois aparece com fade; a que já estava em cache entra direto.
    val shown by animateFloatAsState(if (art != null) 1f else 0f, tween(380), label = "coverIn")
    val bg = if (fit && art != null) Modifier else Modifier.background(rememberPlaceholder(albumId))
    Box(modifier.clip(shape).then(bg), contentAlignment = Alignment.Center) {
        if (art != null) {
            Image(art, null, Modifier.fillMaxSize().graphicsLayer {
                compositingStrategy = CompositingStrategy.ModulateAlpha
                alpha = shown
            }, contentScale = if (fit) ContentScale.Fit else ContentScale.Crop, filterQuality = FilterQuality.Medium)
        } else if (albumId == 0L && trackId == 0L && Playback.now?.isRadio == true) {
            // Rádio ao vivo não tem capa: o ícone de rádio ocupa o lugar dela.
            Icon(OndaIcons.Radio, null, Modifier.fillMaxSize(0.42f), tint = Color.White.copy(alpha = 0.7f))
        } else {
            Icon(OndaIcons.Note, null, Modifier.size(28.dp), tint = Color.White.copy(alpha = 0.55f))
        }
    }
}

/** Cada faixa tem a sua capa, então a troca de música sempre faz o crossfade. */
@OptIn(androidx.compose.animation.ExperimentalAnimationApi::class)
@Composable
internal fun ArtworkCrossfade(
    albumId: Long,
    trackId: Long,
    duration: Int,
    label: String,
    large: Boolean = false,
    content: @Composable (Pair<Long, Long>) -> Unit,
) {
    val transition = updateTransition(albumId to trackId, label)
    transition.Crossfade(animationSpec = tween(duration), content = content)
}

/**
 * Força do desfoque em fração da largura da capa, equivalente ao blur de [radius] da GPU numa
 * tela em pé (a capa cobre a altura e ainda cresce 35%).
 */
internal fun backdropSigma(radius: Dp): Float = 0.057f * (radius.value / 90f) * OndaLook.blur.factor

/** Fundo feito da própria capa, bem desfocado. */
@Composable
fun BlurredBackdrop(albumId: Long, trackId: Long, modifier: Modifier = Modifier, radius: Dp = 90.dp, alpha: Float = 0.9f) {
    val light = OndaLook.light
    val sigma = backdropSigma(radius)
    val context = LocalContext.current
    // Sem blur (Ajustes › Aparência) a capa aparece só ampliada; com blur, a versão já borrada.
    val art = if (light || sigma <= 0f) rememberArt(albumId, trackId, large = false)
    else key(albumId, trackId, sigma, ArtCache.version) {
        produceState(ArtCache.peekBlurred(albumId, trackId, sigma)) {
            if (value == null) value = ArtCache.blurred(context, albumId, trackId, sigma)
        }.value
    }
    val shown by animateFloatAsState(if (art != null) 1f else 0f, tween(700), label = "backdropIn")
    Box(modifier.clipToBounds().background(rememberPlaceholder(albumId))) {
        if (art != null) {
            if (!light) {
                Image(
                    art, null,
                    Modifier.fillMaxSize().graphicsLayer { scaleX = 1.35f; scaleY = 1.35f; this.alpha = alpha * shown },
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.Low,
                )
            } else {
                // Modo leve: a capa reduzida a 10×10 e esticada.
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
/** [fadeFrom]: até onde a capa fica inteira antes de começar a se dissolver no fundo. */
fun FadingCover(albumId: Long, trackId: Long, modifier: Modifier, fadeFrom: Float = 0.55f, mosaic: List<Long> = emptyList()) {
    val art = if (mosaic.isEmpty()) rememberArt(albumId, trackId, large = true) else rememberMosaic(mosaic, large = true)
    val shown by animateFloatAsState(if (art != null) 1f else 0f, tween(520), label = "heroIn")
    Box(
        modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithCache {
                val fade = Brush.verticalGradient(0f to Color.Black, fadeFrom to Color.Black, 1f to Color.Transparent)
                onDrawWithContent {
                    drawContent()
                    drawRect(fade, blendMode = BlendMode.DstIn)
                }
            }
            .background(rememberPlaceholder(albumId)),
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
