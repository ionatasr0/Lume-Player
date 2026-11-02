package com.interbus.ondaplayer.engine.sixcc

import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import java.nio.ByteBuffer
import kotlin.math.max

internal class AAudioControlException(cause:Throwable):IllegalStateException("AAudio: falha de controle",cause)

/** AAudio is the only output. No delegate or AudioTrack fallback exists. */
@OptIn(UnstableApi::class)
internal class AAudioSink(private val output:NativeOutput=Native6cc):AudioSink {
    private var format:Format?=null
    private var staged:Format?=null
    private var native=0L
    private var playing=false
    private var ended=false
    private var startUs=AudioSink.CURRENT_POSITION_NOT_SET
    private var lastPosition=AudioSink.CURRENT_POSITION_NOT_SET
    private var volume=1f
    private var attributes=AudioAttributes.DEFAULT
    private var discontinuity=false
    private var lastStats=0L
    private var routeWaitLogged=false
    private fun waitingForRoute():Boolean {
        if(native==0L || output.fault(native)!=-899)return false
        if(!routeWaitLogged){routeWaitLogged=true;Log.i("Onda6CC","AAudio -899: aguardando reconstrução da rota pelo controlador")}
        return true
    }
    private fun wire(f:Format)=when(f.pcmEncoding){C.ENCODING_PCM_8BIT->1;C.ENCODING_PCM_16BIT->2;C.ENCODING_PCM_24BIT->3;C.ENCODING_PCM_32BIT->4;C.ENCODING_PCM_FLOAT->5;else->0}
    override fun setListener(listener:AudioSink.Listener) {}
    override fun supportsFormat(format:Format)=format.sampleMimeType==MimeTypes.AUDIO_RAW && format.channelCount in 1..2 && format.sampleRate in 8000..192000 && wire(format)>0
    override fun getFormatSupport(format:Format)=if(supportsFormat(format)) AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY else AudioSink.SINK_FORMAT_UNSUPPORTED
    override fun configure(inputFormat:Format,specifiedBufferSize:Int,outputChannels:IntArray?) {
        if(!supportsFormat(inputFormat))throw AudioSink.ConfigurationException("PCM não suportado pelo 6CC",inputFormat)
        staged=inputFormat
    }
    override fun configure(config:AudioSink.AudioSinkConfig)=configure(config.format,config.preferredBufferSizeOverride,null)
    override fun handleBuffer(buffer:ByteBuffer,presentationTimeUs:Long,encodedAccessUnitCount:Int):Boolean {
        try {
            if(waitingForRoute())return false
            checkStream()
            if(staged!=null) {
                if(native!=0L && output.pending(native))return false
                flushNative();format=staged;staged=null;ended=false
            }
            val f=format ?: error("6CC sem formato PCM")
            var startNeeded=false
            if(native==0L) {
                native=output.open(f.sampleRate,f.channelCount,wire(f));output.volume(native,volume)
                startNeeded=playing
                SixCcStatus.report(output.stats(native));Log.i("Onda6CC","AAudio aberto: ${output.stats(native).joinToString()}")
            }
            if(discontinuity){startUs=presentationTimeUs-output.position(native)*1000000L/f.sampleRate;lastPosition=AudioSink.CURRENT_POSITION_NOT_SET;discontinuity=false}
            if(startUs==AudioSink.CURRENT_POSITION_NOT_SET)startUs=presentationTimeUs
            val bytes=f.channelCount*when(wire(f)){1->1;2->2;3->3;else->4}
            check(buffer.isDirect && buffer.remaining()%bytes==0){"PCM desalinhado ou buffer não direto"}
            val frames=output.write(native,buffer,buffer.position(),buffer.remaining()/bytes,bytes)
            buffer.position(buffer.position()+frames*bytes)
            if(startNeeded)output.play(native)
            val now=android.os.SystemClock.elapsedRealtime()
            if(now-lastStats>=2000){lastStats=now;val stats=output.stats(native);SixCcStatus.report(stats);Log.d("Onda6CC","AAudio stats: ${stats.joinToString()}");check(stats[15]==0L){"AAudio desconectado: ${stats[15]}"}}
            return !buffer.hasRemaining()
        } catch(e:Exception) {
            Log.e("Onda6CC","Falha AAudio sem fallback",e)
            throw AudioSink.InitializationException(e.message ?: "Falha AAudio",-1,staged ?: format ?: Format.Builder().build(),false,e)
        }
    }
    private fun checkStream(){if(native!=0L && output.fault(native)!=0)throw AudioSink.WriteException(-899,format ?: Format.Builder().build(),false)}
    override fun getCurrentPositionUs(sourceEnded:Boolean):Long {
        if(native==0L || startUs==AudioSink.CURRENT_POSITION_NOT_SET)return AudioSink.CURRENT_POSITION_NOT_SET
        if(waitingForRoute())return if(lastPosition==AudioSink.CURRENT_POSITION_NOT_SET)startUs else lastPosition
        lastPosition=max(lastPosition,startUs+output.position(native)*1000000L/format!!.sampleRate);return lastPosition
    }
    override fun play(){playing=true;if(native!=0L && !waitingForRoute())try{output.play(native)}catch(e:Exception){throw AAudioControlException(e)}}
    override fun pause(){playing=false;if(native!=0L)output.pause(native)}
    override fun handleDiscontinuity(){discontinuity=true}
    override fun playToEndOfStream(){if(waitingForRoute())return;checkStream();ended=true;if(native!=0L)output.finish(native)}
    override fun isEnded()=ended&&!hasPendingData()
    override fun hasPendingData():Boolean = native!=0L && (output.fault(native)!=0 || output.pending(native))
    private fun flushNative(){if(native!=0L){Log.i("Onda6CC","Fechando saída única: ${output.stats(native).joinToString()}");output.close(native);native=0;SixCcStatus.closed()};startUs=AudioSink.CURRENT_POSITION_NOT_SET;lastPosition=startUs;discontinuity=false;routeWaitLogged=false}
    override fun flush(){flushNative();ended=false}
    override fun reset(){flush();format=null;staged=null;playing=false}
    override fun release()=reset()
    override fun setVolume(volume:Float){this.volume=if(volume.isFinite())volume.coerceIn(0f,1f)else 0f;if(native!=0L)output.volume(native,this.volume)}
    override fun setPlaybackParameters(playbackParameters:PlaybackParameters) {} // DSP/speed intentionally disabled.
    override fun getPlaybackParameters()=PlaybackParameters.DEFAULT
    override fun setSkipSilenceEnabled(skipSilenceEnabled:Boolean) {}
    override fun getSkipSilenceEnabled()=false
    override fun setAudioAttributes(audioAttributes:AudioAttributes){attributes=audioAttributes}
    override fun getAudioAttributes()=attributes
    override fun setAudioSessionId(audioSessionId:Int) {}
    override fun setAuxEffectInfo(auxEffectInfo:AuxEffectInfo) {}
    override fun getAudioTrackBufferSizeUs()=0L // Interface name only; no AudioTrack is instantiated.
    override fun enableTunnelingV21(){error("Tunneling não suportado no AAudio 6CC")}
    override fun disableTunneling() {}
}
