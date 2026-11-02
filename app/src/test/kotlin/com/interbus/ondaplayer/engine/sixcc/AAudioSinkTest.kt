package com.interbus.ondaplayer.engine.sixcc

import androidx.media3.common.*
import androidx.media3.exoplayer.audio.AudioSink
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.ByteBuffer

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class AAudioSinkTest {
    private class Output:NativeOutput {
        val events=mutableListOf<String>();var active=0;var maxActive=0;var id=0L;var rate=0;var queued=0;var played=0L;var error=0;var allowance=Int.MAX_VALUE;var failOpen=false
        override fun open(rate:Int,channels:Int,encoding:Int,exclusive:Boolean,lowLatency:Boolean):Long {
            events+="open:$rate:$channels:$encoding";if(failOpen)throw IllegalStateException("open failed")
            active++;maxActive=maxOf(active,maxActive);check(active==1);this.rate=rate;queued=0;played=0;return ++id
        }
        override fun close(handle:Long){events+="close";active--;check(active==0)}
        override fun play(handle:Long){events+="play"}
        override fun pause(handle:Long){events+="pause"}
        override fun volume(handle:Long,value:Float){events+="volume:$value"}
        override fun write(handle:Long,buffer:ByteBuffer,offset:Int,frames:Int,bytesPerFrame:Int):Int {events+="write";val n=minOf(frames,allowance);queued+=n;return n}
        override fun fault(handle:Long)=error
        override fun pending(handle:Long)=queued>0
        override fun position(handle:Long)=played
        override fun finish(handle:Long){events+="finish"}
        override fun stats(handle:Long)=longArrayOf(rate.toLong(),2,2,1,10,192,384,0,0,0,0,0,active.toLong(),maxActive.toLong(),0,error.toLong())
        fun drain(){played+=queued;queued=0}
    }
    private fun format(rate:Int=48000,channels:Int=2)=Format.Builder().setSampleMimeType(MimeTypes.AUDIO_RAW).setSampleRate(rate).setChannelCount(channels).setPcmEncoding(C.ENCODING_PCM_16BIT).build()
    private fun buffer(frames:Int=480)=ByteBuffer.allocateDirect(frames*4)
    @Test fun startsOnlyAfterFirstPcmAndConfirmsItsPosition() {
        val native=Output();val sink=AAudioSink(native);sink.configure(format(),0,null);sink.play()
        assertTrue(sink.handleBuffer(buffer(),100_000,1));assertEquals(listOf("open:48000:2:2","volume:1.0","write","play"),native.events)
        assertEquals(100_000L,sink.getCurrentPositionUs(false));native.drain();assertEquals(110_000L,sink.getCurrentPositionUs(false));sink.reset();assertEquals(0,native.active)
    }
    @Test fun backpressureConsumesOnlyAcceptedFrames() {
        val native=Output().apply{allowance=120};val sink=AAudioSink(native);sink.configure(format(),0,null)
        val pcm=buffer();repeat(3){assertFalse(sink.handleBuffer(pcm,0,1))};assertTrue(sink.handleBuffer(pcm,0,1));assertEquals(480, native.queued);assertEquals(pcm.limit(),pcm.position());sink.release()
    }
    @Test fun seekFlushDropsOldPcmAndRestartsTheClock() {
        val native=Output();val sink=AAudioSink(native);sink.configure(format(),0,null);sink.play();sink.handleBuffer(buffer(),0,1);native.drain()
        sink.flush();assertEquals(0,native.active);assertEquals(AudioSink.CURRENT_POSITION_NOT_SET,sink.getCurrentPositionUs(false))
        sink.handleBuffer(buffer(),2_000_000,1);assertEquals(2_000_000L,sink.getCurrentPositionUs(false));assertEquals(1,native.maxActive);sink.release()
    }
    @Test fun rateChangeDrainsThenClosesOldStreamBeforeOpeningNewOne() {
        val native=Output();val sink=AAudioSink(native);sink.configure(format(44100),0,null);sink.play();sink.handleBuffer(buffer(),0,1)
        sink.configure(format(96000),0,null);val next=buffer();assertFalse(sink.handleBuffer(next,5_000_000,1));assertEquals(0,next.position());assertEquals(1,native.active)
        native.drain();assertTrue(sink.handleBuffer(next,5_000_000,1));assertEquals(96000,native.rate);assertEquals(1,native.maxActive)
        assertTrue(native.events.indexOf("close")<native.events.indexOf("open:96000:2:2"));assertEquals(5_000_000L,sink.getCurrentPositionUs(false));sink.release()
    }
    @Test fun pauseResumeKeepsPcmAndUsesTheSameNativeOutput() {
        val native=Output();val sink=AAudioSink(native);sink.configure(format(),0,null);sink.play();sink.handleBuffer(buffer(),0,1)
        repeat(10){sink.pause();sink.play()};assertEquals(1L,native.id);assertEquals(480,native.queued);sink.release()
    }
    @Test fun eosWaitsForHardwareDrain() {
        val native=Output();val sink=AAudioSink(native);sink.configure(format(),0,null);sink.handleBuffer(buffer(),0,1);sink.playToEndOfStream()
        assertFalse(sink.isEnded());native.drain();assertTrue(sink.isEnded());sink.release()
    }
    @Test fun disconnectAndOpenFailureAreTerminalWithoutFallback() {
        val native=Output();val sink=AAudioSink(native);sink.configure(format(),0,null);sink.handleBuffer(buffer(),0,1);native.error=-899
        try{sink.handleBuffer(buffer(),0,1);fail()}catch(expected:AudioSink.InitializationException){assertFalse(expected.isRecoverable)}
        try{sink.playToEndOfStream();fail()}catch(expected:AudioSink.WriteException){assertFalse(expected.isRecoverable)}
        sink.reset();assertEquals(0,native.active)
        native.error=0;native.failOpen=true;sink.configure(format(),0,null)
        try{sink.handleBuffer(buffer(),0,1);fail()}catch(expected:AudioSink.InitializationException){assertFalse(expected.isRecoverable)}
        assertEquals(0,native.active);sink.release()
    }
    @Test fun volumeIsFiniteClampedAndDspCannotBeEnabled() {
        val native=Output();val sink=AAudioSink(native);sink.configure(format(),0,null);sink.setVolume(Float.NaN);sink.handleBuffer(buffer(),0,1);assertTrue(native.events.contains("volume:0.0"))
        sink.setVolume(5f);assertEquals("volume:1.0",native.events.last());sink.setPlaybackParameters(PlaybackParameters(2f));sink.setSkipSilenceEnabled(true)
        assertEquals(PlaybackParameters.DEFAULT,sink.getPlaybackParameters());assertFalse(sink.getSkipSilenceEnabled());sink.release()
    }
}
