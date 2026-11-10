package com.interbus.ondaplayer.online

import com.interbus.ondaplayer.data.AccountState
import com.interbus.ondaplayer.data.AccountStore
import com.interbus.ondaplayer.data.OndaAccount
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex

/**
 * A biblioteca da conta no YouTube Music: playlists (com as "Músicas curtidas"), criar
 * playlist, adicionar música e curtir. Tudo só com sessão; sem conta, nada aqui é chamado.
 */
object AccountLibrary {
    /** Playlists especiais que não aceitam "adicionar" (curtidas, episódios). */
    private val readOnly = setOf("VLLM", "VLSE", "LM", "SE")
    const val LIKED = "VLLM"
    const val PLAYLISTS = "FEmusic_liked_playlists"
    const val ALBUMS = "FEmusic_liked_albums"
    const val ARTISTS = "FEmusic_library_corpus_track_artists"

    sealed interface State {
        data object Idle : State
        data class Loading(val previous: List<PlaylistRef>) : State
        data class Ready(val playlists: List<PlaylistRef>, val at: Long) : State
        data class Error(val previous: List<PlaylistRef>) : State
    }

    data class PlaylistRef(val id: String, val title: String, val subtitle: String, val artUrl: String?) {
        val editable: Boolean get() = id !in readOnly
    }

    private const val TTL_MS = 5 * 60 * 1000L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state

    val playlists: List<PlaylistRef>
        get() = when (val s = _state.value) {
            is State.Ready -> s.playlists
            is State.Loading -> s.previous
            is State.Error -> s.previous
            State.Idle -> emptyList()
        }

    /** Depois do login: confirma o perfil e já carrega a biblioteca. */
    suspend fun completeSignIn(cookie: String): Boolean {
        if (!AccountStore.signIn(cookie)) return false
        val account = runCatching { OnlineCatalog.account() }.getOrNull()
        if (AccountStore.state.value !is AccountState.Expired) {
            // O catálogo nem sempre devolve o nome; a sessão vale do mesmo jeito.
            AccountStore.confirm(account ?: OndaAccount("Conta Google", null, null))
        }
        refresh(force = true)
        OnlineHomeFeed.refresh(force = true)
        return true
    }

    fun signOut() {
        AccountStore.signOut()
        _state.value = State.Idle
        scope.launch { runCatching { OnlineHomeFeed.refresh(force = true) } }
    }

    suspend fun refresh(force: Boolean = false) {
        if (!AccountStore.isSignedIn) { _state.value = State.Idle; return }
        // Sessão salva sem perfil confirmado (app fechado no meio do login): confirma agora.
        if (AccountStore.state.value is AccountState.Checking) {
            runCatching { OnlineCatalog.account() }.getOrNull()?.let(AccountStore::confirm)
        }
        val current = _state.value
        if (!force && current is State.Ready && System.currentTimeMillis() - current.at < TTL_MS) return
        if (!lock.tryLock()) return
        try {
            val previous = playlists
            _state.value = State.Loading(previous)
            _state.value = try {
                val page = OnlineCatalog.library(PLAYLISTS)
                val found = page.items.filter { it.kind == CatalogKind.PLAYLIST }
                    .map { PlaylistRef(it.id, it.title, it.description, it.thumbnail) }
                State.Ready(found.distinctBy { it.id }, System.currentTimeMillis())
            } catch (c: CancellationException) {
                throw c
            } catch (_: Exception) {
                State.Error(previous)
            }
        } finally {
            lock.unlock()
        }
    }

    /** Cria na conta; devolve o id (VL…) ou nulo se o YouTube Music recusou. */
    suspend fun create(title: String): String? {
        val id = runCatching { OnlineCatalog.createPlaylist(title.trim().ifBlank { "Nova playlist" }) }.getOrNull()
        if (id != null) refresh(force = true)
        return id
    }

    suspend fun add(playlistId: String, track: OnlineTrack): Boolean =
        runCatching { OnlineCatalog.addToPlaylist(playlistId, track.videoId) }.getOrDefault(false)

    /** Favoritar no Onda curte na conta (e desfavoritar descurte). Em segundo plano, sem travar a interface. */
    fun syncLike(videoId: String, liked: Boolean) {
        if (!AccountStore.isSignedIn) return
        scope.launch { runCatching { OnlineCatalog.setLiked(videoId, liked) } }
    }
}
