package com.interbus.ondaplayer

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Random

/** Objetivo 2: TrackInfo lê o JSON exatamente como os optString/optDouble que substituiu. Robolectric = org.json real do Android. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class TrackInfoTest {
    @Test fun matchesTheJavaExpressionsItReplaced() {
        val random = Random(7)
        val texts = arrayOf<Any?>(null, JSONObject.NULL, "", "Vendavais", " Shirley ", 42, true)
        val durations = arrayOf<Any?>(null, JSONObject.NULL, 0, 245, 245.4, -3, "180", "abc", Double.MAX_VALUE, 1e-9)
        repeat(800) {
            val json = JSONObject()
            fun maybe(key: String, values: Array<Any?>) { val v = values[random.nextInt(values.size)]; if (v != null) json.put(key, v) }
            maybe("title", texts); maybe("artist", texts); maybe("album", texts); maybe("duration", durations)
            json.put("id", "t$it")
            val info = TrackInfo.from(json)
            assertEquals(json.optString("title", "Onda Player"), info.titleOr("Onda Player"))
            assertEquals(json.optString("title", "Sua música"), info.titleOr("Sua música"))
            assertEquals(json.optString("artist"), info.artistOr(""))
            assertEquals(json.optString("album"), info.albumOr(""))
            assertEquals((json.optDouble("duration", 0.0) * 1000).toLong(), info.durationMs)
            assertEquals((json.optDouble("duration", 0.0) * 1000).toLong(), TrackInfo.durationMs(json))
            assertEquals("t$it", info.id)
        }
        assertEquals(0L, TrackInfo.durationMs(null))
        assertEquals("Onda Player", TrackInfo.from(null).titleOr("Onda Player"))
    }

    @Test fun dataClassKeepsEqualityAndCopy() {
        val a = TrackInfo.from(JSONObject().put("id", "x").put("title", "A").put("duration", 61.2).put("format", "FLAC").put("bitDepth", 24).put("sampleRate", 96000).put("channels", 2))
        val b = TrackInfo.from(JSONObject(a.toString().let { "{\"id\":\"x\",\"title\":\"A\",\"duration\":61.2,\"format\":\"FLAC\",\"bitDepth\":24,\"sampleRate\":96000,\"channels\":2}" }))
        assertEquals(a, b)
        assertEquals("B", a.copy(title = "B").title)
        assertEquals("1:01", a.durationLabel())
        assertEquals("FLAC · 24 bits · 96 kHz · 2 canais", a.formatLabel())
        assertFalse(a.video)
        assertTrue(TrackInfo.from(JSONObject().put("id", "v").put("video", true)).video)
    }

    @Test fun audioTextMatchesTheWebInterface() {
        assertEquals("44,1 kHz", AudioText.khz(44100)); assertEquals("48 kHz", AudioText.khz(48000)); assertEquals("96 kHz", AudioText.khz(96000))
        assertEquals("88,2 kHz", AudioText.khz(88200)); assertEquals("11 kHz", AudioText.khz(11025)); assertEquals("", AudioText.khz(0))
        assertEquals("0:00", AudioText.clock(-5)); assertEquals("4:05", AudioText.clock(245_000)); assertEquals("1:02:05", AudioText.clock(3_725_000))
        assertEquals("0:01", AudioText.clock(500)); assertEquals("MP3 · 44,1 kHz", AudioText.formatLabel("MP3", 0, 44100, 0))
        assertEquals("1 canal", AudioText.formatLabel(" ", 0, 0, 1))
    }
}
