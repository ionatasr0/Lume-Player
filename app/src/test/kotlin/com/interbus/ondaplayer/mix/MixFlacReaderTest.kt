package com.interbus.ondaplayer.mix

import android.net.Uri
import com.interbus.ondaplayer.data.LabsConfig
import com.interbus.ondaplayer.engine.FlacStreamInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.GZIPInputStream
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class MixFlacReaderTest {
    private fun resource(name:String)=javaClass.getResourceAsStream("/flac/$name")!!.use{it.readBytes()}
    private fun original(bits:Int)=GZIPInputStream(ByteArrayInputStream(resource("stereo-$bits.pcm.gz"))).use{it.readBytes()}
    private fun decode(bytes:ByteArray,chunk:Int=4096,preview:Boolean=false):Pair<FlacStreamInfo,ByteArray> {
        var info:FlacStreamInfo?=null
        val result=ByteArrayOutputStream()
        val stream=object:ByteArrayInputStream(bytes) {
            override fun read(b:ByteArray,off:Int,len:Int)=super.read(b,off,minOf(len,chunk))
        }
        assertTrue(MixFlacReader.decode(stream,preview,{}, {info=it}, {pcm,_->
            result.write(ByteArray(pcm.remaining()).also{pcm.get(it)})
        },{}))
        return info!! to result.toByteArray()
    }
    @Test fun real16BitFlacSurvivesArbitraryInputChunksWithoutLosingFrames() {
        for(chunk in listOf(1,7,4096,65536)) {
            val (info,pcm)=decode(resource("stereo-16.flac"),chunk)
            assertEquals(10001L,info.totalSamples)
            assertArrayEquals("chunk=$chunk",original(16),pcm)
        }
    }
    @Test fun real24BitStereoPreservesEverySampleBeforeWavConversion() {
        val (info,pcm)=decode(resource("stereo-24.flac"),13)
        assertEquals(24,info.bitsPerSample)
        val actual=ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)
        val expected=ByteBuffer.wrap(original(24))
        while(expected.hasRemaining()) {
            val v=(expected.get().toInt() and 255) or ((expected.get().toInt() and 255) shl 8) or (expected.get().toInt() shl 16)
            assertEquals(v/8388608f,actual.float,0f)
        }
        assertFalse(actual.hasRemaining())
    }
    @Test fun streamWithoutDeclaredLengthOrMaximumFrameSizeStillExportsEveryFrame() {
        val bytes=resource("stereo-16.flac")
        for(i in 15..17) bytes[i]=0 // Optional maximum compressed frame size.
        bytes[21]=(bytes[21].toInt() and 0xf0).toByte()
        for(i in 22..25) bytes[i]=0 // Unknown total sample count.
        val (info,pcm)=decode(bytes,17)
        assertEquals(0L,info.totalSamples)
        assertArrayEquals(original(16),pcm)
    }
    @Test fun id3AndPaddingWithFalseFrameSyncAreNotDecodedAsAudio() {
        val bytes=resource("stereo-16.flac")
        // A final padding block can legally contain any bytes, including sync-like patterns.
        var end=4
        while(true) {
            val last=bytes[end].toInt() and 128 != 0
            val length=((bytes[end+1].toInt() and 255) shl 16) or ((bytes[end+2].toInt() and 255) shl 8) or (bytes[end+3].toInt() and 255)
            if(last) {bytes[end]=(bytes[end].toInt() and 127).toByte();end+=4+length;break}
            end+=4+length
        }
        val padding=byteArrayOf(0x81.toByte(),0,0,8,0xff.toByte(),0xf8.toByte(),0x60,0x1c,0xff.toByte(),0xff.toByte(),0xff.toByte(),0xff.toByte())
        val id3=byteArrayOf(73,68,51,4,0,0,0,0,0,0)
        val tagged=id3+bytes.copyOfRange(0,end)+padding+bytes.copyOfRange(end,bytes.size)
        assertArrayEquals(original(16),decode(tagged,5).second)
    }
    @Test fun previewStopsAtExactly20SecondsIncludingAPartialLastFrame() {
        val (_,preview)=decode(resource("mono-long.flac"),preview=true)
        val (_,full)=decode(resource("mono-long.flac"))
        assertEquals(20*8000*2,preview.size)
        assertEquals(168984*2,full.size)
        assertArrayEquals(full.copyOf(preview.size),preview)
    }
    @Test fun exportProducesCompleteWavAndKeepsOriginalBytes()=runBlocking {
        val context=RuntimeEnvironment.getApplication()
        for(bits in listOf(16,24)) {
            val source=File.createTempFile("mix-source-",".flac",context.cacheDir).apply{writeBytes(resource("stereo-$bits.flac"))}
            var result:File?=null
            try {
                result=OndaMixExporter.render(context,Uri.fromFile(source),LabsConfig(eqEnabled=false),false,{})
                val wav=ByteBuffer.wrap(result.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
                assertEquals("RIFF",String(wav.array(),0,4));assertEquals(48000,wav.getInt(24))
                assertEquals(10001*2*2,wav.getInt(40));assertEquals(44+10001*2*2,wav.capacity())
                wav.position(44)
                val raw=ByteBuffer.wrap(original(bits)).order(ByteOrder.LITTLE_ENDIAN)
                while(raw.hasRemaining()) {
                    val value=if(bits==16) raw.short/32768f else ((raw.get().toInt() and 255) or ((raw.get().toInt() and 255) shl 8) or (raw.get().toInt() shl 16))/8388608f
                    assertEquals((value*32767).roundToInt().toShort(),wav.short)
                }
                assertArrayEquals(resource("stereo-$bits.flac"),source.readBytes())
            } finally {source.delete();result?.delete()}
        }
    }
    @Test fun truncatedSourceFailsAndRemovesPartialWav()=runBlocking {
        val context=RuntimeEnvironment.getApplication()
        val before=context.cacheDir.listFiles()!!.filter{it.name.startsWith("onda-mix-")}.map{it.name}.toSet()
        val source=File.createTempFile("mix-truncated-",".flac",context.cacheDir).apply{writeBytes(resource("stereo-16.flac").dropLast(500).toByteArray())}
        try {
            try {OndaMixExporter.render(context,Uri.fromFile(source),LabsConfig(),false,{});fail("Arquivo incompleto deve falhar")}
            catch(expected:Exception) {assertNotNull(expected.message)}
            assertEquals(before,context.cacheDir.listFiles()!!.filter{it.name.startsWith("onda-mix-")}.map{it.name}.toSet())
        } finally {source.delete()}
    }
    @Test fun cancellationStopsDecodeAndDeletesPartialWav()=runBlocking {
        val context=RuntimeEnvironment.getApplication()
        val before=context.cacheDir.listFiles()!!.filter{it.name.startsWith("onda-mix-")}.map{it.name}.toSet()
        val source=File.createTempFile("mix-cancel-",".flac",context.cacheDir).apply{writeBytes(resource("stereo-16.flac"))}
        try {
            try {OndaMixExporter.render(context,Uri.fromFile(source),LabsConfig(),false,{throw CancellationException("cancel")});fail("Deve cancelar")}
            catch(expected:CancellationException) {assertEquals("cancel",expected.message)}
            assertEquals(before,context.cacheDir.listFiles()!!.filter{it.name.startsWith("onda-mix-")}.map{it.name}.toSet())
        } finally {source.delete()}
    }
    @Test fun nonFlacInputReturnsToTheExistingCodecPath() {
        assertFalse(MixFlacReader.decode(ByteArrayInputStream(ByteArray(64)),false,{}, {fail()}, {_,_->fail()},{}))
    }
}
