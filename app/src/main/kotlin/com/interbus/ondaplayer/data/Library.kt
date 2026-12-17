package com.interbus.ondaplayer.data

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import com.interbus.ondaplayer.engine.WmaMeta
import com.interbus.ondaplayer.engine.WmaNative
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

data class Track(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val durationMs: Long,
    val trackNumber: Int,
    val year: Int,
    val folderPath: String,
    val folderName: String,
    val mimeType: String,
    val dateAdded: Long,
    val dataPath: String = "",
    /** Tamanho do arquivo em bytes (para escolher a melhor cópia entre faixas repetidas). */
    val sizeBytes: Long = 0L,
    /** WMA Lossless (só o cabeçalho do arquivo diz). */
    val losslessWma: Boolean = false,
) {
    val uri: Uri get() = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
    val format: String
        get() = when {
            dataPath.endsWith(".ape", ignoreCase = true) -> "APE"
            mimeType.contains("flac") -> "FLAC"
            mimeType.contains("wma") -> "WMA"
            mimeType.contains("mpeg") || mimeType.contains("mp3") -> "MP3"
            mimeType.contains("mp4") || mimeType.contains("m4a") || mimeType.contains("aac") -> "AAC"
            mimeType.contains("ogg") || mimeType.contains("opus") -> "OGG"
            mimeType.contains("wav") -> "WAV"
            else -> mimeType.substringAfter('/').uppercase(Locale.ROOT).take(5)
        }
}

val Track.lossless: Boolean
    get() = losslessWma || format in setOf("FLAC", "WAV", "ALAC", "AIFF", "APE")

data class Album(
    val id: Long,
    val title: String,
    val artist: String,
    val year: Int,
    val tracks: List<Track>,
    val dateAdded: Long,
) {
    val durationMs: Long get() = tracks.sumOf { it.durationMs }
    val firstTrackId: Long get() = tracks.firstOrNull()?.id ?: 0L
}

data class Artist(val name: String, val albums: List<Album>, val tracks: List<Track>) {
    val key: String get() = name
    val coverAlbum: Album? get() = albums.firstOrNull()
}

data class Folder(val path: String, val name: String, val tracks: List<Track>)

/**
 * [aliases]: cópias repetidas escondidas → a cópia que ficou. Assim playlists, favoritas e
 * "mais tocadas" que apontam para a cópia escondida continuam achando a música.
 */
class Library(val tracks: List<Track>, aliases: Map<Long, Long> = emptyMap()) {
    val byId: Map<Long, Track> = tracks.associateBy { it.id }.let { base ->
        if (aliases.isEmpty()) base
        else HashMap(base).also { m -> aliases.forEach { (hidden, kept) -> base[kept]?.let { m.putIfAbsent(hidden, it) } } }
    }

    val albums: List<Album> = tracks.groupBy { it.albumId }.map { (id, list) ->
        val sorted = list.sortedWith(compareBy<Track>({ it.trackNumber }, { it.title.lowercase() }))
        val artist = list.groupingBy { it.artist }.eachCount().maxByOrNull { it.value }?.key ?: UNKNOWN_ARTIST
        Album(
            id = id,
            title = list.first().album,
            artist = artist,
            year = list.maxOf { it.year },
            tracks = sorted,
            dateAdded = list.maxOf { it.dateAdded },
        )
    }.sortedBy { it.title.sortKey() }

    val albumById: Map<Long, Album> = albums.associateBy { it.id }

    val artists: List<Artist> = tracks.groupBy { it.artist }.map { (name, list) ->
        val albumIds = list.map { it.albumId }.distinct()
        Artist(
            name = name,
            albums = albumIds.mapNotNull { albumById[it] }.sortedByDescending { it.year },
            tracks = list.sortedWith(compareBy({ it.album.lowercase() }, { it.trackNumber })),
        )
    }.sortedBy { it.name.lowercase(Locale.ROOT) }

    val artistByName: Map<String, Artist> = artists.associateBy { it.name }

    val folders: List<Folder> = tracks.groupBy { it.folderPath }.map { (path, list) ->
        Folder(path, list.first().folderName, list.sortedBy { it.title.lowercase(Locale.ROOT) })
    }.sortedBy { it.name.lowercase(Locale.ROOT) }

    val folderByPath: Map<String, Folder> = folders.associateBy { it.path }

    companion object {
        const val UNKNOWN_ARTIST = "Artista desconhecido"
    }
}

sealed interface LibraryState {
    data object Loading : LibraryState
    data object NoPermission : LibraryState
    data class Ready(val library: Library) : LibraryState
}

/** Lê as músicas do aparelho pelo MediaStore e recarrega quando algo muda. */
object LibraryRepository {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow<LibraryState>(LibraryState.Loading)
    val state: StateFlow<LibraryState> = _state
    private var observer: ContentObserver? = null
    private var reloadJob: Job? = null

