package com.interbus.ondaplayer.mix

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.interbus.ondaplayer.data.LabsConfig
import com.interbus.ondaplayer.engine.SpatialEffectsDsp
import com.interbus.ondaplayer.engine.EqualizerDsp
import com.interbus.ondaplayer.engine.FlacFrameDecoder
import com.interbus.ondaplayer.engine.FlacStreamInfo
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Reads only from the source URI. All output is a new cache file, then a new SAF document. */
object OndaMixExporter {
    suspend fun render(context: Context, source: Uri, cfg: LabsConfig, preview: Boolean, progress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        require(!cfg.bitPerfect) { "Desative a reprodução bit-perfect para criar uma versão" }
        val job = currentCoroutineContext()
        val file = File.createTempFile("onda-mix-", ".wav", context.cacheDir)
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context,source,null)
            val track = (0 until extractor.trackCount).firstOrNull { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
                ?: error("Nenhuma faixa de áudio encontrada")
            extractor.selectTrack(track)
            val input = extractor.getTrackFormat(track)
            val mime = input.getString(MediaFormat.KEY_MIME) ?: error("Formato de áudio desconhecido")
            var rate = input.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = input.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            require(channels in 1..8 && rate > 0)
            val durationUs = if(input.containsKey(MediaFormat.KEY_DURATION)) input.getLong(MediaFormat.KEY_DURATION) else 0L
            val limitUs = if(preview) minOf(if(durationUs>0) durationUs else Long.MAX_VALUE, 20_000_000L) else Long.MAX_VALUE
            var writer: MixPcmWriter? = null
            var lastProgress = -1
            file.outputStream().buffered(65536).use { out ->
                out.write(ByteArray(44))
                fun consume(pcm: ByteBuffer, encoding: Int) {
                    job.ensureActive()
                    if(writer == null) writer = MixPcmWriter(out,channels,cfg.speed,
                        if(cfg.eqEnabled) EqualizerDsp(rate,channels,cfg.frequencies,cfg.gains,cfg.bass) else null,
                        SpatialEffectsDsp(rate,channels).apply { configure(cfg.reverb,cfg.crossfeed) })
                    val w = writer!!
                    val sampleBytes = when(encoding) { AudioFormat.ENCODING_PCM_FLOAT, AudioFormat.ENCODING_PCM_32BIT -> 4; AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3; AudioFormat.ENCODING_PCM_8BIT -> 1; else -> 2 }
                    pcm.order(ByteOrder.LITTLE_ENDIAN)
                    val frame = FloatArray(channels)
                    while(pcm.remaining() >= channels * sampleBytes) {
                        for(ch in 0 until channels) frame[ch] = when(encoding) {
                            AudioFormat.ENCODING_PCM_FLOAT -> pcm.float
                            AudioFormat.ENCODING_PCM_32BIT -> pcm.int / 2147483648f
                            AudioFormat.ENCODING_PCM_24BIT_PACKED -> ((pcm.get().toInt() and 255) or ((pcm.get().toInt() and 255) shl 8) or (pcm.get().toInt() shl 16)) / 8388608f
                            AudioFormat.ENCODING_PCM_8BIT -> ((pcm.get().toInt() and 255)-128)/128f
                            else -> pcm.short / 32768f
                        }
                        w.frame(frame)
                        require(w.frames * channels * 2 < 0xffffffffL - 36) { "A versão ultrapassa 4 GB" }
                    }
                }
                fun report(timeUs: Long) {
                    val total = minOf(durationUs.takeIf { it>0 } ?: Long.MAX_VALUE,limitUs)
                    val percent = if(total == Long.MAX_VALUE) 0 else ((timeUs * 100 / total).toInt()).coerceIn(0,99)
                    if(percent != lastProgress) { lastProgress = percent; progress(percent/100f) }
                }
                if(mime == "audio/flac") {
                    val csd = input.getByteBuffer("csd-0")?.duplicate() ?: error("FLAC sem STREAMINFO")
                    val info = FlacStreamInfo.parse(ByteArray(csd.remaining()).also { csd.get(it) })
                    rate=info.sampleRate; channels=info.channels
                    val decoder=FlacFrameDecoder(info)
                    val compressed=ByteBuffer.allocate(maxOf(info.maxFrameSize, 1024*1024))
                    val bytes=ByteArray(compressed.capacity())
                    val pcm=ByteBuffer.allocate(decoder.maxOutputBytes).order(ByteOrder.LITTLE_ENDIAN)
                    while(extractor.sampleTime >= 0 && extractor.sampleTime < limitUs) {
                        job.ensureActive(); compressed.clear()
                        val size=extractor.readSampleData(compressed,0)
                        if(size < 0) break
                        compressed.position(0); compressed.get(bytes,0,size)
                        pcm.clear(); decoder.decode(bytes,size,pcm); pcm.flip()
                        consume(pcm,if(decoder.outputFloat) AudioFormat.ENCODING_PCM_FLOAT else AudioFormat.ENCODING_PCM_16BIT)
                        report(extractor.sampleTime); extractor.advance()
                    }
                } else {
                    val decoder=MediaCodec.createDecoderByType(mime); codec=decoder
                    decoder.configure(input,null,null,0); decoder.start()
                    val info=MediaCodec.BufferInfo()
                    var inputEnded=false; var outputEnded=false
                    var encoding=AudioFormat.ENCODING_PCM_16BIT
                    var lastOutput=System.nanoTime()
                    while(!outputEnded) {
                        job.ensureActive()
                        check(System.nanoTime()-lastOutput < 30_000_000_000L) { "O decodificador deixou de responder" }
                        if(!inputEnded) {
                            val slot=decoder.dequeueInputBuffer(10_000)
                            if(slot>=0) {
                                val buffer=decoder.getInputBuffer(slot)!!; buffer.clear()
                                val time=extractor.sampleTime
                                val size=if(time<0 || time>=limitUs) -1 else extractor.readSampleData(buffer,0)
                                if(size<0) { decoder.queueInputBuffer(slot,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputEnded=true }
                                else { decoder.queueInputBuffer(slot,0,size,time,0); extractor.advance() }
                            }
                        }
                        val slot=decoder.dequeueOutputBuffer(info,10_000)
                        if(slot==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                            val f=decoder.outputFormat
                            val newRate=f.getInteger(MediaFormat.KEY_SAMPLE_RATE); val newChannels=f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                            check(writer == null || (newRate == rate && newChannels == channels)) { "Formato mudou durante a conversão" }
                            rate=newRate; channels=newChannels
                            if(f.containsKey(MediaFormat.KEY_PCM_ENCODING)) encoding=f.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        } else if(slot>=0) {
                            lastOutput=System.nanoTime()
                            try {
                                if(info.size>0) decoder.getOutputBuffer(slot)?.let { b ->
                                    b.position(info.offset); b.limit(info.offset+info.size); consume(b,encoding); report(info.presentationTimeUs)
                                }
                                outputEnded=info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                            } finally { decoder.releaseOutputBuffer(slot,false) }
                        }
                    }
                }
                val w=writer ?: error("O arquivo não produziu áudio")
                w.finish(); out.flush()
            }
            RandomAccessFile(file,"rw").use { it.seek(0); it.write(MixPcmWriter.wavHeader(rate,channels,writer!!.frames)) }
            progress(1f); file
        } catch(e: Throwable) { file.delete(); throw e }
        finally { runCatching { codec?.stop() }; runCatching { codec?.release() }; extractor.release() }
    }
}
