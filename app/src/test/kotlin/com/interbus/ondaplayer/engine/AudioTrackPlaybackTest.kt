package com.interbus.ondaplayer.engine

import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.interbus.ondaplayer.data.LabsConfig
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.data.ReverbSettings
import com.interbus.ondaplayer.data.CrossfeedSettings
import com.interbus.ondaplayer.playback.PlaybackService
import java.io.File
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicBoolean
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAudioTrack

/** Real Media3/decoder/provider; AudioTrack is simulated by Robolectric, never hardware. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class AudioTrackPlaybackTest {
    @Test(timeout=60000) fun playPauseSeekRapidTrackChangesAndContinuousPlaybackUseAudioTrack() {
        val context=RuntimeEnvironment.getApplication()
        OndaSettings::class.java.getDeclaredField("ready").apply { isAccessible=true }.setBoolean(OndaSettings,false)
        OndaSettings.init(context); OndaSettings.updateLabs { LabsConfig(gains=List(10){3f},reverb=ReverbSettings(enabled=true),crossfeed=CrossfeedSettings(enabled=true)) }
        OndaEngine.enabled=true; OndaEngine.failedThisSession=false
        val files=listOf("recovery-16-44100", "recovery-24-48000").map { name ->
            File(context.cacheDir,"$name.flac").apply { writeBytes(AudioTrackPlaybackTest::class.java.getResourceAsStream("/flac/$name.flac")!!.use { it.readBytes() }) }
        }
        val bytesWritten=AtomicInteger()
        val rates=ConcurrentHashMap.newKeySet<Int>()
        val valid=AtomicBoolean(true)
        val listener=ShadowAudioTrack.OnAudioDataWrittenListener { _, bytes, format ->
            bytesWritten.addAndGet(bytes.size); rates.add(format.sampleRate)
            val pcm=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            if(format.encoding==android.media.AudioFormat.ENCODING_PCM_FLOAT) {
                while(pcm.remaining()>=4) {val value=pcm.float;if(!value.isFinite() || kotlin.math.abs(value)>1.000001f) valid.set(false)}
            }
        }
        ShadowAudioTrack.addAudioDataListener(listener)
        // No Activity is created: controls and audio live in the production service.
        val service=Robolectric.buildService(PlaybackService::class.java).create()
        val player=PlaybackService.exo!!
        fun await(label:String, predicate:()->Boolean) {
            val deadline=System.nanoTime()+10_000_000_000L
            while(!predicate() && System.nanoTime()<deadline) {
                player.playerError?.let { throw AssertionError(label,it) }
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
                Thread.sleep(2) // Allow the real Media3/decoder worker threads to run.
            }
            assertNull(player.playerError)
            assertTrue("Timed out: $label (state=${player.playbackState})",predicate())
        }
        try {
            player.volume=0.02f
            player.setMediaItems(files.map { MediaItem.fromUri(android.net.Uri.fromFile(it)) })
            player.prepare()
            await("prepared while paused") { player.playbackState==Player.STATE_READY }
            assertFalse(player.isPlaying)
            player.play(); await("play") { player.isPlaying }
            service.get().onTaskRemoved(android.content.Intent())
            assertFalse(shadowOf(service.get()).isStoppedBySelf)
            player.pause(); await("pause") { !player.isPlaying }
            for(position in listOf(800L,200L,900L,0L)) {
                player.seekTo(position)
                await("seek $position") { player.playbackState==Player.STATE_READY && player.currentPosition==position }
            }
            repeat(10) { index ->
                val track=index%2
                player.seekTo(track,0L)
                await("switch $track") { player.playbackState==Player.STATE_READY && player.currentMediaItemIndex==track }
            }
            player.seekTo(0,0L); player.play()
            await("continuous playback across both formats") { player.playbackState==Player.STATE_ENDED }
            assertTrue(bytesWritten.get()>0)
            assertEquals(setOf(44100,48000),rates)
            assertFalse(OndaEngine.failedThisSession)
            assertTrue("AudioTrack capture must remain finite/bounded with all effects",valid.get())
        } finally {
            service.destroy(); ShadowAudioTrack.removeAudioDataListener(listener); files.forEach { it.delete() }
            assertNull(PlaybackService.exo)
        }
    }
}
