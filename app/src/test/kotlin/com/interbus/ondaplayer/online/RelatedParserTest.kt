package com.interbus.ondaplayer.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RelatedParserTest {
    @Test fun readsTheRadioPanelWithMetadataAndContinuation() {
        val json = """
        {"contents":{"singleColumnMusicWatchNextResultsRenderer":{"tabbedRenderer":{"watchNextTabbedResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"musicQueueRenderer":{"content":{"playlistPanelRenderer":{
          "playlistId":"RDAMVMdQw4w9WgXcQ",
          "contents":[
            {"playlistPanelVideoRenderer":{"videoId":"dQw4w9WgXcQ","title":{"runs":[{"text":"Semente"}]},"longBylineText":{"runs":[{"text":"Banda"}]},"lengthText":{"runs":[{"text":"3:33"}]}}},
            {"playlistPanelVideoRenderer":{"videoId":"abcdefghijk","title":{"runs":[{"text":"Relacionada 1"}]},
              "longBylineText":{"runs":[{"text":"Outra Banda","navigationEndpoint":{"browseEndpoint":{"browseId":"UC_outra"}}},{"text":" • "},{"text":"Disco X","navigationEndpoint":{"browseEndpoint":{"browseId":"MPREb_x"}}},{"text":" • "},{"text":"2001"}]},
              "lengthText":{"runs":[{"text":"4:05"}]},"thumbnail":{"thumbnails":[{"url":"https://lh3.googleusercontent.com/a=w60-h60-l90-rj"},{"url":"https://lh3.googleusercontent.com/a=w120-h120-l90-rj"}]}}},
            {"automixPreviewVideoRenderer":{"content":{"automixPlaylistVideoRenderer":{"navigationEndpoint":{"watchPlaylistEndpoint":{"playlistId":"RDAMVMdQw4w9WgXcQ","params":"wAEB"}}}}}},
            {"playlistPanelVideoRenderer":{"videoId":"abcdefghijk","title":{"runs":[{"text":"Duplicada"}]}}},
            {"playlistPanelVideoRenderer":{"videoId":"bad id","title":{"runs":[{"text":"Inválida"}]}}}
          ],
          "continuations":[{"nextRadioContinuationData":{"continuation":"CONT123"}}]
        }}}}}}]}}}}}
        """.trimIndent()
        val page = RelatedParser.parse(json, exclude = "dQw4w9WgXcQ")
        assertEquals(listOf("abcdefghijk"), page.tracks.map { it.videoId })
        val t = page.tracks.single()
        assertEquals("Relacionada 1", t.title)
        assertEquals("Outra Banda", t.artist)
        assertEquals("Disco X", t.album)
        assertEquals(245_000L, t.durationMs)
        assertEquals("https://lh3.googleusercontent.com/a=w544-h544-l90-rj", t.thumbnailUrl)
        assertEquals("RDAMVMdQw4w9WgXcQ", page.playlistId)
        assertEquals("CONT123", page.continuation)
    }

    @Test fun toleratesEmptyOrUnexpectedBodies() {
        assertTrue(RelatedParser.parse("{}").tracks.isEmpty())
        assertTrue(RelatedParser.parse("[]").tracks.isEmpty())
    }
}