    fun start(context: Context, hasPermission: Boolean) {
        val app = context.applicationContext
        if (!hasPermission) {
            _state.value = LibraryState.NoPermission
            return
        }
        reload(app)
        if (observer == null) {
            val obs = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    reloadJob?.cancel()
                    reloadJob = scope.launch {
                        delay(800)
                        load(app)
                    }
                }
            }
            app.contentResolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, obs)
            observer = obs
        }
    }

    fun reload(context: Context) {
        val app = context.applicationContext
        scope.launch { load(app) }
    }

    /** Tudo o que o MediaStore devolveu, antes dos filtros de Ajustes › Pastas e biblioteca. */
    @Volatile private var raw: List<Track>? = null

    private fun load(context: Context) {
        val tracks = runCatching { query(context) }.getOrElse { emptyList() }
        raw = tracks
        publish(tracks)
    }

    /** Aplica de novo os filtros (mudou um ajuste ou o Vault abriu/trancou), sem reler o aparelho. */
    fun refilter() {
        val tracks = raw ?: return
        scope.launch { publish(tracks) }
    }

    @Synchronized
    private fun publish(tracks: List<Track>) {
        val shown = visible(tracks)
        if (OndaSettings.library.value.hideDuplicates) {
            val (kept, aliases) = Duplicates.collapse(shown)
            _state.value = LibraryState.Ready(Library(kept, aliases))
        } else {
            _state.value = LibraryState.Ready(Library(shown))
        }
    }

    private fun visible(tracks: List<Track>): List<Track> {
        val cfg = OndaSettings.library.value
        val hideVault = OndaSettings.vaultLocked.value && cfg.vault.isNotEmpty()
        if (!cfg.skipShort && cfg.whatsapp && cfg.ignored.isEmpty() && cfg.hiddenTracks.isEmpty() && !hideVault) return tracks
        return tracks.filter { t ->
            t.id !in cfg.hiddenTracks &&
                (!cfg.skipShort || t.durationMs >= LibraryConfig.SHORT_MS) &&
                (cfg.whatsapp || !t.isWhatsApp()) &&
                cfg.ignored.none { t.folderPath.isInFolder(it) } &&
                (!hideVault || cfg.vault.none { t.folderPath.isInFolder(it) })
        }
    }

    private fun Track.isWhatsApp(): Boolean = dataPath.contains("/WhatsApp", ignoreCase = true)

    /** Todas as pastas com música, inclusive as escondidas pelos filtros (para escolher nos Ajustes). */
    fun allFolders(): List<Folder> = (raw ?: emptyList()).groupBy { it.folderPath }.map { (path, list) ->
        Folder(path, list.first().folderName, list)
    }.sortedBy { it.path.lowercase(Locale.ROOT) }

    /** Faixas ocultas pelo menu ⋮ que ainda existem no aparelho, em ordem de título. */
    fun hiddenTracks(): List<Track> {
        val ids = OndaSettings.library.value.hiddenTracks
        if (ids.isEmpty()) return emptyList()
        return (raw ?: emptyList()).filter { it.id in ids }.sortedBy { it.title.sortKey() }
    }

    /** Quantas músicas o aparelho tem e quantas aparecem no Onda. */
    fun counts(): Pair<Int, Int> {
        val all = raw?.size ?: 0
        val shown = (state.value as? LibraryState.Ready)?.library?.tracks?.size ?: 0
        return all to shown
    }

    /** Metadados de WMA/APE lidos dos cabeçalhos: id → (tamanho:data, metadados). */
    private val nativeMeta = java.util.concurrent.ConcurrentHashMap<Long, Pair<String, WmaMeta>>()

    @Suppress("DEPRECATION")
    private fun query(context: Context): List<Track> {
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATE_MODIFIED,
        )
        // Os WMA podem vir sem duração do Android; usamos o cabeçalho, logo abaixo.
        val selection = "(${MediaStore.Audio.Media.DURATION} >= 5000 OR ${MediaStore.Audio.Media.DATA} LIKE '%.wma' OR ${MediaStore.Audio.Media.DATA} LIKE '%.ape')"
        val out = ArrayList<Track>()
        val root = "/storage/emulated/0"
        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, projection, selection, null, null,
        )?.use { c ->
            val iId = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val iTitle = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val iArtist = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val iAlbum = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val iAlbumId = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val iDur = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val iTrack = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
            val iYear = c.getColumnIndexOrThrow(MediaStore.Audio.Media.YEAR)
            val iMime = c.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
            val iAdded = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
            val iData = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
            val iSize = c.getColumnIndex(MediaStore.Audio.Media.SIZE)
            val iModified = c.getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED)
            while (c.moveToNext()) {
                val data = c.getString(iData).orEmpty()
                val parent = File(data).parent ?: "/"
                val display = parent.removePrefix(root).ifEmpty { "/" }
                val size = if (iSize >= 0) c.getLong(iSize) else 0L
                var wma: WmaMeta? = null
                if (data.endsWith(".wma", ignoreCase = true) || data.endsWith(".ape", ignoreCase = true)) {
                    // Ler os cabeçalhos tem custo: cada arquivo é lido uma vez e lembrado pelo tamanho e pela data.
                    val id = c.getLong(iId)
                    val stamp = "$size:${if (iModified >= 0) c.getLong(iModified) else 0L}"
                    wma = nativeMeta[id]?.takeIf { it.first == stamp }?.second ?: run {
                        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                        WmaNative.meta(context.contentResolver, uri, size)?.also { nativeMeta[id] = stamp to it }
                    }
                    if ((wma?.durationMs ?: c.getLong(iDur)) < 5000) continue
                }
                val artist = wma?.artist ?: c.getString(iArtist).cleanTag() ?: Library.UNKNOWN_ARTIST
                val title = wma?.title ?: c.getString(iTitle).cleanTag() ?: File(data).nameWithoutExtension
                out += Track(
                    id = c.getLong(iId),
                    title = title,
                    artist = artist,
                    album = wma?.album ?: c.getString(iAlbum).cleanTag() ?: File(parent).name,
                    albumId = c.getLong(iAlbumId),
                    durationMs = wma?.durationMs ?: c.getLong(iDur),
                    trackNumber = c.getInt(iTrack) % 1000,
                    year = c.getInt(iYear),
                    folderPath = display,
                    folderName = File(parent).name.ifEmpty { "Armazenamento" },
                    mimeType = c.getString(iMime).orEmpty(),
                    dateAdded = c.getLong(iAdded),
                    dataPath = data,
                    sizeBytes = size,
                    losslessWma = data.endsWith(".wma", ignoreCase = true) && wma?.lossless == true,
                )
            }
        }
        return out
    }

    private fun String?.cleanTag(): String? {
        val v = this?.trim().orEmpty()
        return if (v.isEmpty() || v == "<unknown>") null else v
    }
}

