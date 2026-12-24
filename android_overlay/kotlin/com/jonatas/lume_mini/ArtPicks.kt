package com.jonatas.lume_mini

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.core.content.edit
import com.interbus.ondaplayer.data.LibraryRepository
import com.interbus.ondaplayer.data.LibraryState
import com.interbus.ondaplayer.data.PlaylistCovers
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * A imagem escolhida para um álbum e a foto escolhida para um artista. Ficam só dentro do Lume: nenhum
 * arquivo de música muda, e voltar ao que era é apagar a escolha.
 */
object ArtPicks {
    private const val FOLDER = "art_picks"
    private val _changes = MutableStateFlow(0)

    /** Sem nenhuma imagem de álbum escolhida, nem se pergunta por faixa. */
    @Volatile private var anyAlbum: Boolean? = null

    /** Anda quando alguma capa muda, para a notificação se atualizar. */
    val changes: StateFlow<Int> = _changes

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("lume_fotos", Context.MODE_PRIVATE)

    fun artist(context: Context, name: String): String? = picked(context, "artist:$name")

    private fun album(context: Context, id: Long): String? = picked(context, "album:$id")

    private fun picked(context: Context, key: String): String? = prefs(context).getString(key, null)?.takeIf { File(it).exists() }

    /** A imagem do álbum da faixa. Quem teve a capa trocada depois, no próprio arquivo, fica com a dela. */
    fun ofTrack(context: Context, id: Long, albumId: Long? = null): String? {
        if (!(anyAlbum ?: prefs(context).all.keys.any { it.startsWith("album:") }.also { anyAlbum = it })) return null
        if (prefs(context).getBoolean("own:$id", false)) return null
        return album(context, albumId ?: albumOf(context, id) ?: return null)
    }

    private fun albumOf(context: Context, id: Long): Long? =
        (LibraryRepository.state.value as? LibraryState.Ready)?.library?.byId?.get(id)?.albumId
            ?: runCatching {
                context.contentResolver.query(AudioFiles.uri(id), arrayOf(MediaStore.Audio.Media.ALBUM_ID), null, null, null)
                    ?.use { if (it.moveToFirst()) it.getLong(0) else null }
            }.getOrNull()

    /** Muda sempre que a capa da faixa muda por aqui: as miniaturas guardadas da antiga deixam de valer. */
    fun stamp(context: Context, id: Long, albumId: Long): Long =
        prefs(context).getLong("edited:$id", 0L) xor (ofTrack(context, id, albumId)?.hashCode()?.toLong() ?: 0L)

    /** Falso se a imagem não abriu. */
    fun pickAlbum(context: Context, albumId: Long, tracks: LongArray, uri: Uri): Boolean =
        pick(context, "album:$albumId", uri) { tracks.forEach { remove("own:$it") } }

    fun pickArtist(context: Context, name: String, uri: Uri): Boolean = pick(context, "artist:$name", uri) {}

    private fun pick(context: Context, key: String, uri: Uri, also: android.content.SharedPreferences.Editor.() -> Unit): Boolean {
        val file = PlaylistCovers.import(context, uri, FOLDER) ?: return false
        val before = prefs(context).getString(key, null)
        prefs(context).edit {
            putString(key, file)
            also()
        }
        PlaylistCovers.delete(before)
        anyAlbum = null
        _changes.value++
        return true
    }

    fun clearAlbum(context: Context, albumId: Long) = clear(context, "album:$albumId")
    fun clearArtist(context: Context, name: String) = clear(context, "artist:$name")

    private fun clear(context: Context, key: String) {
        val before = prefs(context).getString(key, null)
        prefs(context).edit { remove(key) }
        PlaylistCovers.delete(before)
        anyAlbum = null
        _changes.value++
    }

    fun hasAlbum(context: Context, id: Long): Boolean = album(context, id) != null

    /** A capa dentro do arquivo mudou: vale mais que a imagem do álbum. */
    fun coverEdited(context: Context, id: Long) {
        prefs(context).edit {
            putBoolean("own:$id", true)
            putLong("edited:$id", System.currentTimeMillis())
        }
        anyAlbum = null
        _changes.value++
    }
}
