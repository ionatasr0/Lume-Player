package com.interbus.ondaplayer.flow

import android.content.Context
import com.interbus.ondaplayer.data.OnlineStore
import com.interbus.ondaplayer.playback.ResumeStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class FlowPersistenceTest {
    private val context get() = RuntimeEnvironment.getApplication() as Context

    @Test fun queueRestoresWithTheAutomaticMarksAfterRestart() {
        OnlineStore.init(context)
        OnlineStore.remember((1..4).map { onlineTrack(it) })
        val ids = (1..4).map { onlineTrack(it).mediaId }
        ResumeStore.saveQueue(context, ids, index = 1, positionMs = 3_000, shuffle = false, auto = listOf(2, 3))
        val saved = ResumeStore.load(context)!!
        assertEquals(ids, saved.items.map { it.mediaId })
        assertEquals(listOf(false, false, true, true), saved.items.map(FlowQueueTag::isAuto))
        assertEquals(1, saved.index)
        // Itens inválidos saem e as marcas acompanham as posições certas.
        ResumeStore.saveQueue(context, listOf("lixo") + ids, index = 2, positionMs = 0, shuffle = false, auto = listOf(3, 4))
        assertEquals(listOf(false, false, true, true), ResumeStore.load(context)!!.items.map(FlowQueueTag::isAuto))
    }

    @Test fun settingsAndProfileSurviveReinit() {
        FlowStore.init(context)
        FlowStore.setEnabled(false)
        FlowStore.setWindowSize(99)
        FlowStore.record(FlowEvent.Favorited(FlowTrack.of(onlineTrack(1, "Banda"))))
        val prefs = context.getSharedPreferences("onda_flow", Context.MODE_PRIVATE)
        assertEquals(false, prefs.getBoolean("enabled", true))
        assertEquals(FlowSettings.MAX_WINDOW, prefs.getInt("window", 0))
        assertTrue(prefs.getString("profile", "")!!.contains("banda"))
        assertTrue(FlowStore.profile.value.artistAffinity("banda") > 0)
        FlowStore.resetProfile()
        assertEquals(0.0, FlowStore.profile.value.artistAffinity("banda"), 1e-9)
        FlowStore.setEnabled(true)
    }
}
