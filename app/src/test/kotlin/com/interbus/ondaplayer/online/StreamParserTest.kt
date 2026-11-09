package com.interbus.ondaplayer.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class StreamParserTest {
    private val ua = "test-agent"

    @Test fun prefersDirectAacAudioAndReadsExpiryFromTheUrl() {
        val json = """
            {"playabilityStatus":{"status":"OK"},
             "videoDetails":{"videoId":"dQw4w9WgXcQ","title":"Faixa","author":"Banda - Topic","lengthSeconds":"213"},
             "streamingData":{"expiresInSeconds":"21540","adaptiveFormats":[
               {"itag":137,"mimeType":"video/mp4; codecs=\"avc1\"","bitrate":4000000,"url":"https://r1.example/video"},
               {"itag":251,"mimeType":"audio/webm; codecs=\"opus\"","bitrate":140000,"url":"https://r1.example/opus?expire=1700000000&x=1"},
               {"itag":140,"mimeType":"audio/mp4; codecs=\"mp4a.40.2\"","bitrate":130000,"approxDurationMs":"213120","url":"https://r1.example/aac?expire=1700000000&x=2"}
             ]}}
        """.trimIndent()
        val stream = StreamParser.parse(json, "dQw4w9WgXcQ", ua, nowMs = 1_000L)
        assertEquals("https://r1.example/aac?expire=1700000000&x=2", stream.url)
        assertEquals("audio/mp4", stream.mimeType)
        assertEquals(130000, stream.bitrate)
        assertEquals(1_700_000_000_000L, stream.expiresAtMs)
        assertEquals(213_120L, stream.durationMs)
        assertEquals("Faixa", stream.title)
        assertEquals(ua, stream.userAgent)
    }

    @Test fun fallsBackToTheBestAudioWhenPreferredItagsAreMissing() {
        val json = """
            {"playabilityStatus":{"status":"OK"},"videoDetails":{"videoId":"dQw4w9WgXcQ","lengthSeconds":"100"},
             "streamingData":{"adaptiveFormats":[
               {"itag":999,"mimeType":"audio/webm","bitrate":64000,"url":"https://r1.example/low"},
               {"itag":998,"mimeType":"audio/webm","bitrate":160000,"url":"https://r1.example/high"},
               {"itag":997,"mimeType":"audio/webm","bitrate":999999,"signatureCipher":"s=abc"}
             ]}}
        """.trimIndent()
        val stream = StreamParser.parse(json, "dQw4w9WgXcQ", ua, nowMs = 5_000L)
        assertEquals("https://r1.example/high", stream.url)
        assertEquals(100_000L, stream.durationMs)
        assertEquals(5_000L + 3_600_000L, stream.expiresAtMs)
    }

    @Test fun reportsUnplayableVideosWithTheServerReason() {
        val json = """{"playabilityStatus":{"status":"UNPLAYABLE","reason":"Este vídeo não está disponível"}}"""
        val failure = assertThrows(OnlineStreamException::class.java) { StreamParser.parse(json, "dQw4w9WgXcQ", ua, 0L) }
        assertEquals("Este vídeo não está disponível", failure.message)
    }

    @Test fun refusesCipheredOnlyResponsesAndWrongVideos() {
        val ciphered = """{"playabilityStatus":{"status":"OK"},"videoDetails":{"videoId":"dQw4w9WgXcQ"},
            "streamingData":{"adaptiveFormats":[{"itag":140,"mimeType":"audio/mp4","signatureCipher":"s=x&url=y"}]}}"""
        assertThrows(OnlineStreamException::class.java) { StreamParser.parse(ciphered, "dQw4w9WgXcQ", ua, 0L) }
        val other = """{"playabilityStatus":{"status":"OK"},"videoDetails":{"videoId":"other_video"},
            "streamingData":{"adaptiveFormats":[{"itag":140,"mimeType":"audio/mp4","url":"https://r1.example/a"}]}}"""
        assertThrows(OnlineStreamException::class.java) { StreamParser.parse(other, "dQw4w9WgXcQ", ua, 0L) }
    }
}