/** Chave de ordem A–Z: ignora traços, aspas e pontos do começo ("- Cupid -" fica no C). */
fun String.sortKey(): String = trimStart { !it.isLetterOrDigit() }.ifEmpty { this }.lowercase(Locale.ROOT)

/**
 * Ajustes › Pastas e biblioteca › "Ocultar faixas repetidas". Repetida = mesmo título, artista e
 * álbum (sem diferenciar maiúsculas) e duração com até 2 s de diferença. Fica só a melhor cópia;
 * nenhum arquivo é apagado. "Ao vivo" e remixes têm outro título ou outra duração, então não somem.
 */
object Duplicates {
    const val TOLERANCE_MS = 2_000L

    /** Devolve as faixas que ficam (na ordem original) e o mapa cópia escondida → cópia que ficou. */
    fun collapse(tracks: List<Track>): Pair<List<Track>, Map<Long, Long>> {
        val aliases = HashMap<Long, Long>()
        tracks.groupBy { Triple(it.title.norm(), it.artist.norm(), it.album.norm()) }.values.forEach { group ->
            if (group.size < 2) return@forEach
            // Dentro do mesmo nome, junta as que têm duração parecida (em ordem de duração).
            var cluster = ArrayList<Track>()
            group.sortedBy { it.durationMs }.forEach { t ->
                if (cluster.isNotEmpty() && t.durationMs - cluster.first().durationMs > TOLERANCE_MS) {
                    pick(cluster, aliases); cluster = ArrayList()
                }
                cluster += t
            }
            pick(cluster, aliases)
        }
        if (aliases.isEmpty()) return tracks to emptyMap()
        return tracks.filter { it.id !in aliases } to aliases
    }

    private fun pick(cluster: List<Track>, aliases: MutableMap<Long, Long>) {
        if (cluster.size < 2) return
        val best = cluster.maxWith(compareBy<Track>({ it.qualityRank() }, { it.sizeBytes }, { -it.dateAdded }))
        cluster.forEach { if (it.id != best.id) aliases[it.id] = best.id }
    }

    /** Sem perdas > AAC/OGG/Opus > MP3 > o resto. Empate: o arquivo maior, depois o mais antigo. */
    private fun Track.qualityRank(): Int = when (format) {
        "FLAC", "WAV" -> 3
        "AAC", "OGG" -> 2
        "MP3" -> 1
        else -> if (mimeType.contains("alac", true) || mimeType.contains("aiff", true)) 3 else 0
    }

    private fun String.norm(): String = trim().lowercase(Locale.ROOT)
}
