package com.interbus.ondaplayer

import android.app.Activity
import android.os.Looper
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class MusicFileMenuTest {
    @Test fun menuDeletionUsesTheExistingActivityWithoutOpeningItsEditor() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        assertTrue(OndaMusicFileActivity.deleteFromMenu(activity, """{"id":"device-1","title":"Faixa.flac"}""", "dark"))
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val intent = Shadows.shadowOf(activity).nextStartedActivityForResult.intent
        assertEquals(OndaMusicFileActivity::class.java.name, intent.component!!.className)
        assertTrue(intent.getBooleanExtra(OndaMusicFileActivity.EXTRA_DELETE, false))
        assertTrue(OndaMusicFileActivity.open(activity, """{"id":"device-1"}""", "dark"))
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertFalse(Shadows.shadowOf(activity).nextStartedActivityForResult.intent.getBooleanExtra(OndaMusicFileActivity.EXTRA_DELETE, false))
        activity.finish()
    }
    @Test fun invalidPayloadNeverLaunchesDeletion() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        for (payload in listOf("bad", "{}", """{"id":"device-1","demo":true}""", """{"id":"device-1","video":true}"""))
            assertFalse(OndaMusicFileActivity.deleteFromMenu(activity, payload, "dark"))
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertNull(Shadows.shadowOf(activity).nextStartedActivityForResult)
        activity.finish()
    }
}
