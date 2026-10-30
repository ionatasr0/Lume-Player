package com.interbus.ondaplayer

import androidx.media3.common.C
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Operação Labs 29/10 — Audio Lab no motor libFLAC → AudioTrack.
 *
 * Mesma matemática do [OndaDspAudioProcessor] (bancos [BiquadCascade] publicados pelo [AudioLabBackend],
 * [RoomEffects], [SamplePeakLimiter], ganho de Forçar volume com rampa por buffer e troca de curva em
 * cross-fade de 5 ms), calculada em double sobre PCM16 **ou float32**: a fonte de 24 bits continua em float
 * até o AudioTrack, sem passar por 16 bits.
 *
 * Desligado (Lab sem curva ativa, Forçar volume em 100% e nenhuma rampa/transição pendente) o buffer não é
 * tocado: [bypass] devolve true e o PCM segue byte a byte igual ao do decoder.
 *
 * Tudo aqui roda na thread de reprodução do Media3; os bancos chegam prontos por uma referência volátil.
 */
internal class OndaFlacDsp(private val lab: AudioLabBackend, private val boost: () -> Float) {
    private var encoding = C.ENCODING_INVALID
    private var channels = 0
    private var rate = 0
    private var current: BiquadCascade? = null
    private var next: BiquadCascade? = null
    private var transition = 0
    private var transitionFrames = 1
    private var supported = false
    private var room: RoomEffects? = null
    private val limiter = SamplePeakLimiter()
    private var lastGain = 1f

    val sampleBytes: Int get() = if (encoding == C.ENCODING_PCM_FLOAT) 4 else 2

    fun configure(encoding: Int, channels: Int, rate: Int) {
        require(encoding == C.ENCODING_PCM_16BIT || encoding == C.ENCODING_PCM_FLOAT) { "PCM não suportado pelo Audio Lab" }
        this.encoding = encoding; this.channels = channels; this.rate = rate
        supported = channels in 1..2 && rate >= 8000
        room = RoomEffects(Math.max(8000, rate))
        transitionFrames = Math.max(1, rate / 200)
        flush()
        if (rate > 0) lab.prepare(rate, channels)
    }

    /** Busca/troca de faixa: zera estados dos filtros e do limitador; a próxima curva entra sem cross-fade. */
    fun flush() {
        current = null; next = null; transition = 0
        room?.reset()
        limiter.prepare(rate)
        lab.spectrum.reset(rate)
        lab.flushed()
    }

    fun reset() { flush(); lastGain = 1f }

    private fun target(): Float = OndaLoudness.clampBoost(boost())

    /** Atualiza a curva pedida. true = este buffer pode seguir intacto (nenhum processamento audível). */
    fun bypass(): Boolean {
        val requested = lab.requested()
        if (current == null) {
            current = requested
            if (requested != null) lab.applied(requested, supported)
        } else if (next == null && requested !== current) {
            val old = current!!
            if (requested != null && !active(old) && !active(requested)) {
                // Nada soava antes nem depois: troca direta, sem cross-fade a calcular.
                current = requested; lab.applied(requested, supported)
            } else { next = requested; transition = 0 }
        }
        return next == null && !active(current) && target() == 1f && lastGain == 1f
    }

    private fun active(bank: BiquadCascade?) = supported && bank != null && bank.config.enabled

    /** Espectro do Pro também com o caminho intacto (só lê; não muda posição nem bytes). */
    fun tap(pcm: ByteBuffer) { if (supported) capture(pcm) }

    /**
     * Processa `input` (de position a limit) em `output` (mesmo layout, ordem nativa). Não move `input`.
     * Chame depois de [bypass] ter devolvido false.
     */
    fun process(input: ByteBuffer, output: ByteBuffer) {
        val bytes = input.remaining()
        val frameBytes = channels * sampleBytes
        require(frameBytes > 0 && bytes % frameBytes == 0) { "PCM buffer does not contain complete frames" }
        val frames = bytes / frameBytes
        if (frames == 0) return
        val src = input.duplicate().order(ByteOrder.nativeOrder())
        val out = output.order(ByteOrder.nativeOrder())
        val float = encoding == C.ENCODING_PCM_FLOAT
        val start = src.position()
        val bank = current
        val pending = next
        val effects = room
        if (effects != null && bank != null)
            effects.target(if (pending != null && pending.config.enabled && pending.config.pro) pending.config else bank.config)
        val from = lastGain
        val to = target()
        lastGain = to
        val unityGain = from == 1f && to == 1f
        var p = start
        for (frame in 0 until frames) {
            val gain = from + (to - from) * ((frame + 1.0) / frames)
            val mix = if (next != null) Math.min(1.0, (transition + 1.0) / transitionFrames) else 0.0
            val aBank = current
            val bBank = next
            val labOn = supported && ((aBank != null && aBank.config.enabled) || (bBank != null && bBank.config.enabled))
            val pro = labOn && ((aBank != null && aBank.config.enabled && aBank.config.pro) || (bBank != null && bBank.config.enabled && bBank.config.pro))
            if (pro) {
                val x = read(src, p, float) * gain
                val y = if (channels == 2) read(src, p + sampleBytes, float) * gain else x
                var l: Double
                var r: Double
                val fx = effects!!
                if (bBank != null && (!bBank.config.enabled || !bBank.config.pro)) {
                    var a = aBank!!.process(x, 0)
                    var b = if (channels == 2) aBank.process(y, 1) else a
                    fx.process(a, b, channels == 2); a = fx.left; b = fx.right
                    val safety = limiter.gainFor(Math.max(Math.abs(a), Math.abs(b)))
                    var u = bBank.process(x, 0)
                    var v = if (channels == 2) bBank.process(y, 1) else u
                    if (bBank.config.enabled || !unityGain) {
                        u = OndaLoudness.softLimit(u.toFloat()).toDouble()
                        v = OndaLoudness.softLimit(v.toFloat()).toDouble()
                    }
                    l = a * safety * (1 - mix) + u * mix
                    r = b * safety * (1 - mix) + v * mix
                } else {
                    l = filtered(x, 0, mix); r = if (channels == 2) filtered(y, 1, mix) else l
                    fx.process(l, r, channels == 2); l = fx.left; r = fx.right
                    val safety = limiter.gainFor(Math.max(Math.abs(l), Math.abs(r)))
                    l *= safety; r *= safety
                }
                write(out, l, float)
                if (channels == 2) write(out, r, float)
            } else for (channel in 0 until channels) {
                val at = p + channel * sampleBytes
                var value = read(src, at, float) * gain
                if (labOn) value = filtered(value, channel, mix)
                if (!labOn && unityGain) copy(src, at, out, float)
                else write(out, if (value.isFinite()) OndaLoudness.softLimit(value.toFloat()).toDouble() else 0.0, float)
            }
            p += frameBytes
            val transitionTo = next
            if (transitionTo != null && ++transition >= transitionFrames) {
                current = transitionTo; next = null; transition = 0
                if (!transitionTo.config.enabled || !transitionTo.config.pro) effects?.reset()
                lab.applied(transitionTo, supported)
            }
        }
        lab.processedFrames += frames
        if (supported) {
            val view = output.duplicate().order(ByteOrder.nativeOrder())
            view.limit(view.position()); view.position(view.position() - bytes)
            capture(view)
        }
    }

