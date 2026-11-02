package com.interbus.ondaplayer.engine.sixcc

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class IsolationTest {
    private fun source(path:String):String {
        val root=if(File("src/main").exists())File("src/main") else File("app/src/main")
        return File(root,path).readText()
    }
    @Test fun serviceCannotCreateLegacyRendererOrRestoreFallback() {
        val s=source("kotlin/com/interbus/ondaplayer/playback/PlaybackService.kt")
        assertTrue(s.contains("ExoPlayer.Builder(this, SixCcRenderers(this))"))
        for(forbidden in listOf("OndaRenderersFactory","DefaultRenderersFactory","DefaultAudioSink","OndaFlacException","failedThisSession","Equalizer(","BassBoost(","audioSessionId =","player.volume ="))assertFalse(forbidden,s.contains(forbidden))
        assertTrue(s.contains("player.stop()"))
        assertEquals(1,Regex("ExoPlayer.Builder").findAll(s).count())
    }
    @Test fun everySelectedRendererSharesOneAAudioSinkAndFlacHasNoCodecFallback() {
        val s=source("kotlin/com/interbus/ondaplayer/engine/sixcc/SixCcRenderers.kt")
        assertEquals(1,Regex("AAudioSink\\(\\)").findAll(s).count())
        assertTrue(s.contains("SixCcFlacRenderer(handler,audioListener,sink)"))
        assertTrue(s.contains("platformCodecs,false,handler,audioListener,sink"))
        assertTrue(s.contains("if(mimeType==MimeTypes.AUDIO_FLAC) emptyList()"))
        for(forbidden in listOf("DefaultRenderersFactory(","DefaultAudioSink(","OndaRenderersFactory(","OndaFlacDecoder("))assertFalse(s.contains(forbidden))
    }
    @Test fun nativeCallbackHasNoDecodeFilesJniLocksOrAllocation() {
        val s=source("cpp/Engine.cpp")
        val callback=s.substringAfter("Engine::callback(").substringBefore("size_t Engine::write")
        for(forbidden in listOf("new ","malloc(","resize(","JNI","mutex","sleep_for","decode(","fread(","__android_log")) {
            // Strip comments; this checks executable callback statements.
            val code=callback.lines().filterNot{it.trimStart().startsWith("//")}.joinToString("\n")
            assertFalse(forbidden,code.contains(forbidden))
        }
        assertTrue(callback.contains("std::fill"))
        assertTrue(s.contains("active.compare_exchange_strong"))
    }
    @Test fun sinkNeverDelegatesToPlatformOutputAndDisablesDsp() {
        val s=source("kotlin/com/interbus/ondaplayer/engine/sixcc/AAudioSink.kt")
        assertFalse(s.contains("DefaultAudioSink"));assertFalse(s.contains("AudioTrack("))
        assertTrue(s.contains("output.write"))
        assertTrue(s.contains("getPlaybackParameters()=PlaybackParameters.DEFAULT"))
        assertTrue(s.contains("getSkipSilenceEnabled()=false"))
    }
}
