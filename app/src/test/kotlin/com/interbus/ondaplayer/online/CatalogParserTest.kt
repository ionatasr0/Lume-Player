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

class CatalogParserMetadataTest {
    @Test fun readsThumbnailsArtistAlbumAndDurationForSongs() {
        val json = """
            {"contents":{"sectionListRenderer":{"contents":[{"musicShelfRenderer":{"title":{"runs":[{"text":"Músicas"}]},"contents":[
              {"musicResponsiveListItemRenderer":{
                "thumbnail":{"musicThumbnailRenderer":{"thumbnail":{"thumbnails":[{"url":"https://lh3.googleusercontent.com/abc=w60-h60-l90-rj"}]}}},
                "flexColumns":[
                  {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Lovefool"}]}}},
                  {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[
                    {"text":"Música"},{"text":" • "},
                    {"text":"The Cardigans","navigationEndpoint":{"browseEndpoint":{"browseId":"UC_cardigans"}}},{"text":" • "},
                    {"text":"First Band on the Moon","navigationEndpoint":{"browseEndpoint":{"browseId":"MPREb_moon"}}},{"text":" • "},
                    {"text":"3:16"}]}}}],
                "playlistItemData":{"videoId":"dQw4w9WgXcQ"}
              }},
              {"musicResponsiveListItemRenderer":{
                "flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Faixa 2"}]}}}],
                "fixedColumns":[{"musicResponsiveListItemFixedColumnRenderer":{"text":{"runs":[{"text":"4:05"}]}}}],
                "playlistItemData":{"videoId":"abcdefghijk"}
              }}
            ]}}]}},
             "header":{"musicResponsiveHeaderRenderer":{"title":{"runs":[{"text":"First Band on the Moon"}]},
               "straplineTextOne":{"runs":[{"text":"The Cardigans"}]},"subtitle":{"runs":[{"text":"Álbum"},{"text":" • "},{"text":"1996"}]},
               "thumbnail":{"musicThumbnailRenderer":{"thumbnail":{"thumbnails":[{"url":"https://lh3.googleusercontent.com/cover=w226-h226-l90-rj"}]}}}}}}
        """.trimIndent()
        val page = CatalogParser.parse(json)
        val song = page.items.first()
        org.junit.Assert.assertEquals("https://lh3.googleusercontent.com/abc=w544-h544-l90-rj", song.thumbnail)
        org.junit.Assert.assertEquals("The Cardigans", song.artist)
        org.junit.Assert.assertEquals("First Band on the Moon", song.album)
        org.junit.Assert.assertEquals(196_000L, song.durationMs)
        val track = song.toTrack()!!
        org.junit.Assert.assertEquals("yt:dQw4w9WgXcQ", track.mediaId)
        org.junit.Assert.assertEquals(245_000L, page.items[1].durationMs)
        org.junit.Assert.assertEquals("First Band on the Moon", page.header?.title)
        org.junit.Assert.assertEquals("The Cardigans · Álbum • 1996", page.header?.subtitle)
        org.junit.Assert.assertEquals("https://lh3.googleusercontent.com/cover=w544-h544-l90-rj", page.header?.thumbnail)
        org.junit.Assert.assertEquals(listOf("Músicas"), page.sections.map { it.title })
        org.junit.Assert.assertEquals(2, page.sections.single().items.size)
    }

    @Test fun readsCarouselShelvesWithTitlesForTheHome() {
        val json = """
            {"contents":{"singleColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[
              {"musicCarouselShelfRenderer":{
                "header":{"musicCarouselShelfBasicHeaderRenderer":{"title":{"runs":[{"text":"Em alta","navigationEndpoint":{"browseEndpoint":{"browseId":"FEmusic_charts"}}}]}}},
                "contents":[
                  {"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"Disco X"}]},"subtitle":{"runs":[{"text":"Banda"}]},
                    "thumbnailRenderer":{"musicThumbnailRenderer":{"thumbnail":{"thumbnails":[{"url":"https://i.example/x.jpg"}]}}},
                    "navigationEndpoint":{"browseEndpoint":{"browseId":"MPREb_x"}}}},
                  {"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"Clipe"}]},"navigationEndpoint":{"watchEndpoint":{"videoId":"dQw4w9WgXcQ"}}}}
                ]}},
              {"musicCarouselShelfRenderer":{"header":{"musicCarouselShelfBasicHeaderRenderer":{"title":{"runs":[{"text":"Vazia"}]}}},"contents":[]}}
            ]}}}}]}}}
        """.trimIndent()
        val page = CatalogParser.parse(json)
        org.junit.Assert.assertEquals(listOf("Em alta"), page.sections.map { it.title })
        org.junit.Assert.assertEquals("FEmusic_charts", page.sections.single().browseId)
        org.junit.Assert.assertEquals(listOf(CatalogKind.ALBUM, CatalogKind.SONG), page.sections.single().items.map { it.kind })
        org.junit.Assert.assertEquals("https://i.example/x.jpg", page.sections.single().items.first().thumbnail)
    }
}
