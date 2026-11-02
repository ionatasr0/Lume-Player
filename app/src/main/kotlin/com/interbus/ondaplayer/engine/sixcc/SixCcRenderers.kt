package com.interbus.ondaplayer.engine.sixcc

import android.content.Context
import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.decoder.*
import androidx.media3.exoplayer.*
import androidx.media3.exoplayer.audio.*
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.metadata.MetadataOutput
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.exoplayer.video.VideoRendererEventListener
import com.interbus.ondaplayer.engine.FlacStreamInfo
import com.interbus.ondaplayer.engine.OndaEngine

@OptIn(UnstableApi::class)
internal class SixCcException(message:String,cause:Throwable?=null):DecoderException(message,cause)

@OptIn(UnstableApi::class)
@Suppress("UNCHECKED_CAST")
internal class SixCcDecoder(format:Format,private val handle:Long=Native6cc.decoderOpen(format.initializationData.first())):SimpleDecoder<DecoderInputBuffer,SimpleDecoderOutputBuffer,SixCcException>(
    arrayOfNulls<DecoderInputBuffer>(4) as Array<DecoderInputBuffer>,
    arrayOfNulls<SimpleDecoderOutputBuffer>(4) as Array<SimpleDecoderOutputBuffer>,
) {
    val info=FlacStreamInfo.parse(format.initializationData.first())
    init {setInitialInputBufferSize(maxOf(info.maxFrameSize,65536));OndaEngine.report(info,true)}
    override fun getName()="onda6cc-libFLAC"
    override fun createInputBuffer()=DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_DIRECT)
    override fun createOutputBuffer()=SimpleDecoderOutputBuffer{releaseOutputBuffer(it)}
    override fun createUnexpectedDecodeException(error:Throwable)=SixCcException("Falha libFLAC 6CC",error)
    override fun decode(inputBuffer:DecoderInputBuffer,outputBuffer:SimpleDecoderOutputBuffer,reset:Boolean):SixCcException? {
        return try {
            val input=inputBuffer.data ?: error("Frame FLAC vazio")
            val out=outputBuffer.init(inputBuffer.timeUs,info.maxBlockSize*info.channels*4)
            val size=Native6cc.decode(handle,input,input.position(),input.remaining(),out,reset)
            out.position(0);out.limit(size);null
        }catch(e:Exception){SixCcException("libFLAC: ${e.message}",e)}
    }
    override fun release(){super.release();Native6cc.decoderClose(handle)}
}

@OptIn(UnstableApi::class)
internal class SixCcFlacRenderer(handler:Handler,listener:AudioRendererEventListener,sink:AudioSink):DecoderAudioRenderer<SixCcDecoder>(handler,listener,sink) {
    override fun getName()="onda-native-engine-6cc"
    override fun supportsFormatInternal(format:Format):Int {
        if(format.sampleMimeType!=MimeTypes.AUDIO_FLAC)return C.FORMAT_UNSUPPORTED_TYPE
        val info=runCatching{FlacStreamInfo.parse(format.initializationData.first())}.getOrNull() ?: return C.FORMAT_UNSUPPORTED_SUBTYPE
        if(info.channels !in 1..2 || info.bitsPerSample !in 4..24 || info.sampleRate !in 8000..192000 || format.cryptoType!=C.CRYPTO_TYPE_NONE)return C.FORMAT_UNSUPPORTED_SUBTYPE
        return C.FORMAT_HANDLED
    }
    override fun createDecoder(format:Format,cryptoConfig:CryptoConfig?)=SixCcDecoder(format)
    override fun getOutputFormat(decoder:SixCcDecoder)=Util.getPcmFormat(C.ENCODING_PCM_FLOAT,decoder.info.channels,decoder.info.sampleRate)
    override fun onDisabled(){super.onDisabled();OndaEngine.clear()}
}

/** Explicit factory: no default renderer factory, no default sink, no codec fallback for FLAC. */
@OptIn(UnstableApi::class)
class SixCcRenderers(private val context:Context):RenderersFactory {
    override fun createRenderers(handler:Handler,videoListener:VideoRendererEventListener,audioListener:AudioRendererEventListener,textOutput:TextOutput,metadataOutput:MetadataOutput):Array<Renderer> {
        val platformCodecs=object:MediaCodecSelector {
            override fun getDecoderInfos(mimeType:String,requiresSecureDecoder:Boolean,requiresTunnelingDecoder:Boolean)=
                if(mimeType==MimeTypes.AUDIO_FLAC) emptyList() else MediaCodecSelector.DEFAULT.getDecoderInfos(mimeType,requiresSecureDecoder,requiresTunnelingDecoder)
        }
        val sink=AAudioSink()
        return arrayOf(
            SixCcFlacRenderer(handler,audioListener,sink),
            MediaCodecAudioRenderer(context,platformCodecs,false,handler,audioListener,sink),
        )
    }
}
