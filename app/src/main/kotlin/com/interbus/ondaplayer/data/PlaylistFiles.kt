package com.interbus.ondaplayer.data

import java.util.Locale

/** Faixa de uma playlist restaurada que ainda não apareceu no aparelho. */
data class MissingTrack(val path: String, val title: String, val artist: String, val durationMs: Long)

/**
 * Playlists como arquivos .m3u8 (o formato que a maioria dos players entende). Cada faixa leva o
 * caminho RELATIVO ao armazenamento (Music/Rock/faixa.flac), e não o número que o Android dá ao arquivo:
 * assim a playlist volta a achar as músicas num celular novo, desde que a pasta tenha ido junto.
 */
object PlaylistFiles {
    class Entry(val path: String, val title: String, val artist: String, val durationMs: Long)
    class Parsed(val name: String?, val entries: List<Entry>)

    private val volumePrefix = Regex("^/(?:storage/(?:emulated/\\d+|[^/]+)|sdcard|mnt/sdcard)/", RegexOption.IGNORE_CASE)

    /** "/storage/emulated/0/Music/Rock/a.flac" → "Music/Rock/a.flac". */
    fun relativePath(path: String): String =
        volumePrefix.replaceFirst(path.replace('\\', '/').trim(), "").trimStart('/')

    fun toM3u8(p: Playlist, lib: Library): String {
        val sb = StringBuilder("#EXTM3U\n")
        sb.append("#PLAYLIST:").append(p.name.replace('\n', ' ')).append('\n')
        for (id in p.trackIds) {
            val t = lib.byId[id] ?: continue
            val rel = if (t.dataPath.isNotEmpty()) relativePath(t.dataPath) else "${t.folderName}/${t.title}"
            sb.append("#EXTINF:").append(t.durationMs / 1000).append(',')
                .append(t.artist.replace('\n', ' ')).append(" - ").append(t.title.replace('\n', ' ')).append('\n')
                .append(rel).append('\n')
        }
        // As que ainda estão ausentes não podem se perder no backup.
        for (m in p.missing) {
            sb.append("#EXTINF:").append(m.durationMs / 1000).append(',')
                .append(m.artist.replace('\n', ' ')).append(" - ").append(m.title.replace('\n', ' ')).append('\n')
                .append(m.path).append('\n')
        }
        return sb.toString()
    }

    fun parse(text: String): Parsed {
        var name: String? = null
        var title = ""
        var artist = ""
        var dur = -1L
        val out = ArrayList<Entry>()
        for (raw in text.removePrefix("\uFEFF").lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#PLAYLIST:", ignoreCase = true)) {
                name = line.substring("#PLAYLIST:".length).trim().ifEmpty { null }
            } else if (line.startsWith("#EXTINF:", ignoreCase = true)) {
                val body = line.substring("#EXTINF:".length)
                val comma = body.indexOf(',')
                val head = if (comma >= 0) body.substring(0, comma) else body
                val label = if (comma >= 0) body.substring(comma + 1).trim() else ""
                dur = head.trim().substringBefore(' ').toDoubleOrNull()?.let { (it * 1000).toLong() } ?: -1L
                val cut = label.indexOf(" - ")
                if (cut > 0) {
                    artist = label.substring(0, cut).trim()
                    title = label.substring(cut + 3).trim()
                } else {
                    artist = ""
                    title = label
                }
            } else if (!line.startsWith("#")) {
                out.add(Entry(line, title, artist, dur))
                title = ""
                artist = ""
                dur = -1L
            }
        }
        return Parsed(name, out)
    }

    private fun norm(s: String): String {
        val b = StringBuilder(s.length)
        for (c in s.lowercase(Locale.ROOT)) if (c.isLetterOrDigit()) b.append(c)
        return b.toString()
    }

    /** Acha, na biblioteca deste aparelho, a faixa que a linha do arquivo descreve. */
    class Matcher(lib: Library) {
        private val byRel = HashMap<String, Track>()
        private val byTail = HashMap<String, Track>()
        private val byName = HashMap<String, MutableList<Track>>()
        private val byMeta = HashMap<String, MutableList<Track>>()
        private val byTitle = HashMap<String, MutableList<Track>>()

        init {
            for (t in lib.tracks) {
                if (t.dataPath.isNotEmpty()) {
                    val rel = relativePath(t.dataPath).lowercase(Locale.ROOT)
                    byRel.putIfAbsent(rel, t)
                    val parts = rel.split('/')
                    byName.getOrPut(parts.last()) { ArrayList() }.add(t)
                    if (parts.size >= 2) byTail.putIfAbsent(parts[parts.size - 2] + "/" + parts.last(), t)
                }
                byMeta.getOrPut(norm(t.artist) + "|" + norm(t.title)) { ArrayList() }.add(t)
                byTitle.getOrPut(norm(t.title)) { ArrayList() }.add(t)
            }
        }

        private fun near(t: Track, dur: Long) = dur < 0 || t.durationMs <= 0 || kotlin.math.abs(t.durationMs - dur) <= 3000

        fun find(e: Entry): Track? {
            val rel = relativePath(e.path).lowercase(Locale.ROOT)
            byRel[rel]?.let { return it }
            val parts = rel.split('/')
            val file = parts.last()
            if (parts.size >= 2) byTail[parts[parts.size - 2] + "/" + file]?.let { return it }
            val title = e.title.ifEmpty { file.substringBeforeLast('.') }
            if (title.isNotEmpty()) {
                byMeta[norm(e.artist) + "|" + norm(title)]?.let { list ->
                    list.firstOrNull { near(it, e.durationMs) }?.let { return it }
                    if (list.size == 1) return list[0]
                }
                byTitle[norm(title)]?.let { list ->
                    val ok = list.filter { near(it, e.durationMs) && e.durationMs >= 0 }
                    if (ok.size == 1) return ok[0]
                }
            }
            byName[file]?.let { if (it.size == 1) return it[0] }
            return null
        }
    }
}
