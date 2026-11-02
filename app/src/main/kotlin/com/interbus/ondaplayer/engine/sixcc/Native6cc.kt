package com.interbus.ondaplayer.engine.sixcc

import java.nio.ByteBuffer

/** Only called by the decoder/playback threads. No Java call is made by an AAudio callback. */
internal object Native6cc:NativeOutput {
    init {System.loadLibrary("onda6cc");SixCcStatus.nativeLoaded=true}
    external fun latestError():Int
    external override fun open(rate:Int,channels:Int,encoding:Int,exclusive:Boolean,lowLatency:Boolean):Long
    external override fun close(handle:Long)
    external override fun play(handle:Long)
    external override fun pause(handle:Long)
    external override fun volume(handle:Long,value:Float)
    external override fun write(handle:Long,buffer:ByteBuffer,offset:Int,frames:Int,bytesPerFrame:Int):Int
    external override fun fault(handle:Long):Int
    external override fun pending(handle:Long):Boolean
    external override fun position(handle:Long):Long
    external override fun finish(handle:Long)
    external override fun stats(handle:Long):LongArray
    external fun decoderOpen(info:ByteArray):Long
    external fun decode(handle:Long,input:ByteBuffer,offset:Int,length:Int,output:ByteBuffer,reset:Boolean):Int
    external fun decoderClose(handle:Long)
}
