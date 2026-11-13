package com.interbus.ondaplayer.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class LyricsParsingTest {

    @Test fun plainLrcHasLinesButNoWordTiming() {
        val l = LrcParser.parse("[00:01.00]Primeira linha\n[00:04.50]Segunda linha", "t")
        assertTrue(l.isSynced)
        assertFalse(l.hasWordTiming)
        assertEquals(listOf(1_000L, 4_500L), l.synced.map { it.timeMs })
        assertEquals("Segunda linha", l.synced[1].text)
    }

    @Test fun enhancedLrcKeepsEachWordAndItsTime() {
        val l = LrcParser.parse("[00:12.40]<00:12.40>Que <00:12.90>a <00:13.20>noite <00:14.00>", "t")
        assertTrue(l.hasWordTiming)
        val line = l.synced.single()
        assertEquals("Que a noite", line.text)
        assertEquals(listOf("Que ", "a ", "noite "), line.words.map { it.text })
        assertEquals(listOf(12_400L, 12_900L, 13_200L), line.words.map { it.timeMs })
    }

    @Test fun syllablesStayGluedTogether() {
        val line = LrcParser.parse("[00:01.00]<00:01.00>Pa<00:01.30>la<00:01.60>vra", "t").synced.single()
        assertEquals("Palavra", line.text)
        assertEquals("Palavra", line.words.joinToString("") { it.text })
        assertEquals(3, line.words.size)
    }

    @Test fun offsetMovesWordsTogetherWithTheLine() {
        val line = LrcParser.parse("[offset:+500]\n[00:02.00]<00:02.00>Oi <00:02.50>mundo", "t").synced.single()
        assertEquals(1_500L, line.timeMs)
        assertEquals(listOf(1_500L, 2_000L), line.words.map { it.timeMs })
    }

    @Test fun repeatedChorusDropsAbsoluteWordTimes() {
        val l = LrcParser.parse("[00:10.00][01:10.00]<00:10.00>Refrão <00:10.50>aqui", "t")
        assertEquals(2, l.synced.size)
        assertTrue(l.synced.all { it.words.isEmpty() && it.text == "Refrão aqui" })
    }

    @Test fun ttmlReadsWordsSpacesAndSkipsBackgroundVocals() {
        val xml = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata"><body><div>
              <p begin="00:12.400" end="00:15.000"><span begin="00:12.400" end="00:12.900">Que</span> <span begin="00:12.900" end="00:13.200">a</span> <span begin="00:13.200" end="00:14.000">noi</span><span begin="00:13.600" end="00:14.000">te</span><span ttm:role="x-bg"><span begin="00:14.000" end="00:14.500">(uh)</span></span></p>
              <p begin="1:05.5" end="1:08">Linha sem spans</p>
            </div></body></tt>
        """.trimIndent()
        assertTrue(TtmlParser.looksLikeTtml(xml))
        val l = assertNotNullAndGet(TtmlParser.parse(xml, "t"))
        assertEquals(2, l.synced.size)
        val first = l.synced[0]
        assertEquals("Que a noite", first.text)
        assertEquals(listOf(12_400L, 12_900L, 13_200L, 13_600L), first.words.map { it.timeMs })
        assertEquals(65_500L, l.synced[1].timeMs)
        assertTrue(l.synced[1].words.isEmpty())
    }

    @Test fun ttmlLineWithoutBeginUsesItsFirstWord() {
        val xml = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" itunes:timing="Word"><body><div>
              <p><span begin="00:03.200" end="00:03.600">Olha</span> <span begin="00:03.600" end="00:04.100">só</span></p>
            </div></body></tt>
        """.trimIndent()
        val line = assertNotNullAndGet(TtmlParser.parse(xml, "t")).synced.single()
        assertEquals(3_200L, line.timeMs)
        assertEquals("Olha só", line.text)
        assertEquals(listOf(3_200L, 3_600L), line.words.map { it.timeMs })
    }

    @Test fun videoTitlesLoseOnlyTheVideoNoise() {
        assertEquals("Blinding Lights", OnlineTitles.cleanTitle("Blinding Lights (Official Video)"))
        assertEquals("Evidências", OnlineTitles.cleanTitle("Evidências [Clipe Oficial]"))
        assertEquals("Song (feat. Ana)", OnlineTitles.cleanTitle("Song (feat. Ana) (Lyric Video)"))
        assertEquals("Hey Jude (Remastered 2015)", OnlineTitles.cleanTitle("Hey Jude (Remastered 2015)"))
    }

    private fun <T> assertNotNullAndGet(v: T?): T {
        assertNotNull(v)
        return v!!
    }
}
