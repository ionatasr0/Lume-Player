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
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.material3.Icon
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.core.tween
import kotlinx.coroutines.withContext
import kotlinx.coroutines.asCoroutineDispatcher
import android.os.Process
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

/** Capas: carrega do MediaStore (ou da tag embutida) e guarda em cache (memória e disco). */
object ArtCache {
    // Cabem umas 400 miniaturas (RGB_565): voltar do fim da lista ao começo não decodifica tudo de novo.
    private val cache = object : LruCache<String, ImageBitmap>(96 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.asAndroidBitmap().allocationByteCount
    }
    /**
     * Capas grandes (até 4 MB cada) num cache só delas: a do player, a vizinha e pouca coisa mais.
     * Antes elas dividiam espaço com as miniaturas e cada troca de música expulsava umas dez da lista.
     */
    private val largeCache = object : LruCache<String, ImageBitmap>(20 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.asAndroidBitmap().allocationByteCount
    }
    private fun cacheFor(key: String) = if (key.endsWith(":true")) largeCache else cache
    private val missing = LruCache<String, Long>(512)
    private val loadLocks = Array(64) { Mutex() }

    /**
     * Três threads com prioridade um pouco abaixo da normal: decodificar capas não disputa CPU com a
     * rolagem. Em aparelho fraco (4 GB, núcleos pequenos) quatro decodes em prioridade normal
     * seguravam a thread da interface e a lista engasgava.
     */
    private val imageIo = Executors.newFixedThreadPool(3) { task ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND + Process.THREAD_PRIORITY_MORE_FAVORABLE)
            task.run()
        }, "onda-capas").apply { isDaemon = true }
    }.asCoroutineDispatcher()
    private val cacheLock = Any()
    private var generation = 0L

    private fun key(albumId: Long, trackId: Long, large: Boolean) =
        "local:${if (trackId > 0) "track:$trackId" else "album:$albumId"}:$large"

    fun peek(albumId: Long, large: Boolean, trackId: Long = 0L): ImageBitmap? =
        key(albumId, trackId, large).let { cacheFor(it).get(it) }

    fun peekMosaic(trackIds: List<Long>, large: Boolean): ImageBitmap? = mosaicKey(trackIds, large).let { cacheFor(it).get(it) }

    private fun mosaicKey(trackIds: List<Long>, large: Boolean) = "mosaic:${trackIds.take(24).joinToString(",")}:$large"

    /**
     * Muda quando capas são esquecidas (limpar cache, capa editada): as capas na tela leem de novo
     * do cache, e a que mudou carrega a imagem nova em vez de ficar com a antiga.
     */
    var version by androidx.compose.runtime.mutableIntStateOf(0)
        private set

    /** App fora da tela: fica só com as capas usadas por último. */
    fun trim() = synchronized(cacheLock) {
        // Umas 250 miniaturas: voltar ao app não pode recarregar a tela inteira.
        cache.trimToSize(48 * 1024 * 1024)
        largeCache.trimToSize(5 * 1024 * 1024)
        folderBitmaps.evictAll()
    }

    /** Ajustes › Bateria e desempenho › Limpar cache. */
    fun clear() {
        synchronized(cacheLock) {
            generation++
            cache.evictAll()
            largeCache.evictAll()
            missing.evictAll()
            folderPicks.evictAll()
            folderBitmaps.evictAll()
        }
        // Apagar milhares de arquivos não pode acontecer na thread da interface.
        kotlin.concurrent.thread(name = "onda-capas-limpar") { DiskThumbs.clear() }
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
            for (c in listOf(cache, largeCache)) c.snapshot().keys.filter { k ->
                k.startsWith("local:track:$id:") || k.startsWith("blur:$id:") ||
                    (k.startsWith("mosaic:") && k.removePrefix("mosaic:").substringBeforeLast(':').split(',').contains(id))
            }.forEach { c.remove(it) }
            missing.snapshot().keys.filter { it.startsWith("local:track:$id:") }.forEach { missing.remove(it) }
            folderPicks.evictAll()
            folderBitmaps.evictAll()
        }
        DiskThumbs.forget(trackId)
        version++
    }

    /** Pasta → imagem escolhida como capa ("" = nenhuma). Evita listar a pasta inteira a cada faixa. */
    private val folderPicks = LruCache<String, String>(256)

    /**
     * Pasta + tamanho → capa da pasta já decodificada. Todas as faixas da pasta que usam essa imagem
     * dividem o mesmo bitmap: antes o PNG era lido e decodificado inteiro uma vez por faixa.
     */
    private val folderBitmaps = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val folderLocks = Array(16) { Any() }

    /** Memória usada pelas capas, em bytes. */
    fun sizeBytes(): Int = cache.size() + largeCache.size()

    suspend fun load(context: Context, albumId: Long, trackId: Long, large: Boolean): ImageBitmap? {
        if (albumId <= 0 && trackId <= 0) return null
        val cacheKey = key(albumId, trackId, large)
        val px = if (large) 1024 else THUMB_PX
        DiskThumbs.attach(context)
        // Só as miniaturas vão para o disco; a capa grande do player é uma por vez e se decodifica na hora.
        return loadArt(cacheKey, "$cacheKey:$trackId", cacheKey, retryAfterMs = 60_000) {
            decode(context, albumId, trackId, px, useDisk = !large)
        }
    }

    private suspend fun loadArt(
        cacheKey: String,
        failureKey: String,
        lockKey: String,
        retryAfterMs: Long,
        decode: () -> Bitmap?,
    ): ImageBitmap? {
        val store = cacheFor(cacheKey)
        store.get(cacheKey)?.let { return it }
        val lock = loadLocks[(lockKey.hashCode() and Int.MAX_VALUE) % loadLocks.size]
        return lock.withLock {
            store.get(cacheKey)?.let { return@withLock it }
            if ((missing.get(failureKey) ?: 0L) > SystemClock.elapsedRealtime()) return@withLock null
            val started = synchronized(cacheLock) { generation }
            // O cache recebe o resultado antes de voltarmos à tela, inclusive se o item saiu da lista.
            withContext(imageIo) {
                val image = decode()?.asImageBitmap()
                synchronized(cacheLock) {
                    if (started == generation) {
                        if (image != null) store.put(cacheKey, image)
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
    private fun decode(context: Context, albumId: Long, trackId: Long, px: Int, useDisk: Boolean): Bitmap? {
        if (trackId <= 0) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
            val albumUri = ContentUris.withAppendedId(MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI, albumId)
            return runCatching { context.contentResolver.loadThumbnail(albumUri, Size(px, px), null).software() }.getOrNull()
        }
        // Já extraída antes? Ler uma miniatura pequena do disco é bem mais barato que abrir o áudio.
        if (useDisk) DiskThumbs.read(trackId, px)?.let { return it }
        val art = decodeFromSource(context, trackId, px) ?: return null
        if (!useDisk) return art
        DiskThumbs.write(trackId, px, art)
        // Igual à que volta do disco: metade da memória e metade do envio para a GPU.
        return art.copy(Bitmap.Config.RGB_565, false)?.also { it.prepareToDraw() } ?: art
    }

    /** Uma thread só, na prioridade mais baixa: prepara capas enquanto o aparelho está folgado. */
    private val warmIo = Executors.newSingleThreadExecutor { task ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_LOWEST)
            task.run()
        }, "onda-capas-preparo").apply { isDaemon = true }
    }.asCoroutineDispatcher()

    /**
     * Deixa em disco a miniatura de cada faixa que ainda não tem. Abrir o áudio para tirar a capa é a
     * parte cara, e fazer isso no meio da rolagem travava a lista. Roda uma vez por faixa.
     */
    suspend fun warm(context: Context, trackIds: List<Long>) = withContext(warmIo) {
        DiskThumbs.attach(context)
        for (id in trackIds) {
            if (DiskThumbs.known(id, THUMB_PX)) continue
            val started = synchronized(cacheLock) { generation }
            val art = decodeFromSource(context, id, THUMB_PX)
            // Limparam o cache ou trocaram uma capa no meio: esta pode ser a antiga.
            if (started != synchronized(cacheLock) { generation }) continue
            if (art != null) DiskThumbs.write(id, THUMB_PX, art) else DiskThumbs.markEmpty(id, THUMB_PX)
            kotlinx.coroutines.delay(15)
        }
    }

    private const val THUMB_PX = 320

    /**
     * Biblioteca que cabe na memória (até umas 400 faixas): as miniaturas já ficam prontas, e rolar não
     * lê mais nada do disco. Maior que isso, fica como antes, carregando conforme aparece.
     */
    suspend fun preload(context: Context, trackIds: List<Long>) {
        if (trackIds.size > 400) return
        withContext(warmIo) {
            DiskThumbs.attach(context)
            for (id in trackIds) {
                val cacheKey = key(0L, id, false)
                if (cache.get(cacheKey) != null) continue
                val started = synchronized(cacheLock) { generation }
                val image = DiskThumbs.read(id, THUMB_PX)?.asImageBitmap() ?: continue
                synchronized(cacheLock) { if (started == generation && cache.get(cacheKey) == null) cache.put(cacheKey, image) }
                kotlinx.coroutines.yield()
            }
        }
    }

    /** Foto escolhida para uma playlist, reduzida e guardada: antes era lida inteira a cada aparição. */
    suspend fun file(path: String): ImageBitmap? = withContext(imageIo) {
        val f = File(path)
        val cacheKey = "file:$path:${f.lastModified()}:true"
        largeCache.get(cacheKey) ?: runCatching { decodeSampledFile(f, 640)?.asImageBitmap() }.getOrNull()
            ?.also { largeCache.put(cacheKey, it) }
    }

    /** Capa da faixa direto da fonte: tag embutida, imagem da pasta ou o sistema. */
    private fun decodeFromSource(context: Context, trackId: Long, px: Int): Bitmap? {
        val resolver = context.contentResolver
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
        val key = "${folder.path}:$px"
        folderBitmaps.get(key)?.let { return@runCatching it }
        // Faixas da mesma pasta chegam juntas: só a primeira decodifica a imagem, as outras esperam e reaproveitam.
        synchronized(folderLocks[(key.hashCode() and Int.MAX_VALUE) % folderLocks.size]) {
            folderBitmaps.get(key)?.let { return@runCatching it }
            val picked = folderPicks.get(folder.path) ?: pickFolderImage(folder).also { folderPicks.put(folder.path, it) }
            if (picked.isEmpty()) return@runCatching null
            val chosen = File(picked)
            if (chosen.length() > 20L * 1024 * 1024) return@runCatching null
            decodeSampledFile(chosen, px)?.also { folderBitmaps.put(key, it) }
        }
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
        val cacheKey = mosaicKey(trackIds, large)
        cacheFor(cacheKey).get(cacheKey)?.let { return it }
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
                synchronized(cacheLock) { if (started == generation) cacheFor(cacheKey).put(cacheKey, image) }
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
        val sample = sampleSize(bounds.outWidth, bounds.outHeight, px)
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        return decoded.fitInside(px).also { it.prepareToDraw() }
    }

    /** Igual a [decodeSampled], mas lê do arquivo: um PNG de pasta não precisa caber inteiro na memória. */
    private fun decodeSampledFile(file: File, px: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val sample = sampleSize(bounds.outWidth, bounds.outHeight, px)
        val decoded = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        return decoded.fitInside(px).also { it.prepareToDraw() }
    }

    /** Maior potência de 2 que ainda deixa os dois lados com pelo menos [px]. */
    private fun sampleSize(width: Int, height: Int, px: Int): Int {
        var sample = 1
        while (width / (sample * 2) >= px && height / (sample * 2) >= px) sample *= 2
        return sample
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

/**
 * Miniaturas das capas em disco (cache do app, o sistema pode limpar). A primeira abertura da
 * biblioteca extrai cada capa uma vez; depois disso rolar só lê arquivinhos de ~10–20 KB, sem abrir
 * o áudio nem decodificar imagens grandes. "Limpar cache" nos Ajustes apaga tudo e refaz.
 */
private object DiskThumbs {
    private const val MAX_BYTES = 128L * 1024 * 1024
    private const val TRIM_EVERY = 200

    @Volatile private var root: File? = null
    private val writes = AtomicInteger()

    fun attach(context: Context) {
        if (root == null) root = File(context.applicationContext.cacheDir, "capas")
    }

    private fun file(trackId: Long, px: Int): File? = root?.let { File(it, "t$trackId-$px") }

    fun read(trackId: Long, px: Int): Bitmap? {
        val f = file(trackId, px) ?: return null
        if (!f.isFile) return null
        // Capa não tem transparência: RGB_565 ocupa metade da memória e cabe o dobro no cache.
        val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
        val bitmap = runCatching { BitmapFactory.decodeFile(f.path, opts) }.getOrNull()
        if (bitmap == null) { f.delete(); return null }
        bitmap.prepareToDraw()
        return bitmap
    }

    /** Já tem miniatura, ou já se sabe que a faixa não tem capa. */
    fun known(trackId: Long, px: Int): Boolean {
        val dir = root ?: return true
        return File(dir, "t$trackId-$px").isFile || File(dir, "t$trackId-$px.vazia").isFile
    }

    /** Só o preparo em segundo plano olha esta marca; a lista continua procurando a capa normalmente. */
    fun markEmpty(trackId: Long, px: Int) {
        val dir = root ?: return
        runCatching { dir.mkdirs(); File(dir, "t$trackId-$px.vazia").createNewFile() }
    }

    fun write(trackId: Long, px: Int, bitmap: Bitmap) {
        val dir = root ?: return
        runCatching {
            dir.mkdirs()
            val target = File(dir, "t$trackId-$px")
            val temp = File(dir, "t$trackId-$px.tmp")
            val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.JPEG
            temp.outputStream().use { bitmap.compress(format, 85, it) }
            if (!temp.renameTo(target)) temp.delete()
            if (writes.incrementAndGet() % TRIM_EVERY == 0) trim(dir)
        }
    }

    /** Passou do limite: apaga as mais antigas até sobrar um quarto de folga. */
    private fun trim(dir: File) {
        val files = dir.listFiles() ?: return
        var total = files.sumOf { it.length() }
        if (total <= MAX_BYTES) return
        for (f in files.sortedBy { it.lastModified() }) {
            if (total <= MAX_BYTES * 3 / 4) break
            total -= f.length()
            f.delete()
        }
    }

    fun forget(trackId: Long) {
        val dir = root ?: return
        dir.listFiles { f -> f.name.startsWith("t$trackId-") }?.forEach { it.delete() }
    }

    fun clear() {
        root?.listFiles()?.forEach { it.delete() }
    }
}

@Composable
fun rememberArt(albumId: Long, trackId: Long = 0L, large: Boolean = false): ImageBitmap? {
    val context = LocalContext.current
    return key(albumId, trackId, large, ArtCache.version) {
        val art = remember { mutableStateOf(ArtCache.peek(albumId, large, trackId)) }
        // Capa em cache não abre corrotina nenhuma.
        if (art.value == null) LaunchedEffect(Unit) { art.value = ArtCache.load(context, albumId, trackId, large) }
        art.value
    }
}

@Composable
private fun rememberMosaic(trackIds: List<Long>, large: Boolean): ImageBitmap? {
    val context = LocalContext.current
    return key(trackIds, large, ArtCache.version) {
        val art = remember { mutableStateOf(if (trackIds.isEmpty()) null else ArtCache.peekMosaic(trackIds, large)) }
        if (art.value == null && trackIds.isNotEmpty()) LaunchedEffect(Unit) {
            // Comparar as capas entre si não pode ser na thread da interface.
            art.value = withContext(kotlinx.coroutines.Dispatchers.Default) { ArtCache.mosaic(context, trackIds, large) }
        }
        art.value
    }
}

/** Cores de reserva quando a música não tem capa — sempre as mesmas para o mesmo álbum. */
private val palettes = listOf(
    listOf(Color(0xFF5A2A1C), Color(0xFFF4B36A)),
    listOf(Color(0xFF13262A), Color(0xFF6FB3A8)),
    listOf(Color(0xFF1B1435), Color(0xFFE25C8B)),
    listOf(Color(0xFF241A4A), Color(0xFFB79CF0)),
    listOf(Color(0xFF0F1630), Color(0xFF4A7BD8)),
    listOf(Color(0xFF2B0B10), Color(0xFFF06B5B)),
    listOf(Color(0xFF2A2420), Color(0xFFE8D9BC)),
)

private val placeholderBrushes = palettes.map { (dark, light) ->
    Brush.radialGradient(listOf(light.copy(alpha = 0.9f), dark), radius = 600f)
}

fun placeholderBrush(seed: Long): Brush = placeholderBrushes[abs(seed % placeholderBrushes.size).toInt()]

/**
 * Capa quadrada (ou o placeholder com nota musical). Com [fit], a imagem aparece inteira, sem
 * cortes: uma capa que não é quadrada sobra com o fundo de trás aparecendo nas bordas.
 */
/** Foto guardada em arquivo (capa escolhida para uma playlist). Nula enquanto carrega ou se o arquivo sumiu. */
@Composable
fun rememberFileBitmap(path: String?): ImageBitmap? {
    val state = produceState<ImageBitmap?>(null, path) {
        value = if (path == null) null else ArtCache.file(path)
    }
    return state.value
}

@Composable
fun Cover(albumId: Long, modifier: Modifier, shape: Shape, trackId: Long = 0L, large: Boolean = false, fit: Boolean = false, mosaic: List<Long> = emptyList(), file: String? = null) {
    // Capa comum de lista e grade: o caminho leve, um nó só.
    if (file == null && mosaic.isEmpty() && !fit) {
        PlainCover(albumId, trackId, large, modifier, shape)
        return
    }
    val fileArt = rememberFileBitmap(file)
    val art = fileArt ?: if (mosaic.isEmpty()) rememberArt(albumId, trackId, large) else rememberMosaic(mosaic, large)
    // Capa que chega depois aparece com fade; a que já estava em cache entra direto.
    val shown by animateFloatAsState(if (art != null) 1f else 0f, tween(380), label = "coverIn")
    val bg = if (fit && art != null) Modifier else Modifier.background(placeholderBrush(albumId))
    Box(modifier.clip(shape).then(bg), contentAlignment = Alignment.Center) {
        if (art != null) {
            Image(art, null, Modifier.fillMaxSize().graphicsLayer {
                compositingStrategy = CompositingStrategy.ModulateAlpha
                alpha = shown
            }, contentScale = if (fit) ContentScale.Fit else ContentScale.Crop, filterQuality = FilterQuality.Medium)
        } else {
            Icon(OndaIcons.Note, null, Modifier.size(28.dp), tint = Color.White.copy(alpha = 0.55f))
        }
    }
}

/**
 * A capa das listas e grades. Tudo é pintado num nó só e lido no desenho: quando a imagem chega (ou
 * faz o fade) o Compose só redesenha, sem recompor nem medir a célula. Em cache, não abre corrotina.
 */
@Composable
private fun PlainCover(albumId: Long, trackId: Long, large: Boolean, modifier: Modifier, shape: Shape) {
    val context = LocalContext.current
    key(albumId, trackId, large, ArtCache.version) {
        val art = remember { mutableStateOf(ArtCache.peek(albumId, large, trackId)) }
        val cached = remember { art.value != null }
        val shown = remember { Animatable(if (cached) 1f else 0f) }
        var empty by remember { mutableStateOf(false) }
        if (!cached) LaunchedEffect(Unit) {
            // Rolagem rápida: a capa que só passou pela tela nem chega a ser lida.
            if (!large) kotlinx.coroutines.delay(48)
            val loaded = ArtCache.load(context, albumId, trackId, large)
            if (loaded == null) empty = true
            else {
                art.value = loaded
                shown.animateTo(1f, tween(220))
            }
        }
        val back = placeholderBrush(albumId)
        Box(
            modifier.clip(shape).drawBehind {
                val image = art.value
                val a = shown.value
                if (image == null || a < 1f) drawRect(back)
                if (image != null && size.width > 0f && size.height > 0f) {
                    // Recorte central, como ContentScale.Crop.
                    val k = maxOf(size.width / image.width, size.height / image.height)
                    val w = (size.width / k).toInt().coerceIn(1, image.width)
                    val h = (size.height / k).toInt().coerceIn(1, image.height)
                    drawImage(
                        image,
                        srcOffset = IntOffset((image.width - w) / 2, (image.height - h) / 2),
                        srcSize = IntSize(w, h),
                        dstSize = IntSize(kotlin.math.ceil(size.width).toInt(), kotlin.math.ceil(size.height).toInt()),
                        alpha = a,
                        filterQuality = FilterQuality.Medium,
                    )
                }
            },
            contentAlignment = Alignment.Center,
        ) {
            if (empty) Icon(OndaIcons.Note, null, Modifier.size(28.dp), tint = Color.White.copy(alpha = 0.55f))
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
    Box(modifier.clipToBounds().background(placeholderBrush(albumId))) {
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
fun FadingCover(albumId: Long, trackId: Long, modifier: Modifier, fadeFrom: Float = 0.55f, mosaic: List<Long> = emptyList(), file: String? = null,
    /** Altura em que a capa também se dissolve no topo (0 = topo inteiro). */
    fadeTop: androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp(0f)) {
    val fileArt = rememberFileBitmap(file)
    val art = fileArt ?: if (mosaic.isEmpty()) rememberArt(albumId, trackId, large = true) else rememberMosaic(mosaic, large = true)
    val shown by animateFloatAsState(if (art != null) 1f else 0f, tween(520), label = "heroIn")
    Box(
        modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithCache {
                val top = if (size.height > 0f) (fadeTop.toPx() / size.height).coerceIn(0f, fadeFrom) else 0f
                val fade = if (top > 0f) Brush.verticalGradient(0f to Color.Transparent, top to Color.Black, fadeFrom to Color.Black, 1f to Color.Transparent)
                    else Brush.verticalGradient(0f to Color.Black, fadeFrom to Color.Black, 1f to Color.Transparent)
                onDrawWithContent {
                    drawContent()
                    drawRect(fade, blendMode = BlendMode.DstIn)
                }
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
