package com.interbus.ondaplayer.engine

internal object LumeNative {
    val available by lazy { runCatching { System.loadLibrary("ondalume") }.isSuccess }
    external fun open(fd: Int): Long
    external fun info(handle: Long): LongArray
    external fun codec(handle: Long): String
    external fun seek(handle: Long, frame: Long): Boolean
    external fun read(handle: Long, buffer: ByteArray, wide: Boolean): Int
    external fun close(handle: Long)
}
