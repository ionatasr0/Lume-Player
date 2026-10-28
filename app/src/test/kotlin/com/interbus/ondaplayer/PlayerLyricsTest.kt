package com.interbus.ondaplayer
import org.junit.Assert.*
import org.junit.Test
class PlayerLyricsTest {
 @Test fun syncAndSeek(){val l=PlayerLyrics.parse("[00:01.5]A\n[00:03.00][00:05]B");assertEquals(listOf(1500L,3000L,5000L),l.map{it.time});assertEquals(2,PlayerLyrics.active(l,6000));assertEquals(0,PlayerLyrics.active(l,1700));assertEquals(-1,PlayerLyrics.active(l,0))}
 @Test fun offset(){assertEquals(1200L,PlayerLyrics.parse("[offset:-200]\n[00:01]A")[0].time)}
 @Test fun plainAndMissing(){assertTrue(PlayerLyrics.parse("").isEmpty());assertEquals("hello",PlayerLyrics.parse("hello")[0].text);assertEquals(-1,PlayerLyrics.active(PlayerLyrics.parse("hello"),10000))}
}
