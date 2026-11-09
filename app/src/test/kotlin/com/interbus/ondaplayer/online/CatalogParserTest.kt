package com.interbus.ondaplayer.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CatalogParserTest {
    @Test fun readsMusicSearchAndCatalogItems() {
        val json = """
            {
              "contents":{"tabbedSearchResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[
                {"musicShelfRenderer":{"contents":[
                  {"musicResponsiveListItemRenderer":{
                    "flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Faixa"}]}}},
                    {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Banda"},{"text":" · "},{"text":"Disco"}]}}}],
                    "playlistItemData":{"videoId":"dQw4w9WgXcQ"}
                  }},
                  {"musicResponsiveListItemRenderer":{
                    "title":{"runs":[{"text":"Disco","navigationEndpoint":{"browseEndpoint":{"browseId":"MPREb_abc"}}}]}
                  }},
                  {"musicTwoRowItemRenderer":{
                    "title":{"runs":[{"text":"Banda"}]},"navigationEndpoint":{"browseEndpoint":{"browseId":"UC_abcdef"}}
                  }},
                  {"musicResponsiveListItemRenderer":{
                    "title":{"simpleText":"Minha playlist"},"navigationEndpoint":{"browseEndpoint":{"browseId":"VLPLabcdefghijklm"}}
                  }}
                ],"continuations":[{"nextContinuationData":{"continuation":"page-2"}}]}}
              ]}}}}]}}
            }
        """.trimIndent()
        val page = CatalogParser.parse(json)
        assertEquals(listOf(CatalogKind.SONG, CatalogKind.ALBUM, CatalogKind.ARTIST, CatalogKind.PLAYLIST), page.items.map { it.kind })
        assertEquals("Banda · Disco", page.items.first().description)
        assertEquals("page-2", page.continuation)
        assertEquals("dQw4w9WgXcQ", page.items.first().playerSelection()?.videoId)
        assertEquals("PLabcdefghijklm", page.items.last().playerSelection()?.playlistId)
        assertNull(page.items[1].playerSelection())
    }

    @Test fun readsBrowseCarouselAndIgnoresInvalidVideoIds() {
        val json = """
            {"contents":{"sectionListRenderer":{"contents":[{"musicCarouselShelfRenderer":{"contents":[
              {"musicTwoRowItemRenderer":{"title":{"simpleText":"Boa"},"navigationEndpoint":{"watchEndpoint":{"videoId":"dQw4w9WgXcQ"}}}},
              {"musicTwoRowItemRenderer":{"title":{"simpleText":"Ruim"},"navigationEndpoint":{"watchEndpoint":{"videoId":"bad?id"}}}}
            ]}}]}}}
        """.trimIndent()
        assertEquals(listOf("Boa"), CatalogParser.parse(json).items.map { it.title })
    }

    @Test fun readsContinuationAndDeduplicatesRows() {
        val item = """{"musicResponsiveListItemRenderer":{"title":{"simpleText":"Faixa"},"playlistItemData":{"videoId":"dQw4w9WgXcQ"}}}"""
        val json = """
            {"onResponseReceivedActions":[{"appendContinuationItemsAction":{"continuationItems":[
              $item,$item,{"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"cursor"}}}}
            ]}}]}
        """.trimIndent()
        val page = CatalogParser.parse(json)
        assertEquals(1, page.items.size)
        assertEquals("cursor", page.continuation)
    }

    @Test(expected = IllegalStateException::class)
    fun unexpectedPayloadIsNotReportedAsAnEmptyCatalog() {
        CatalogParser.parse("""{"responseContext":{}}""")
    }
}
