package com.interbus.ondaplayer.engine
import org.junit.Assert.*
import org.junit.Test
class PlaybackSpeedTest {
    @Test fun speedIsBoundedAndRecoversFromInvalidPreferences() {
        assertEquals(1f, PlaybackSpeed.sanitize(Float.NaN), 0f)
        assertEquals(1f, PlaybackSpeed.sanitize(Float.POSITIVE_INFINITY), 0f)
        assertEquals(0.5f, PlaybackSpeed.sanitize(-3f), 0f)
        assertEquals(2f, PlaybackSpeed.sanitize(4f), 0f)
    }
    @Test fun bitPerfectAlwaysReturnsNormalSpeed() {
        for(speed in listOf(0.5f,0.75f,1f,1.5f,2f,Float.NaN)) assertEquals(1f,PlaybackSpeed.effective(speed,true),0f)
        assertEquals(0.75f,PlaybackSpeed.effective(0.75f,false),0f)
    }
}