    private fun filtered(value: Double, channel: Int, mix: Double): Double {
        val a = current?.process(value, channel) ?: value
        val b = next?.process(value, channel) ?: a
        return a + (b - a) * mix
    }

    private fun capture(pcm: ByteBuffer) {
        if (encoding == C.ENCODING_PCM_FLOAT) lab.spectrum.captureFloat(pcm, channels)
        else lab.spectrum.capture(pcm.duplicate().order(ByteOrder.nativeOrder()), channels)
    }

    companion object {
        private fun read(buffer: ByteBuffer, at: Int, float: Boolean): Double =
            if (float) buffer.getFloat(at).toDouble() else buffer.getShort(at) / 32768.0

        /** Float: sem quantização (a precisão de 24 bits continua); PCM16: o mesmo arredondamento do processador antigo. */
        private fun write(buffer: ByteBuffer, value: Double, float: Boolean) {
            val v = if (value.isFinite()) value else 0.0
            if (float) buffer.putFloat(Math.max(-1.0, Math.min(1.0, v)).toFloat())
            else buffer.putShort(Math.max(-32768L, Math.min(32767L, Math.round(v * 32767))).toShort())
        }

        private fun copy(src: ByteBuffer, at: Int, out: ByteBuffer, float: Boolean) {
            if (float) out.putFloat(src.getFloat(at)) else out.putShort(src.getShort(at))
        }
    }
}

/**
 * Camada entre o renderer libFLAC e o DefaultAudioSink: processa cada buffer uma vez, numa cópia direta
 * reutilizada, e mantém o contrato do Media3 de reenviar o MESMO buffer enquanto a escrita é parcial.
 * Com o Lab desligado, repassa o buffer original (PCM inalterado).
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class OndaFlacDspSink(
    sink: androidx.media3.exoplayer.audio.AudioSink, private val dsp: OndaFlacDsp, private val stats: OndaFlacRendererStats
) : androidx.media3.exoplayer.audio.ForwardingAudioSink(sink) {
    private var source: ByteBuffer? = null
    private var target: ByteBuffer? = null
    private var sourceStart = 0
    private var scratch: ByteBuffer = ByteBuffer.allocateDirect(0)

    override fun configure(config: androidx.media3.exoplayer.audio.AudioSink.AudioSinkConfig) {
        clear()
        val format = config.format
        dsp.configure(format.pcmEncoding, format.channelCount, format.sampleRate)
        super.configure(config)
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        // Media3 requires the same input until handleBuffer returns true. Do not silently discard
        // a partially written PCM copy if a caller violates that contract.
        check(source == null || buffer === source) { "Pending FLAC PCM must be consumed before replacing its buffer" }
        var out = if (buffer === source) target else null
        if (out == null) {
            source = buffer; sourceStart = buffer.position()
            out = if (!buffer.hasRemaining() || dsp.bypass()) { dsp.tap(buffer); buffer } else processed(buffer)
            target = out
            stats.dspApplied = out !== buffer
        }
        val done = super.handleBuffer(out, presentationTimeUs, encodedAccessUnitCount)
        // Reflete no buffer do decoder o quanto da cópia já foi escrito (layout idêntico, 1:1 em bytes).
        if (out !== buffer) buffer.position(if (done) buffer.limit() else sourceStart + out.position())
        if (done) clear()
        return done
    }

    private fun processed(input: ByteBuffer): ByteBuffer {
        val bytes = input.remaining()
        if (scratch.capacity() < bytes) scratch = ByteBuffer.allocateDirect(Math.max(bytes, scratch.capacity() * 2)).order(ByteOrder.nativeOrder())
        scratch.clear()
        dsp.process(input, scratch)
        scratch.flip()
        return scratch
    }

    private fun clear() { source = null; target = null }
    override fun flush() { clear(); dsp.flush(); super.flush() }
    override fun reset() { clear(); dsp.reset(); stats.dspApplied = false; super.reset() }
}
