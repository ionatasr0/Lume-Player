package com.interbus.ondaplayer.online

/**
 * Um catálogo só para o app inteiro: a sessão anônima (visitorData) e o cliente HTTP são
 * reaproveitados entre busca, álbuns, Home e restauração, em vez de um por tela.
 */
internal object OnlineCatalog {
    private val shared: CatalogSource by lazy { MusicCatalog() }

    /** Uma alça que as telas podem "fechar" sem derrubar o catálogo compartilhado. */
    fun handle(): CatalogSource = object : CatalogSource {
        override suspend fun search(query: String, filter: CatalogFilter, continuation: String?) = shared.search(query, filter, continuation)
        override suspend fun browse(id: String, continuation: String?) = shared.browse(id, continuation)
        override fun close() = Unit
    }

    suspend fun browse(id: String, continuation: String? = null): CatalogPage = shared.browse(id, continuation)
    suspend fun search(query: String, filter: CatalogFilter, continuation: String? = null): CatalogPage = shared.search(query, filter, continuation)
}
