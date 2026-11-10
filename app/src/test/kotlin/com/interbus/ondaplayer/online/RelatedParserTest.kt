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

class CounterpartParserTest {
    @Test fun readsTheSongVersionOfABlockedMusicVideo() {
        val json = """
        {"contents":{"playlistPanelRenderer":{"contents":[
          {"playlistPanelVideoWrapperRenderer":{
            "primaryRenderer":{"playlistPanelVideoRenderer":{"videoId":"vx2u5uUu3DE","title":{"runs":[{"text":"It's My Life"}]},"longBylineText":{"runs":[{"text":"Bon Jovi"}]}}},
            "counterpart":[{"counterpartRenderer":{"playlistPanelVideoRenderer":{"videoId":"abcdefghijk","title":{"runs":[{"text":"It's My Life"}]},"longBylineText":{"runs":[{"text":"Bon Jovi"}]}}},"segmentMap":{}}]
          }},
          {"playlistPanelVideoRenderer":{"videoId":"zyxwvutsrqp","title":{"runs":[{"text":"Livin' On A Prayer"}]},"longBylineText":{"runs":[{"text":"Bon Jovi"}]}}}
        ]}}}
        """.trimIndent()
        val page = RelatedParser.parse(json, exclude = "vx2u5uUu3DE")
        assertEquals("abcdefghijk", page.counterparts["vx2u5uUu3DE"])
        assertEquals("vx2u5uUu3DE", page.counterparts["abcdefghijk"])
        // A versão "música" da mesma gravação não aparece como outra relacionada.
        assertEquals(listOf("zyxwvutsrqp"), page.tracks.map { it.videoId })
    }

    @Test fun noCounterpartWhenTheCatalogDoesNotProvideOne() {
        val json = """{"contents":{"playlistPanelRenderer":{"contents":[{"playlistPanelVideoRenderer":{"videoId":"zyxwvutsrqp","title":{"runs":[{"text":"X"}]}}}]}}}"""
        assertTrue(RelatedParser.parse(json).counterparts.isEmpty())
    }
}

class SameRecordingTest {
    private val video = OnlineTrack("vx2u5uUu3DE", "Bon Jovi - It's My Life (Official Music Video)", "Bon Jovi", durationMs = 226_000)

    @Test fun findsTheSongVersionOnlyWithTheSameTitleAndArtist() {
        val self = OnlineTrack("vx2u5uUu3DE", "It's My Life (Official Music Video)", "Bon Jovi - Topic", durationMs = 226_000)
        val candidates = listOf(
            OnlineTrack("aaaaaaaaaaa", "It's My Life", "No Doubt", durationMs = 226_000),     // outro artista
            OnlineTrack("bbbbbbbbbbb", "Livin' On A Prayer", "Bon Jovi", durationMs = 249_000), // outra música
            OnlineTrack("eeeeeeeeeee", "It's My Life (Live)", "Bon Jovi", durationMs = 226_000), // outra gravação
            OnlineTrack("ccccccccccc", "It's My Life", "Bon Jovi", durationMs = 400_000),
            OnlineTrack("ddddddddddd", "It's My Life", "Bon Jovi", durationMs = 224_000),     // a mais próxima
        )
        assertEquals("ddddddddddd", OnlineCounterpart.sameRecording(self, candidates)?.videoId)
    }

    @Test fun musicVideoWithLongIntroAndArtistPrefixStillFindsTheSong() {
        // Videoclipe de 4:28 com "Artista - " no título; a música tem 3:44.
        val clip = OnlineTrack("vx2u5uUu3DE", "Bon Jovi - It's My Life (Official Music Video)", "Bon Jovi", durationMs = 268_000)
        val song = OnlineTrack("ddddddddddd", "It's My Life", "Bon Jovi", durationMs = 224_000)
        assertEquals("ddddddddddd", OnlineCounterpart.sameRecording(clip, listOf(song))?.videoId)
    }

    @Test fun noExactMatchMeansNoSubstitute() {
        val candidates = listOf(OnlineTrack("bbbbbbbbbbb", "Livin' On A Prayer", "Bon Jovi"))
        assertEquals(null, OnlineCounterpart.sameRecording(video, candidates))
    }
}
