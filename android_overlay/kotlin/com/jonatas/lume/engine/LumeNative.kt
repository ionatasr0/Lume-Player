package com.jonatas.lume.engine

internal object LumeNative {
    val available by lazy { runCatching { System.loadLibrary("lume") }.isSuccess }
    external fun open(fd: Int): Long
    external fun info(handle: Long): LongArray
    external fun codec(handle: Long): String
    external fun seek(handle: Long, frame: Long): Boolean
    external fun read(handle: Long, buffer: ByteArray, wide: Boolean): Int
    external fun close(handle: Long)
}
