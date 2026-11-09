package com.interbus.ondaplayer.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeSelectionTest {
    @Test fun opensVideoFromCanonicalShortAndMusicLinks() {
        val links = listOf(
            "dQw4w9WgXcQ",
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            "https://youtu.be/dQw4w9WgXcQ?si=abc",
            "https://music.youtube.com/watch?v=dQw4w9WgXcQ",
            "https://www.youtube.com/shorts/dQw4w9WgXcQ",
            "https://www.youtube.com/live/dQw4w9WgXcQ",
        )
        links.forEach { link ->
            assertEquals(link, "https://www.youtube.com/embed/dQw4w9WgXcQ?playsinline=1", YouTubeSelection.parse(link)?.embedUrl)
        }
    }

    @Test fun extractsLinkFromSharedText() {
        assertNotNull(YouTubeSelection.parse("Nome da faixa\n(https://youtu.be/dQw4w9WgXcQ)."))
    }

    @Test fun opensAPlaylistWithOrWithoutAStartingVideo() {
        val playlist = "PLabcdefghijklm"
        val alone = YouTubeSelection.parse("https://music.youtube.com/playlist?list=$playlist")
        val withVideo = YouTubeSelection.parse("https://youtu.be/dQw4w9WgXcQ?list=$playlist")
        assertEquals("https://www.youtube.com/embed?playsinline=1&listType=playlist&list=$playlist", alone?.embedUrl)
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=$playlist", withVideo?.watchUrl)
    }

    @Test fun rejectsUntrustedHostsAndInvalidIdentifiers() {
        val links = listOf(
            "https://youtube.com.evil.example/watch?v=dQw4w9WgXcQ",
            "https://evil.example@youtube.com/watch?v=dQw4w9WgXcQ",
            "https://www.youtube.com:1234/watch?v=dQw4w9WgXcQ",
            "https://www.youtube.com/watch?v=too-short",
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ%26unsafe",
            "https://www.youtube.com/playlist?list=invalid%2Flist",
            "https://www.youtube.com/results?list=PLabcdefghijklm",
            "javascript:https://example.com",
        )
        links.forEach { link -> assertNull(link, YouTubeSelection.parse(link)) }
    }
}
