package com.interbus.ondaplayer.engine.sixcc

import java.nio.ByteBuffer

/** Output boundary for deterministic lifecycle tests; production always uses Native6cc. */
internal interface NativeOutput {
    fun open(rate:Int,channels:Int,encoding:Int,exclusive:Boolean=false,lowLatency:Boolean=false):Long
    fun close(handle:Long)
    fun play(handle:Long)
    fun pause(handle:Long)
    fun volume(handle:Long,value:Float)
    fun write(handle:Long,buffer:ByteBuffer,offset:Int,frames:Int,bytesPerFrame:Int):Int
    fun fault(handle:Long):Int
    fun pending(handle:Long):Boolean
    fun position(handle:Long):Long
    fun finish(handle:Long)
    fun stats(handle:Long):LongArray
}
