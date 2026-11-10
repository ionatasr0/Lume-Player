package com.interbus.ondaplayer.online

import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.lifecycle.Lifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoTimeoutException
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.interbus.ondaplayer.MainActivity
import com.interbus.ondaplayer.playback.PlaybackService
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Callable
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

/** Uses the original activity, service, renderer, AudioTrack and MediaSession on a real Android runtime. */
@RunWith(AndroidJUnit4::class)
@OptIn(UnstableApi::class)
class NativeOnlinePlaybackTest {
    @get:Rule val permissions: GrantPermissionRule = GrantPermissionRule.grant(*buildList {
        add(if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE)
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
    }.toTypedArray())

    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private var controller: MediaController? = null
    private var phase = "setup"
    private val errorEvents = mutableListOf<String>()
    private val errorObserver = object : Player.Listener {
        override fun onPlayerError(error: PlaybackException) {
            val causes = generateSequence<Throwable>(error) { it.cause }.take(12).toList()
            val classes = causes.joinToString("|") { it.javaClass.simpleName.replace(Regex("[^A-Za-z0-9_$]"), "_") }
            val http = causes.filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()?.responseCode ?: 0
            val timeout = causes.filterIsInstance<ExoTimeoutException>().firstOrNull()?.timeoutOperation ?: 0
            val category = causes.filterIsInstance<OnlineStreamException>().firstOrNull()?.category ?: "unknown"
            val event = "errorCode=${error.errorCode} index=${PlaybackService.exo?.currentMediaItemIndex ?: -1} " +
                "causes=$classes http=$http timeoutOperation=$timeout streamCategory=$category"
            if (errorEvents.size == 8) errorEvents.removeAt(0)
            errorEvents += event
            println("ONDA_ANDROID_EVENT $event")
        }
    }

    private fun <T> main(block: () -> T): T {
        val task = FutureTask(Callable { block() })
        instrumentation.runOnMainSync(task)
        return task.get(10, TimeUnit.SECONDS)
    }

