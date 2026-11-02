package com.interbus.ondaplayer.engine.sixcc

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.interbus.ondaplayer.MainActivity
import com.interbus.ondaplayer.playback.PlaybackService
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.TimeUnit

/** Real MediaSession/control test, deliberately muted. Only run on compatible Android hardware. */
@RunWith(AndroidJUnit4::class)
class SessionDeviceTest {
    private val instrumentation=InstrumentationRegistry.getInstrumentation()
    private fun main(block:()->Unit)=instrumentation.runOnMainSync(block)
    private fun waitUntil(label:String,condition:()->Boolean) {
        val end=System.nanoTime()+10_000_000_000L
        while(System.nanoTime()<end){var ready=false;main{ready=condition()};if(ready)return;Thread.sleep(20)}
        fail("Timeout: $label")
    }
    @Test fun oneSessionControlsPauseSeekNextPreviousAndEof() {
        val context=instrumentation.targetContext
        context.startActivity(Intent(context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val files=listOf("control-44100.flac","control-48000.flac","control-96000.flac").map {name->
            File(context.cacheDir,name).apply {instrumentation.context.assets.open(name).use{input->outputStream().use{input.copyTo(it)}}}
        }
        var future:com.google.common.util.concurrent.ListenableFuture<MediaController>?=null
        main {future=MediaController.Builder(context,SessionToken(context,ComponentName(context,PlaybackService::class.java))).buildAsync()}
        val controller=future!!.get(10,TimeUnit.SECONDS)
        try {
            main {controller.volume=0f;controller.setMediaItems(files.map{MediaItem.fromUri(Uri.fromFile(it))});controller.prepare();controller.play()}
            waitUntil("ready/play"){controller.isPlaying}
            repeat(3){main{controller.pause()};waitUntil("paused"){!controller.isPlaying};main{controller.play()};waitUntil("resume"){controller.isPlaying}}
            main{controller.pause();controller.seekTo(1000)};waitUntil("seek forward"){controller.currentPosition>=950&&controller.playbackState==Player.STATE_READY}
            main{controller.seekTo(100)};waitUntil("seek backward"){controller.currentPosition in 90..200&&controller.playbackState==Player.STATE_READY}
            main{controller.seekToNextMediaItem();controller.play()};waitUntil("next sample rate"){controller.currentMediaItemIndex==1&&controller.isPlaying}
            main{controller.seekToPreviousMediaItem()};waitUntil("previous"){controller.currentMediaItemIndex==0&&controller.isPlaying}
            main{controller.seekTo(2,0)};waitUntil("96k"){controller.currentMediaItemIndex==2&&controller.isPlaying}
            main{controller.seekTo(2900)};waitUntil("natural EOF"){controller.playbackState==Player.STATE_ENDED}
            main{assertNull(controller.playerError);controller.stop();controller.clearMediaItems()}
            waitUntil("native close"){SixCcStatus.description.value.contains("nenhuma saída ativa")}
        } finally {main{controller.stop();controller.release()};files.forEach{it.delete()}}
    }
}
