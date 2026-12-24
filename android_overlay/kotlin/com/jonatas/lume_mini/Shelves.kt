package com.jonatas.lume_mini

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.StatFs
import com.interbus.ondaplayer.data.Library
import com.interbus.ondaplayer.data.Track
import com.interbus.ondaplayer.data.UserStore
import com.interbus.ondaplayer.data.lossless
import com.interbus.ondaplayer.data.sortKey
import java.text.Normalizer
import java.util.Locale

/** A biblioteca do Lume em listas simples, para a tela. Quem agrupa e ordena é o próprio Library. */
object Shelves {
    private val accents = Regex("\\p{M}+")

    /** Álbuns, artistas e pastas apontam para as músicas pela posição em "songs". */
    fun of(context: Context, library: Library): Map<String, Any> {
        val tracks = library.tracks.sortedBy { it.title.sortKey() }
        val place = HashMap<Long, Int>(tracks.size * 2)
        tracks.forEachIndexed { i, t -> place[t.id] = i }
        fun places(list: List<Track>) = IntArray(list.size) { place.getValue(list[it].id) }
        return mapOf(
            "songs" to tracks.map { song(context, it) },
            "albums" to library.albums.map {
                mapOf(
                    "id" to it.id, "title" to it.title, "artist" to it.artist, "year" to it.year, "added" to it.dateAdded,
                    "picked" to ArtPicks.hasAlbum(context, it.id),
                    "words" to "${it.title} ${it.artist}".fold(), "songs" to places(it.tracks),
                )
            },
            "artists" to library.artists.map {
                mapOf("name" to it.name, "words" to it.name.fold(), "photo" to ArtPicks.artist(context, it.name), "albums" to it.albums.map { a -> a.id }.toLongArray(), "songs" to places(it.tracks))
            },
            "folders" to library.folders.map { mapOf("path" to it.path, "name" to it.name, "songs" to places(it.tracks)) },
        )
    }

    private fun song(context: Context, it: Track) = mapOf(
        "id" to it.id, "title" to it.title, "artist" to it.artist, "album" to it.album, "albumId" to it.albumId,
        "durationMs" to it.durationMs, "format" to it.format,
        // Um .m4a pode ser AAC ou ALAC: até o motor abrir, vale o nome do arquivo.
        "m4a" to (it.format == "AAC" && ("mp4" in it.mimeType || "m4a" in it.mimeType)), "lossless" to it.lossless,
        "added" to it.dateAdded, "year" to it.year, "track" to it.trackNumber, "bytes" to it.sizeBytes,
        "words" to "${it.title} ${it.artist} ${it.album}".fold(),
        // Trocar a capa muda o tamanho do arquivo: serve para saber que a miniatura guardada ficou velha.
        "modified" to (it.dateAdded xor it.sizeBytes xor ArtPicks.stamp(context, it.id, it.albumId)), "uri" to it.uri.toString(),
    )

    /** Sem acento e em minúsculas, para a busca não refazer isso a cada letra digitada. */
    private fun String.fold(): String =
        Normalizer.normalize(lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(accents, "")

    /**
     * Quatro capas diferentes entre as primeiras 24 músicas, em 2×2; com menos de quatro, a primeira
     * que houver. A mesma escolha do ArtCache do Lume.
     */
    fun mosaic(context: Context, ids: LongArray, half: Int = HALF): Bitmap? {
        val covers = ArrayList<Bitmap>(4)
        var first = 0L
        for (id in ids.take(24)) {
            val art = ArtSource.decode(context, id, half) ?: continue
            if (first == 0L) first = id
            if (covers.none { it.sameAs(art) }) covers += art
            if (covers.size == 4) break
        }
        if (covers.size < 4) return if (first == 0L) null else ArtSource.decode(context, first, half * 2)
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
        return out
    }

    private const val HALF = 400

    /** O armazenamento onde a pasta mora (memória interna ou cartão) e quantas vezes as músicas dela tocaram. */
    fun folderInfo(path: String, ids: LongArray): Map<String, Any> {
        val parts = path.trim('/').split('/')
        val card = path.startsWith("/storage/") && parts.size >= 2 && parts[1] != "emulated"
        val stat = runCatching { StatFs(if (card) "/storage/${parts[1]}" else "/storage/emulated/0") }.getOrNull()
        val counts = UserStore.data.value.playCounts
        return mapOf("total" to (stat?.totalBytes ?: 0L), "free" to (stat?.availableBytes ?: 0L), "plays" to ids.sumOf { counts[it] ?: 0 })
    }
}
