package com.interbus.ondaplayer.engine

/** A saída em C++ (cpp/lume/output/AAudioOut.cpp). O handle vem de [create] e morre em [destroy]. */
internal object AAudioNative {
    external fun create(rate: Int, wide: Boolean, session: Int, exact: Boolean): Long
    external fun destroy(handle: Long)
    external fun play(handle: Long, force: Boolean): Boolean
    external fun pause(handle: Long)
    external fun flush(handle: Long)
    external fun write(handle: Long, data: ByteArray, offset: Int, length: Int): Int
    external fun played(handle: Long): Long
    external fun underruns(handle: Long): Int
    external fun setVolume(handle: Long, volume: Float)
    external fun setSpeed(handle: Long, speed: Float)
    external fun setExact(handle: Long, exact: Boolean)
}

/**
 * Saída por AAudio. A thread de áudio é a única que troca o [handle]; as outras só o usam com a
 * trava desta classe, para nunca falar com um fluxo já destruído. Abrir e fechar (dezenas de
 * milissegundos) fica fora da trava: a tela lê a posição a cada quadro e não pode esperar.
 */
internal class AAudioSink(private val sessionId: Int) : PcmSink {
    @Volatile private var handle = 0L
    private var rate = 0
    private var wide = false
    private var volume = 1f
    private var speed = 1f
    private var exact = false

    override fun ensure(rate: Int, wide: Boolean): Boolean {
        if (handle != 0L && this.rate == rate && this.wide == wide) return true
        val old = handle
        synchronized(this) { handle = 0L }
        if (old != 0L) AAudioNative.destroy(old)
        if (!LumeNative.available) return false
        val openedExact = synchronized(this) { exact }
        val fresh = AAudioNative.create(rate, wide, sessionId, openedExact)
        if (fresh == 0L) return false
        this.rate = rate
        this.wide = wide
        synchronized(this) {
            AAudioNative.setVolume(fresh, volume)
            AAudioNative.setSpeed(fresh, speed)
            if (exact != openedExact) AAudioNative.setExact(fresh, exact)
            handle = fresh
        }
        return true
    }

    override fun play(force: Boolean): Boolean = handle == 0L || AAudioNative.play(handle, force)
    override fun pause() { if (handle != 0L) AAudioNative.pause(handle) }
    override fun flush() { if (handle != 0L) AAudioNative.flush(handle) }

    override fun write(data: ByteArray, offset: Int, length: Int): Int =
        if (handle == 0L) -1 else AAudioNative.write(handle, data, offset, length)

    @Synchronized
    override fun playedFrames(): Long = if (handle == 0L) 0L else AAudioNative.played(handle)

    @Synchronized
    override fun underruns(): Int = if (handle == 0L) 0 else AAudioNative.underruns(handle)

    override val api: String? get() = if (handle == 0L) null else "AAudio"

    @Synchronized
    override fun setVolume(v: Float) {
        volume = v
        if (handle != 0L) AAudioNative.setVolume(handle, v)
    }

    @Synchronized
    override fun setSpeed(s: Float) {
        speed = s
        if (handle != 0L) AAudioNative.setSpeed(handle, s)
    }

    @Synchronized
    override fun setBitPerfect(on: Boolean) {
        exact = on
        if (handle != 0L) AAudioNative.setExact(handle, on)
    }
}
