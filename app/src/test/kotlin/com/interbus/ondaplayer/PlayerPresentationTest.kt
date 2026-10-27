package com.interbus.ondaplayer

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class PlayerPresentationTest {
    private val saved=JSONObject("""{"id":"saved","title":"Faixa salva","duration":200}""")
    @Test fun closedServiceRestoresIdentityAndTimesWithoutInventingPlayback(){
        val value=PlayerPresentation.read(JSONObject(),JSONArray(),saved,JSONArray().put(saved),12000,200000)
        assertEquals("saved",value.snapshot.optString("id"))
        assertEquals("Faixa salva",value.track.optString("title"))
        assertEquals(12.0,value.snapshot.optDouble("position"),0.0)
        assertEquals(200.0,value.snapshot.optDouble("duration"),0.0)
        assertFalse(value.snapshot.optBoolean("playing"))
    }
    @Test fun newLiveIdentityNeverUsesMetadataFromAnOlderBookmark(){
        val live=JSONObject("""{"id":"live","playing":true,"position":4,"duration":180}""")
        val value=PlayerPresentation.read(live,JSONArray(),saved,JSONArray().put(saved),12000,200000)
        assertEquals("live",value.track.optString("id"))
        assertEquals("",value.track.optString("title"))
        assertEquals(180.0,value.snapshot.optDouble("duration"),0.0)
        assertTrue(value.snapshot.optBoolean("playing"))
    }
    @Test fun realQueueMetadataFillsBufferingDurationWithoutMutatingInputs(){
        val live=JSONObject("""{"id":"live","buffering":true,"duration":0}""")
        val track=JSONObject("""{"id":"live","title":"Nova faixa","duration":90}""")
        val value=PlayerPresentation.read(live,JSONArray().put(track),saved,JSONArray(),0,200000)
        assertEquals("Nova faixa",value.track.optString("title"))
        assertEquals(90.0,value.snapshot.optDouble("duration"),0.0)
        assertEquals(0.0,live.optDouble("duration"),0.0)
        assertEquals("saved",saved.optString("id"))
    }
}
