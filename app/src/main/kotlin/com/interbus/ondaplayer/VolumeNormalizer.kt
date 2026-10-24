package com.interbus.ondaplayer

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.SystemClock
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject

/**
 * Objetivo 3 — normalização de volume que é só normalização de volume.
 *
 * Cada música recebe um ganho fixo (só corte, até −20 dB) a partir da loudness integrada: a do
 * ReplayGain, se o arquivo tiver, ou a medida pelo [LoudnessScanner] em segundo plano e guardada.
 * O ganho entra no `player.setVolume`, como o botão de volume: o Android aplica em ponto flutuante,
 * o Onda não recalcula amostras e o caminho fiel (24 bits) continua disponível com ela ligada.
 * Ligada ou desligada, a qualidade do arquivo é a mesma.
 *
 * Vive na thread principal (a do serviço); o scanner avisa por [handler].
 */
internal class VolumeNormalizer(
    context: Context,
    private val handler: Handler,
    private val onGainChanged: Runnable
) : AutoCloseable {
    private val scanner = LoudnessScanner(context.applicationContext) { id, lufs -> handler.post { measured(id, lufs) } }
    private var enabled = true
    private var currentId = ""
    private var currentTrack: JSONObject? = null
    private var replayGainDb: Double? = null
    private var measuredLufs: Double? = null
    private var source = SOURCE_NONE
    private var targetDb = 0.0
    private var gainDb = 0.0
    private var closed = false
    private val ramp = object : Runnable {
        override fun run() {
            if (closed) return
            val next = NormalizationPolicy.step(gainDb, effectiveTarget(), RAMP_STEP_DB)
            if (next != gainDb) { gainDb = next; onGainChanged.run() }
            if (gainDb != effectiveTarget()) handler.postDelayed(this, RAMP_INTERVAL_MS)
        }
    }

    fun setEnabled(value: Boolean) {
        if (enabled == value) return
        enabled = value
        startRamp()
    }

    fun enabled(): Boolean = enabled

    /** Ganho linear para multiplicar no volume do player (1 = sem mudança). */
    fun gain(): Float = NormalizationPolicy.linear(gainDb)

    /**
     * Música nova (carregada ou transição automática). O ganho troca de uma vez, na fronteira entre
     * músicas; as próximas da fila já entram para medição.
     */
    fun track(track: JSONObject?, queue: JSONArray?) {
        val id = track?.optString("id").orEmpty()
        if (id == currentId && track != null) { prefetch(id, queue); return }
        currentId = id; currentTrack = track
        replayGainDb = null; measuredLufs = null
        if (track == null || track.optBoolean("video")) { source = SOURCE_NONE; targetDb = 0.0 }
        else {
            val cached = scanner.cached(track)
            when {
                cached != null -> { measuredLufs = cached.lufs; source = SOURCE_MEASURED; targetDb = NormalizationPolicy.gainDb(cached.lufs) }
                else -> { source = SOURCE_INTERIM; targetDb = NormalizationPolicy.interimDb(scanner.knownGains()); scanner.request(track, true) }
            }
        }
        handler.removeCallbacks(ramp)
        gainDb = effectiveTarget()
        onGainChanged.run()
        prefetch(id, queue)
    }

    /** REPLAYGAIN_TRACK_GAIN lido pelo Media3 para a música atual: vale mais que a medição. */
    fun replayGain(db: Double?) {
        if (db == null || !db.isFinite() || currentId.isEmpty()) return
        replayGainDb = db
        source = SOURCE_REPLAYGAIN
        targetDb = NormalizationPolicy.gainDb(NormalizationPolicy.loudnessFromReplayGain(db))
        startRamp()
    }

    private fun measured(id: String, lufs: Double?) {
        if (closed || id != currentId || source == SOURCE_REPLAYGAIN) return
        measuredLufs = lufs
        source = SOURCE_MEASURED
        targetDb = NormalizationPolicy.gainDb(lufs)
        startRamp()
    }

    /** O arquivo mudou (etiquetas editadas) ou saiu: esquece a medição guardada. */
    fun forget(id: String) { scanner.forget(id) }

    private fun prefetch(currentId: String, queue: JSONArray?) {
        if (queue == null) return
        var at = -1
        for (i in 0 until queue.length()) if (queue.optJSONObject(i)?.optString("id") == currentId) { at = i; break }
        var added = 0
        var i = at + 1
        while (i < queue.length() && added < PREFETCH) {
            val next = queue.optJSONObject(i++) ?: continue
            if (next.optBoolean("video")) continue
            scanner.request(next, false); added++
        }
    }

    private fun effectiveTarget(): Double = if (enabled) targetDb else 0.0

    private fun startRamp() {
        handler.removeCallbacks(ramp)
        handler.post(ramp)
    }

    /** Para o diagnóstico: de onde veio o ganho e quanto ele é. */
    fun snapshot(): JSONObject = JSONObject()
        .put("enabled", enabled)
        .put("source", if (enabled) source else SOURCE_OFF)
        .put("gainDb", round1(if (enabled) targetDb else 0.0))
        .put("appliedDb", round1(gainDb))
        .put("lufs", (if (source == SOURCE_REPLAYGAIN) replayGainDb?.let { NormalizationPolicy.loudnessFromReplayGain(it) } else measuredLufs)
            ?.let { round1(it) } ?: JSONObject.NULL)
        .put("target", NormalizationPolicy.TARGET_LUFS)

    override fun close() {
        closed = true
        handler.removeCallbacks(ramp)
        scanner.close()
    }

    companion object {
        const val SOURCE_NONE = "none"
        const val SOURCE_OFF = "off"
        const val SOURCE_INTERIM = "interim"
        const val SOURCE_MEASURED = "measured"
        const val SOURCE_REPLAYGAIN = "replaygain"
        private const val PREFETCH = 2
        private const val RAMP_STEP_DB = 0.25
        private const val RAMP_INTERVAL_MS = 25L
        private fun round1(v: Double): Double = Math.round(v * 10) / 10.0
    }
}

