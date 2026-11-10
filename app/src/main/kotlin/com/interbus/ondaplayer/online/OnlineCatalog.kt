package com.interbus.ondaplayer.online

/**
 * Um catálogo só para o app inteiro: a sessão anônima (visitorData) e o cliente HTTP são
 * reaproveitados entre busca, álbuns, Home e restauração, em vez de um por tela.
 */
internal object OnlineCatalog {
    private val shared: MusicCatalog by lazy { MusicCatalog() }

    /** Uma alça que as telas podem "fechar" sem derrubar o catálogo compartilhado. */
    fun handle(): CatalogSource = object : CatalogSource {
        override suspend fun search(query: String, filter: CatalogFilter, continuation: String?) = shared.search(query, filter, continuation)
        override suspend fun browse(id: String, continuation: String?) = shared.browse(id, continuation)
        override fun close() = Unit
    }

    suspend fun browse(id: String, continuation: String? = null): CatalogPage = shared.browse(id, continuation)
    suspend fun search(query: String, filter: CatalogFilter, continuation: String? = null): CatalogPage = shared.search(query, filter, continuation)

    // ── Conta ──
    suspend fun library(id: String, continuation: String? = null): CatalogPage = shared.library(id, continuation)
    suspend fun createPlaylist(title: String): String? = shared.createPlaylist(title)
    suspend fun addToPlaylist(playlistId: String, videoId: String): Boolean = shared.addToPlaylist(playlistId, videoId)
    suspend fun setLiked(videoId: String, liked: Boolean): Boolean = shared.setLiked(videoId, liked)
    suspend fun account(): com.interbus.ondaplayer.data.OndaAccount? = shared.account()
}
