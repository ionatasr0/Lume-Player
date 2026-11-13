package com.interbus.ondaplayer.data

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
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
) {
    val uri: Uri get() = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
    val artUri: Uri get() = albumArtUri(albumId)
    val format: String
        get() = when {
            mimeType.contains("flac") -> "FLAC"
            mimeType.contains("mpeg") || mimeType.contains("mp3") -> "MP3"
            mimeType.contains("mp4") || mimeType.contains("m4a") || mimeType.contains("aac") -> "AAC"
            mimeType.contains("ogg") || mimeType.contains("opus") -> "OGG"
            mimeType.contains("wav") -> "WAV"
            else -> mimeType.substringAfter('/').uppercase(Locale.ROOT).take(5)
        }
}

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

class Library(val tracks: List<Track>) {
    val byId: Map<Long, Track> = tracks.associateBy { it.id }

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
    }.sortedBy { it.title.lowercase(Locale.ROOT) }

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

fun albumArtUri(albumId: Long): Uri =
    ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId)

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
    private val generation=java.util.concurrent.atomic.AtomicLong()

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

    suspend fun refresh(context: Context) = kotlinx.coroutines.withContext(Dispatchers.IO) { load(context.applicationContext) }

    /** Tudo o que o MediaStore devolveu, antes dos filtros de Ajustes › Aparelho. */
    @Volatile private var raw: List<Track>? = null

    private fun load(context: Context) {
        val ticket=generation.incrementAndGet()
        val tracks = runCatching { query(context) }.getOrElse { emptyList() }
        if(ticket==generation.get()) {
            raw = tracks
            publish(tracks)
        }
    }

    /** Aplica de novo os filtros (mudou um ajuste ou o Vault abriu/trancou), sem reler o aparelho. */
    fun refilter() {
        val tracks = raw ?: return
        scope.launch { publish(tracks) }
    }

    @Synchronized
    private fun publish(tracks: List<Track>) {
        _state.value = LibraryState.Ready(Library(visible(tracks)))
    }

    private fun visible(tracks: List<Track>): List<Track> {
        val cfg = OndaSettings.library.value
        val hideVault = OndaSettings.vaultLocked.value && cfg.vault.isNotEmpty()
        if (!cfg.skipShort && cfg.whatsapp && cfg.ignored.isEmpty() && !hideVault) return tracks
        return tracks.filter { t ->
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

    /** Quantas músicas o aparelho tem e quantas aparecem no Onda. */
    fun counts(): Pair<Int, Int> {
        val all = raw?.size ?: 0
        val shown = (state.value as? LibraryState.Ready)?.library?.tracks?.size ?: 0
        return all to shown
    }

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
        )
        val selection = "${MediaStore.Audio.Media.DURATION} >= 5000"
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
            while (c.moveToNext()) {
                val data = c.getString(iData).orEmpty()
                val parent = File(data).parent ?: "/"
                val display = parent.removePrefix(root).ifEmpty { "/" }
                val artist = c.getString(iArtist).cleanTag() ?: Library.UNKNOWN_ARTIST
                val title = c.getString(iTitle).cleanTag() ?: File(data).nameWithoutExtension
                out += Track(
                    id = c.getLong(iId),
                    title = title,
                    artist = artist,
                    album = c.getString(iAlbum).cleanTag() ?: File(parent).name,
                    albumId = c.getLong(iAlbumId),
                    durationMs = c.getLong(iDur),
                    trackNumber = c.getInt(iTrack) % 1000,
                    year = c.getInt(iYear),
                    folderPath = display,
                    folderName = File(parent).name.ifEmpty { "Armazenamento" },
                    mimeType = c.getString(iMime).orEmpty(),
                    dateAdded = c.getLong(iAdded),
                    dataPath = data,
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