/**
 * Mede a loudness integrada (BS.1770) decodificando a música com o MediaCodec do aparelho, numa
 * thread de baixa prioridade, e guarda o resultado por música (tamanho e data do arquivo junto,
 * para medir de novo se o arquivo mudar). Até 10 minutos de áudio por música.
 */
internal class LoudnessScanner(
    private val context: Context,
    private val listener: (String, Double?) -> Unit
) : AutoCloseable {
    class Result(val lufs: Double?)

    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val pending: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val failed: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val urgent: ExecutorService = executor("onda-loudness")
    private val background: ExecutorService = executor("onda-loudness-next")
    @Volatile private var gains: MutableList<Double>? = null
    @Volatile private var closed = false
    @Volatile private var latestUrgent = ""

    private fun executor(name: String): ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, name).apply { priority = Thread.MIN_PRIORITY; isDaemon = true }
    }

    fun cached(track: JSONObject): Result? {
        val id = track.optString("id")
        if (!MainActivity.validId(id)) return null
        return parse(prefs.getString(id, null), signature(track))
    }

    /** Ganhos já conhecidos (para o ganho provisório de uma música ainda não medida). */
    fun knownGains(): List<Double> {
        gains?.let { return synchronized(it) { ArrayList(it) } }
        val list = ArrayList<Double>()
        for (value in prefs.all.values) {
            val lufs = (value as? String)?.substringAfterLast('|')?.toDoubleOrNull() ?: continue
            if (lufs.isFinite()) list.add(NormalizationPolicy.gainDb(lufs))
        }
        val synced = java.util.Collections.synchronizedList(list)
        gains = synced
        return ArrayList(list)
    }

    fun forget(id: String) {
        if (MainActivity.validId(id)) prefs.edit().remove(id).apply()
        failed.remove(id)
    }

    fun request(track: JSONObject, now: Boolean) {
        val id = track.optString("id")
        if (closed || !MainActivity.validId(id) || track.optBoolean("video") || id in failed) return
        if (cached(track) != null || !pending.add(id)) return
        val copy = JSONObject(track.toString())
        if (now) latestUrgent = id
        (if (now) urgent else background).execute { run(id, copy, now) }
    }

    private fun run(id: String, copy: JSONObject, urgentTask: Boolean) {
        // Pulou de música antes da medição começar: a antiga vai para a fila de fundo.
        if (urgentTask && id != latestUrgent && !closed) { background.execute { run(id, copy, false) }; return }
            try {
                if (closed) return
                val lufs = measure(copy)
                prefs.edit().putString(id, signature(copy) + "|" + (lufs?.let { String.format(Locale.ROOT, "%.2f", it) } ?: "NaN")).apply()
                if (lufs != null) gains?.add(NormalizationPolicy.gainDb(lufs))
                listener(id, lufs)
            } catch (_: Exception) {
                failed.add(id)
            } catch (_: LinkageError) {
                failed.add(id)
            } finally {
                pending.remove(id)
            }
    }

    private fun measure(track: JSONObject): Double? {
        val uri = OndaAudioController.sourceUri(context, track)
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            if (uri.scheme == "asset") {
                context.assets.openFd(uri.path.orEmpty().removePrefix("/")).use { fd -> extractor.setDataSource(fd.fileDescriptor, fd.startOffset, fd.length) }
            } else extractor.setDataSource(context, uri, null)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) { trackIndex = i; format = f; break }
            }
            if (trackIndex < 0 || format == null) return null
            extractor.selectTrack(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()
            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var floats = false
            var meter: LoudnessMeter? = null
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            val started = SystemClock.elapsedRealtime()
            var shorts = ShortArray(0)
            var floatBuffer = FloatArray(0)
            while (!closed) {
                if (SystemClock.elapsedRealtime() - started > MAX_WALL_MS) break
                if (!inputDone) {
                    val index = codec.dequeueInputBuffer(10_000)
                    if (index >= 0) {
                        val buffer = codec.getInputBuffer(index)!!
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0) { codec.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone = true }
                        else { codec.queueInputBuffer(index, 0, size, extractor.sampleTime, 0); extractor.advance() }
                    }
                }
                val out = codec.dequeueOutputBuffer(info, 10_000)
                if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val f = codec.outputFormat
                    rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE); channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    floats = Build.VERSION.SDK_INT >= 24 && f.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                        f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                    meter = null
                } else if (out >= 0) {
                    if (meter == null) meter = LoudnessMeter(rate, channels.coerceIn(1, 8))
                    val buffer = codec.getOutputBuffer(out)
                    if (buffer != null && info.size > 0 && channels in 1..8) {
                        buffer.position(info.offset); buffer.limit(info.offset + info.size)
                        val ordered = buffer.order(ByteOrder.nativeOrder())
                        if (floats) {
                            val n = info.size / 4
                            if (floatBuffer.size < n) floatBuffer = FloatArray(n)
                            ordered.asFloatBuffer().get(floatBuffer, 0, n)
                            meter.addFloat(floatBuffer, 0, n)
                        } else {
                            val n = info.size / 2
                            if (shorts.size < n) shorts = ShortArray(n)
                            ordered.asShortBuffer().get(shorts, 0, n)
                            meter.addPcm16(shorts, 0, n)
                        }
                    }
                    codec.releaseOutputBuffer(out, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                    if ((meter?.seconds() ?: 0.0) >= MAX_AUDIO_SECONDS) break
                }
            }
            if (closed) throw InterruptedException()
            return meter?.integrated()
        } finally {
            try { codec?.stop() } catch (_: RuntimeException) {}
            try { codec?.release() } catch (_: RuntimeException) {}
            extractor.release()
        }
    }

    override fun close() {
        closed = true
        urgent.shutdownNow(); background.shutdownNow()
        try { urgent.awaitTermination(50, TimeUnit.MILLISECONDS) } catch (_: InterruptedException) {}
    }

    companion object {
        private const val PREFS = "onda_loudness"
        private const val MAX_AUDIO_SECONDS = 600.0
        private const val MAX_WALL_MS = 90_000L

        /** Identidade do arquivo medido: tamanho e data (mudou o arquivo, mede de novo). */
        @JvmStatic fun signature(track: JSONObject): String =
            "${track.optLong("fileSize", 0)}|${track.optLong("lastModified", 0)}"

        /** "tamanho|data|lufs" → resultado, se a assinatura ainda bate. "NaN" = silêncio. */
        @JvmStatic fun parse(stored: String?, signature: String): Result? {
            if (stored == null) return null
            val cut = stored.lastIndexOf('|')
            if (cut <= 0 || stored.substring(0, cut) != signature) return null
            val text = stored.substring(cut + 1)
            if (text == "NaN") return Result(null)
            val value = text.toDoubleOrNull() ?: return null
            return if (value.isFinite() && value > -100 && value < 10) Result(value) else null
        }
    }
}
