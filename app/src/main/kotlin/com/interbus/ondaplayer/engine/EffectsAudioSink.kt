package com.interbus.ondaplayer.engine

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import com.interbus.ondaplayer.data.LabsConfig
import com.interbus.ondaplayer.data.OndaSettings
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** EQ → historical room → stereo crossfeed. Runs on Media3's playback thread, including float FLAC. */
@OptIn(UnstableApi::class)
class EffectsAudioSink(sink: AudioSink) : ForwardingAudioSink(sink) {
    private var format: Format?=null
    private var applied: LabsConfig?=null
    private var equalizer: EqualizerDsp?=null
    private var spatial: SpatialEffectsDsp?=null
    private var pending: ByteBuffer?=null
    private var output: ByteBuffer?=null
    private var scratch=ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
    private var frame=FloatArray(0);private var dry=FloatArray(0)
    private var ramp=0
    private var resetRequested=true
    private var streamOffsetUs: Long?=null

    override fun supportsFormat(format: Format): Boolean = format.sampleMimeType==MimeTypes.AUDIO_RAW && super.supportsFormat(format)
    override fun getFormatSupport(format: Format): Int = if(format.sampleMimeType==MimeTypes.AUDIO_RAW) super.getFormatSupport(format) else AudioSink.SINK_FORMAT_UNSUPPORTED
    override fun configure(audioSinkConfig: AudioSink.AudioSinkConfig) {
        format=audioSinkConfig.format
        clearEffects()
        super.configure(audioSinkConfig)
    }
    override fun handleBuffer(buffer: ByteBuffer,presentationTimeUs: Long,encodedAccessUnitCount: Int): Boolean {
        // Media3 may retry a partially written buffer. Filter its copy exactly once.
        if(pending!==buffer) {
            pending=buffer;output=null
            val cfg=OndaSettings.labs.value
            val f=format
            if(f!=null) {
                val eqChanged=resetRequested || cfg.gains!=applied?.gains || cfg.eqEnabled!=applied?.eqEnabled || cfg.bass!=applied?.bass || cfg.bitPerfect!=applied?.bitPerfect
                if(eqChanged) equalizer=if(cfg.bitPerfect || !cfg.eqEnabled || (cfg.bass==0 && cfg.gains.all{it==0f})) null else EqualizerDsp(f.sampleRate,f.channelCount,cfg.frequencies,cfg.gains,cfg.bass)
                if(cfg.bitPerfect) spatial=null
                else {
                    if(spatial==null && (cfg.reverb.enabled || cfg.crossfeed.enabled)) spatial=SpatialEffectsDsp(f.sampleRate,f.channelCount)
                    if(resetRequested || cfg.reverb!=applied?.reverb || cfg.crossfeed!=applied?.crossfeed) spatial?.configure(cfg.reverb,cfg.crossfeed)
                    if(resetRequested) spatial?.reset()
                }
                val active=!cfg.bitPerfect && (equalizer!=null || spatial?.active==true)
                if(eqChanged) ramp=0
                resetRequested=false;applied=cfg
                if(active) {
                    if(scratch.capacity()<buffer.remaining()) scratch=ByteBuffer.allocateDirect(buffer.remaining()).order(ByteOrder.nativeOrder())
                    scratch.clear();scratch.put(buffer.duplicate());scratch.flip();output=scratch
                    if(frame.size!=f.channelCount) {frame=FloatArray(f.channelCount);dry=FloatArray(f.channelCount)}
                    val bytes=when(f.pcmEncoding) {C.ENCODING_PCM_FLOAT,C.ENCODING_PCM_32BIT->4;C.ENCODING_PCM_24BIT->3;C.ENCODING_PCM_16BIT->2;else->1}
                    var p=0
                    while(p+bytes*f.channelCount<=scratch.limit()) {
                        for(ch in frame.indices) {
                            val input=readSample(scratch,p+ch*bytes,f.pcmEncoding)
                            dry[ch]=if(input.isFinite()) input else 0f
                            val filtered=equalizer?.sample(dry[ch],ch) ?: dry[ch]
                            // Only the EQ uses this ramp. Spatial stages own their
                            // rate-independent fade and keep it when being disabled.
                            frame[ch]=dry[ch]+(filtered-dry[ch])*(ramp/512f).coerceAtMost(1f)
                        }
                        spatial?.process(frame)
                        for(ch in frame.indices) {
                            val wet=if(frame[ch].isFinite()) frame[ch] else 0f
                            writeSample(scratch,p+ch*bytes,f.pcmEncoding,wet.coerceIn(-1f,1f))
                        }
                        if(ramp<512) ramp++
                        p+=bytes*f.channelCount
                    }
                }
            }
        }
        val target=output ?: buffer
        val before=target.position()
        val consumed=super.handleBuffer(target,presentationTimeUs,encodedAccessUnitCount)
        if(target!==buffer) buffer.position(buffer.position()+target.position()-before)
        if(consumed) pending=null
        return consumed
    }
    private fun readSample(b:ByteBuffer,p:Int,encoding:Int):Float=when(encoding) {
        C.ENCODING_PCM_FLOAT->b.getFloat(p)
        C.ENCODING_PCM_32BIT->(b.getInt(p).toDouble()/2147483648.0).toFloat()
        C.ENCODING_PCM_24BIT->((b.get(p).toInt() and 255) or ((b.get(p+1).toInt() and 255) shl 8) or (b.get(p+2).toInt() shl 16))/8388608f
        C.ENCODING_PCM_16BIT->b.getShort(p)/32768f
        else->((b.get(p).toInt() and 255)-128)/128f
    }
    private fun writeSample(b:ByteBuffer,p:Int,encoding:Int,y:Float) {
        when(encoding) {
            C.ENCODING_PCM_FLOAT->b.putFloat(p,y)
            // Use the inverse of the input scale, then saturate at the positive
            // rail. Multiplying by 2^(bits-1)-1 loses one LSB on every DSP pass.
            C.ENCODING_PCM_32BIT->b.putInt(p,(y.toDouble()*2147483648.0).roundToLong().coerceIn(Int.MIN_VALUE.toLong(),Int.MAX_VALUE.toLong()).toInt())
            C.ENCODING_PCM_24BIT->{val value=(y.toDouble()*8388608.0).roundToInt().coerceIn(-8388608,8388607);b.put(p,value.toByte());b.put(p+1,(value shr 8).toByte());b.put(p+2,(value shr 16).toByte())}
            C.ENCODING_PCM_16BIT->b.putShort(p,(y*32768f).roundToInt().coerceIn(-32768,32767).toShort())
            else->b.put(p,(y*128f+128f).roundToInt().coerceIn(0,255).toByte())
        }
    }
    private fun clearEffects() {pending=null;output=null;applied=null;equalizer=null;spatial=null;ramp=0;resetRequested=true;streamOffsetUs=null}
    override fun flush() {clearEffects();super.flush()}
    override fun reset() {clearEffects();super.reset()}
    override fun handleDiscontinuity() {resetRequested=true;super.handleDiscontinuity()}
    override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) {
        if(streamOffsetUs!=outputStreamOffsetUs) resetRequested=true
        streamOffsetUs=outputStreamOffsetUs
        super.setOutputStreamOffsetUs(outputStreamOffsetUs)
    }
}