    private fun await(description: String, timeoutMs: Long = 90_000, condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            if (main(condition)) return
            Thread.sleep(200)
        }
        val code = main { controller?.playerError?.errorCode ?: 0 }
        throw AssertionError("phase=$phase check=$description playerError=$code")
    }

    private fun assertAdvances() {
        val before = main { requireNotNull(controller).currentPosition }
        Thread.sleep(2500)
        main {
            val player = requireNotNull(controller)
            assertTrue("Playback stopped", player.isPlaying)
            assertTrue("Audio clock did not advance", player.currentPosition - before >= 1500)
            val counters = requireNotNull(PlaybackService.exo?.audioDecoderCounters)
            counters.ensureUpdated()
            assertTrue("No rendered audio buffers", counters.renderedOutputBufferCount > 30)
        }
    }

    @Test fun originalPlayerRendersPublicAudioAndPreservesMixedQueue() = exercisePlayer("dQw4w9WgXcQ")

    @Test fun bonJoviPlaysAfterLocalTrack() = exercisePlayer("vx2u5uUu3DE")

    private fun exercisePlayer(nextVideoId: String) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var scenario: ActivityScenario<MainActivity>? = null
        val localFile = silentWav(context)
        try {
            phase = "connect_session"
            scenario = ActivityScenario.launch(MainActivity::class.java)
            val future = main { MediaController.Builder(context,
                SessionToken(context, ComponentName(context, PlaybackService::class.java))).buildAsync() }
            controller = future.get(30, TimeUnit.SECONDS)
            main { PlaybackService.exo!!.addListener(errorObserver) }
            val queue = listOf(
                OnlineTrack("dQw4w9WgXcQ", "Reference", "Public reference").toMediaItem(),
                MediaItem.Builder().setMediaId("424242").setUri(Uri.fromFile(localFile))
                    .setMediaMetadata(MediaMetadata.Builder().setTitle("Local PCM fixture").build()).build(),
                OnlineTrack(nextVideoId, "Next public track", "Public reference").toMediaItem(),
            )
            val ids = queue.map { it.mediaId }
            phase = "reference_audio"
            main { controller!!.setMediaItems(queue, 0, 0); controller!!.prepare(); controller!!.play() }
            await("reference_ready") { controller!!.isPlaying && controller!!.duration > 10_000 }
            assertAdvances()

            phase = "pause_resume"
            main { controller!!.pause() }
            await("paused", 10_000) { !controller!!.isPlaying }
            val pausedAt = main { controller!!.currentPosition }
            Thread.sleep(800)
            assertTrue(main { kotlin.math.abs(controller!!.currentPosition - pausedAt) < 250 })
            main { controller!!.play() }
            await("resumed", 10_000) { controller!!.isPlaying }
            assertAdvances()

            phase = "forward_seek"
            val middle = main { controller!!.duration / 2 }
            main { controller!!.seekTo(middle) }
            await("forward_position") { controller!!.isPlaying && controller!!.currentPosition in middle..middle + 10_000 }
            assertAdvances()
            phase = "backward_seek"
            main { controller!!.seekTo(1000) }
            await("backward_position") { controller!!.isPlaying && controller!!.currentPosition in 1000..10_000 }
            assertAdvances()

            phase = "next_and_local_audio"
            main { controller!!.seekToNextMediaItem() }
            await("local_ready", 30_000) { controller!!.currentMediaItemIndex == 1 && controller!!.isPlaying }
            phase = "automatic_next_online"
            await("automatic_next") { controller!!.currentMediaItemIndex == 2 && controller!!.isPlaying }
            assertAdvances()
            phase = "previous_control"
            main { controller!!.pause(); controller!!.seekTo(0); controller!!.seekToPreviousMediaItem() }
            await("previous_item", 10_000) { controller!!.currentMediaItemIndex == 1 }
            main { controller!!.seekTo(2, 0); controller!!.play() }
            await("next_online_ready") { controller!!.currentMediaItemIndex == 2 && controller!!.isPlaying }

            phase = "background_session_notification"
            scenario.moveToState(Lifecycle.State.CREATED)
            assertAdvances()
            await("notification", 10_000) {
                controller!!.isConnected && (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).activeNotifications.isNotEmpty()
            }
            scenario.moveToState(Lifecycle.State.RESUMED)
            phase = "queue_preserved"
            main {
                val items = (0 until controller!!.mediaItemCount).map { controller!!.getMediaItemAt(it) }
                // A fila do usuário continua intacta, na mesma ordem. Depois dela, só pode haver
                // sugestões do Onda Flow (continuidade automática), marcadas como tal.
                assertEquals(ids, items.take(ids.size).map { it.mediaId })
                assertTrue("Item extra sem marca do Onda Flow", items.drop(ids.size).all { com.interbus.ondaplayer.flow.FlowQueueTag.isAuto(it) })
                assertTrue(controller!!.isConnected)
            }
            println("ONDA_ANDROID renderedAudio=true controls=true seeks=2 automaticNext=true background=true mediaSession=true " +
                "notification=true mixedQueue=true tracks=${ids.size} nextVideoId=$nextVideoId")
        } catch (failure: Throwable) {
            // Sanitize test output too: never attach network/library causes to instrumentation reports.
            val code = runCatching { main { controller?.playerError?.errorCode ?: 0 } }.getOrDefault(0)
            val events = runCatching { main { errorEvents.joinToString("; ") } }.getOrDefault("unavailable")
            throw AssertionError("ONDA_ANDROID phase=$phase category=${failure.javaClass.simpleName} playerError=$code events=$events")
        } finally {
            main {
                PlaybackService.exo?.removeListener(errorObserver)
                controller?.stop(); controller?.release(); controller = null
            }
            scenario?.close()
            localFile.delete()
        }
    }

    private fun silentWav(context: Context): File {
        val dataBytes = 44_100 * 2 * 3
        val buffer = ByteBuffer.allocate(44 + dataBytes).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("RIFF".toByteArray()).putInt(36 + dataBytes).put("WAVEfmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(1).putInt(44_100).putInt(88_200).putShort(2).putShort(16)
            .put("data".toByteArray()).putInt(dataBytes)
        return File(context.cacheDir, "onda-instrumented-local.wav").apply { writeBytes(buffer.array()) }
    }
}
