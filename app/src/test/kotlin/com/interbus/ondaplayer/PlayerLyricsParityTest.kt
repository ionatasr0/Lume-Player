package com.interbus.ondaplayer
import org.json.JSONArray
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class PlayerLyricsParityTest {
 @Test fun nativeParserMatchesApprovedWebDisplayRules(){
  val cases=JSONArray(File(System.getProperty("onda.projectDir"),"tests/fixtures/player-lyrics-parity.json").readText())
  for(i in 0 until cases.length()){
   val case=cases.getJSONObject(i);val expected=case.getJSONArray("lines");val actual=PlayerLyrics.parse(case.getString("input"));assertEquals("case $i",expected.length(),actual.size)
   for(j in actual.indices){val wanted=expected.getJSONObject(j);val line=actual[j];assertEquals(wanted.getString("text"),line.text);assertEquals(if(wanted.isNull("time"))null else kotlin.math.round(wanted.getDouble("time")*1000).toLong(),line.time);assertEquals(if(!wanted.has("rest")||wanted.isNull("rest"))null else kotlin.math.round(wanted.getDouble("rest")*1000).toLong(),line.rest);assertEquals(wanted.optBoolean("gap"),line.gap)}
  }
 }
}
