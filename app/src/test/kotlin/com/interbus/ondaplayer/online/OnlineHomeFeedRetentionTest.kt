package com.interbus.ondaplayer.online

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class OnlineHomeFeedRetentionTest {
    @Test
    fun keepsVisibleShelvesUntilWarmRefreshFinishes() = runBlocking {
        OnlineHomeFeed.refresh(force = true, source = source { page("Antes") })
        OnlineHomeFeed.refresh(force = true, source = source { cursor ->
            assertEquals(listOf("Antes"), visibleTitles())
            if (cursor == null) page("Primeira página", "next") else page("Segunda página")
        })
        assertEquals(listOf("Primeira página", "Segunda página"), visibleTitles())
    }

    private fun visibleTitles() = OnlineHomeFeed.state.value.feed?.sections.orEmpty().map { it.title }

    private fun page(title: String, continuation: String? = null) = CatalogPage(
        items = emptyList(),
        continuation = continuation,
        sections = listOf(CatalogSection(title, listOf(CatalogItem(title, CatalogKind.ALBUM, title, "")))),
    )

    private fun source(load: (String?) -> CatalogPage) = object : CatalogSource {
        override suspend fun browse(id: String, continuation: String?) = load(continuation)
        override suspend fun search(query: String, filter: CatalogFilter, continuation: String?) = error("Busca inesperada")
        override fun close() = Unit
    }
}
