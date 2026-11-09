package com.interbus.ondaplayer.engine

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal class NativeFlacFrames private constructor(private var handle: Long) : AutoCloseable {
    @Synchronized
    fun decode(input: ByteBuffer, output: ByteBuffer) {
        check(handle != 0L) { "Decodificador FLAC encerrado" }
        val written = NativeFlacBridge.decode(
            handle, input, input.position(), input.remaining(), output, output.capacity(),
        )
        output.order(ByteOrder.LITTLE_ENDIAN)
        output.limit(written)
        output.position(0)
    }

    @Synchronized
    override fun close() {
        if (handle == 0L) return
        NativeFlacBridge.release(handle)
        handle = 0L
    }

    companion object {
        private val marker = byteArrayOf(0x66, 0x4c, 0x61, 0x43, 0x80.toByte(), 0, 0, 34)

        fun open(initialization: ByteArray, bits: Int): NativeFlacFrames? {
            if (bits != 16 && bits != 24) return null
            val header = when {
                initialization.size >= 42 && (0..3).all { initialization[it] == marker[it] } ->
                    initialization.copyOf(42).also { marker.copyInto(it) }
                initialization.size == 34 -> marker + initialization
                else -> return null
            }
            if (!NativeFlacBridge.available) return null
            return try {
                val handle = NativeFlacBridge.create(header)
                if (handle == 0L) null else NativeFlacFrames(handle)
            } catch (_: IOException) {
                null
            } catch (_: UnsatisfiedLinkError) {
                null
            }
        }
    }
}

internal object NativeFlacBridge {
    val available: Boolean by lazy {
        try {
            System.loadLibrary("onda_flac_jni")
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        }
    }

    external fun create(header: ByteArray): Long
    external fun decode(handle: Long, input: ByteBuffer, offset: Int, length: Int, output: ByteBuffer, capacity: Int): Int
    external fun release(handle: Long)
}
