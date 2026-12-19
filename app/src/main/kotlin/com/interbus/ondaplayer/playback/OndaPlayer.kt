package com.interbus.ondaplayer.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.widget.Toast
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.engine.EngineStatus
import com.interbus.ondaplayer.engine.FxProcessor
import com.interbus.ondaplayer.engine.LumeNative
import com.interbus.ondaplayer.engine.OndaEngine
import com.interbus.ondaplayer.engine.PcmOut
import com.interbus.ondaplayer.radio.RadioLive
import com.interbus.ondaplayer.radio.RadioSession
import com.interbus.ondaplayer.radio.RadioStation
import java.util.UUID
import java.util.concurrent.locks.LockSupport

/**
 * O player do Onda, inteiro: fila, aleatório, repetição, foco de áudio e a thread que lê o PCM do
 * Lume e entrega à saída ([PcmOut]). Não há Media3, MediaCodec nem outro decodificador.
 *
 * Tudo o que muda a fila ou o estado roda na thread principal. A thread de áudio só lê o que a
 * principal publica ([cmd] e [nextItem]) e devolve "marcas" (qual faixa e qual quadro foi escrito
 * em cada posição da saída). A posição e a troca de faixa saem dessas marcas, olhando quantos
 * quadros já saíram pelo alto-falante: por isso a faixa só muda no momento em que a nova começa a
 * tocar, mesmo com o buffer da saída cheio.
 */
object OndaPlayer {
    const val REPEAT_OFF = 0
    const val REPEAT_ONE = 1
    const val REPEAT_ALL = 2

    /** Uma ocorrência na fila: a mesma música repetida tem chaves diferentes. */
    class Item(
        val key: String,
        val id: Long,
        val uri: Uri,
        val title: String,
        val artist: String,
        val album: String,
        val albumId: Long,
        val durationMs: Long,
        /** Emissora ao vivo (Lume FM); null nas músicas do aparelho. */
        val radio: RadioStation? = null,
    ) {
        val isRadio: Boolean get() = radio != null
    }

    interface Listener {
        /** Sempre na thread principal. [discontinuity]: a posição pulou (seek ou troca de faixa). */
        fun onPlayerChanged(timelineChanged: Boolean, discontinuity: Boolean)
    }

    fun newKey(): String = UUID.randomUUID().toString()

    // ── Estado (thread principal) ──

    private val main = Handler(Looper.getMainLooper())
    private lateinit var app: Context
    private lateinit var audio: AudioManager
    private lateinit var out: PcmOut
    private var inited = false
    private var sessionId = 0

    private val queue = ArrayList<Item>()
    private var idx = 0
    private var order = ArrayList<Int>()
    private var shuffleOn = false
    private var repeatMode = REPEAT_OFF
    private var wantPlay = false
    private var isEnded = false
    private var isFailed = false
    private var isHeld = false
    private var pendingStartMs = 0L
    private var userVolume = 1f
    private var duck = 1f
    private var resumeOnGain = false
    private val listeners = ArrayList<Listener>()

    val audioSessionId: Int get() = sessionId
    val items: List<Item> get() = queue
    val index: Int get() = idx
    val current: Item? get() = queue.getOrNull(idx)
    val shuffle: Boolean get() = shuffleOn
    val repeat: Int get() = repeatMode
    val playWhenReady: Boolean get() = wantPlay
    val ended: Boolean get() = isEnded
    val isPlaying: Boolean get() = wantPlay && !isEnded && !isFailed && !isHeld && current != null
    val speed: Float get() = if (inited) out.currentSpeed else 1f

    @Volatile var skipSilence = false

    var volume: Float
        get() = userVolume
        set(v) { userVolume = v; applyVolume() }

    /** Rádio: "anterior" e "próxima" (também na notificação e no fone) trocam de emissora. */
    var radioStep: ((Int) -> Unit)? = null

    fun addListener(l: Listener) { if (l !in listeners) listeners.add(l) }
    fun removeListener(l: Listener) { listeners.remove(l) }

    fun init(context: Context) {
        if (inited) return
        app = context.applicationContext
        audio = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        sessionId = audio.generateAudioSessionId()
        out = PcmOut(sessionId)
        inited = true
        thread = Thread(::audioLoop, "Onda:Audio").apply { isDaemon = true; start() }
    }

    // ── Leitura ──

    fun positionMs(): Long {
        if (!inited) return 0L
        if (isEnded) return durationMs()
        val played = out.playedFrames()
        val m = effectiveMark(played) ?: return pendingStartMs
        return ((m.mediaFrame + (played - m.outStart)).coerceAtLeast(0L) * 1000L / m.rate)
    }

    fun durationMs(): Long {
        val item = current ?: return 0L
        return knownDurations[item.key] ?: item.durationMs
    }

    /** Índices da fila, na ordem em que tocam depois da atual (respeita o aleatório; sem repetição). */
    fun upcomingIndices(): List<Int> {
        val s = sequence()
        val p = s.indexOf(idx)
        return if (p < 0) emptyList() else s.subList(p + 1, s.size).toList()
    }

    // ── Fila ──

    fun setItems(list: List<Item>, start: Int, startMs: Long) {
        queue.clear()
        queue.addAll(list)
        idx = start.coerceIn(0, (queue.size - 1).coerceAtLeast(0))
        rebuildOrder()
        isEnded = false; isFailed = false; isHeld = false
        pendingStartMs = startMs.coerceAtLeast(0L)
        restart()
        changed(timeline = true, disc = true)
    }

    /** Insere [list] em [at]. [nextInOrder]: no aleatório, entra logo depois da atual (senão, no fim). */
    fun insertItems(at: Int, list: List<Item>, nextInOrder: Boolean) {
        if (list.isEmpty()) return
        val wasEmpty = queue.isEmpty()
        val pos = at.coerceIn(0, queue.size)
        queue.addAll(pos, list)
        if (wasEmpty) {
            idx = 0
            rebuildOrder()
            pendingStartMs = 0L
            restart()
        } else {
            if (pos <= idx) idx += list.size
            val shifted = ArrayList<Int>(order.map { if (it >= pos) it + list.size else it })
            val fresh = (pos until pos + list.size).toList()
            val p = shifted.indexOf(idx)
            if (nextInOrder && p >= 0) shifted.addAll(p + 1, fresh) else shifted.addAll(fresh)
            order = shifted
            recomputeNext()
        }
        changed(timeline = true, disc = wasEmpty)
    }

    fun removeAt(i: Int) {
        if (i !in queue.indices) return
        val removingCurrent = i == idx
        val s = sequence()
        val p = s.indexOf(idx)
        val followKey = if (removingCurrent) queue.getOrNull(s.getOrNull(p + 1) ?: s.getOrNull(p - 1) ?: -1)?.key else null
        queue.removeAt(i)
        order = ArrayList(order.filter { it != i }.map { if (it > i) it - 1 else it })
        if (queue.isEmpty()) {
            idx = 0
            isEnded = false; isFailed = false
            pendingStartMs = 0L
            restart()
            OndaEngine.clear()
            changed(timeline = true, disc = true)
            return
        }
        if (removingCurrent) {
            idx = queue.indexOfFirst { it.key == followKey }.coerceAtLeast(0).coerceAtMost(queue.lastIndex)
            pendingStartMs = 0L
            isEnded = false
            restart()
        } else {
            if (i < idx) idx--
            recomputeNext()
        }
        changed(timeline = true, disc = removingCurrent)
    }

    /** O item em [from] passa a ficar em [to] (já contando a fila sem ele). */
    fun move(from: Int, to: Int) {
        if (from !in queue.indices || to !in queue.indices || from == to) return
        val curKey = current?.key
        val item = queue.removeAt(from)
        queue.add(to, item)
        val map = IntArray(queue.size) { old ->
            when {
                old == from -> to
                from < to && old in (from + 1)..to -> old - 1
                from > to && old in to until from -> old + 1
                else -> old
            }
        }
        order = ArrayList(order.map { map[it] })
        idx = queue.indexOfFirst { it.key == curKey }.coerceAtLeast(0)
        recomputeNext()
        changed(timeline = true, disc = false)
    }

    /** Troca os dados de um item (etiquetas editadas) sem mexer na tocada. */
    fun replaceItem(i: Int, item: Item) {
        if (i !in queue.indices) return
        queue[i] = item
        changed(timeline = true, disc = false)
    }

    // ── Navegação ──

    fun seekTo(index: Int, posMs: Long) {
        if (index !in queue.indices) return
        idx = index
        pendingStartMs = posMs.coerceAtLeast(0L)
        isEnded = false; isFailed = false; isHeld = false
        restart()
        changed(timeline = false, disc = true)
    }

    fun seekToPosition(ms: Long) = seekTo(idx, ms)

    fun next() {
        if (current?.isRadio == true) { radioStep?.invoke(1); return }
        val n = nextIndex(auto = false)
        if (n >= 0) seekTo(n, 0L)
    }

    fun previous() {
        if (queue.isEmpty()) return
        if (current?.isRadio == true) { radioStep?.invoke(-1); return }
        val s = sequence()
        val p = s.indexOf(idx)
        val back = when {
            p > 0 -> s[p - 1]
            repeatMode != REPEAT_OFF && s.size > 1 -> s.last()
            else -> -1
        }
        if (positionMs() > PREVIOUS_RESTART_MS || back < 0) seekTo(idx, 0L) else seekTo(back, 0L)
    }

    // ── Reprodução ──

    fun play() {
        if (queue.isEmpty() || isHeld) return
        if (!requestFocus()) return
        resumeOnGain = false
        wantPlay = true
        startService()
        if (current?.isRadio == true) {
            // Já está abrindo esta mesma rádio (ex.: tocar logo depois de escolher): não reabre.
            if (!isFailed && cmd.item?.key == current?.key) {
                publishPlay()
                changed(timeline = false, disc = false)
                return
            }
            // Rádio volta sempre ao vivo: reconecta em vez de tocar o que ficou guardado.
            isEnded = false; isFailed = false
            restart()
            changed(timeline = false, disc = true)
            return
        }
        if (isEnded) {
            isEnded = false
            idx = sequence().firstOrNull() ?: 0
            pendingStartMs = 0L
            restart()
            changed(timeline = false, disc = true)
            return
        }
        if (isFailed) {
            isFailed = false
            restart()
            changed(timeline = false, disc = true)
            return
        }
        publishPlay()
        changed(timeline = false, disc = false)
    }

    /** O serviço mostra a notificação, a sessão de mídia e mantém o processo vivo com a tela apagada. */
    private fun startService() {
        runCatching {
            androidx.core.content.ContextCompat.startForegroundService(app, Intent(app, PlaybackService::class.java))
        }
    }

    fun pause() {
        resumeOnGain = false
        stop(keepFocus = false)
    }

    /** [keepFocus]: pausa por perda temporária de foco (ligação); sem o foco o sistema não avisa quando voltar. */
    private fun stop(keepFocus: Boolean) {
        if (!wantPlay) return
        wantPlay = false
        if (!keepFocus) abandonFocus()
        // Rádio pausada não fica baixando: a conexão fecha e volta ao vivo no play.
        if (current?.isRadio == true) restart() else publishPlay()
        changed(timeline = false, disc = false)
    }

    fun setShuffle(on: Boolean) {
        if (shuffleOn == on) return
        shuffleOn = on
        rebuildOrder()
        recomputeNext()
        changed(timeline = false, disc = false)
    }

    fun setRepeat(mode: Int) {
        repeatMode = mode
        recomputeNext()
        changed(timeline = false, disc = false)
    }

    /** No aleatório: o que já tocou, a atual e, depois, [upcoming] nesta ordem. */
    fun setUpcomingOrder(upcoming: List<Int>) {
        if (!shuffleOn || queue.isEmpty()) return
        val p = order.indexOf(idx)
        if (p < 0) return
        val before = order.subList(0, p).toList()
        val used = HashSet<Int>(before).apply { add(idx); addAll(upcoming) }
        val rest = queue.indices.filter { it !in used }
        val next = (before + idx + upcoming.filter { it in queue.indices && it != idx } + rest).distinct()
        if (next.size != queue.size) return
        order = ArrayList(next)
        recomputeNext()
        changed(timeline = false, disc = false)
    }

    /** Solta o arquivo da faixa (para regravar etiquetas) sem perder a fila. */
    fun hold() {
        isHeld = true
        restart()
        changed(timeline = false, disc = false)
    }

    fun resumeAfterHold(index: Int, posMs: Long, play: Boolean) {
        isHeld = false
        seekTo(index, posMs)
        if (play) play()
    }

    fun setSpeed(s: Float) {
        if (!inited) return
        out.setSpeed(s)
        changed(timeline = false, disc = true)
    }

    // ── Ordem, repetição e próxima faixa ──

    private fun sequence(): List<Int> =
        if (shuffleOn && order.size == queue.size) order else queue.indices.toList()

    private fun rebuildOrder() {
        order = if (shuffleOn && queue.isNotEmpty()) {
            ArrayList<Int>().apply {
                add(idx)
                addAll(queue.indices.filter { it != idx }.shuffled())
            }
        } else ArrayList(queue.indices.toList())
    }

    /** A faixa seguinte: sozinha ([auto]) a repetição de uma faixa repete; no botão, não. */
    private fun nextIndex(auto: Boolean): Int {
        if (queue.isEmpty()) return -1
        if (auto && repeatMode == REPEAT_ONE) return idx
        val s = sequence()
        val p = s.indexOf(idx)
        if (p >= 0 && p + 1 < s.size) return s[p + 1]
        return if (repeatMode != REPEAT_OFF && s.isNotEmpty()) s[0] else -1
    }

    private fun recomputeNext() {
        nextItem = queue.getOrNull(nextIndex(auto = true))
    }

    // ── Publicação para a thread de áudio ──

    private class Cmd(val gen: Int, val item: Item?, val startMs: Long, val play: Boolean)

    private class Mark(val outStart: Long, val key: String, val mediaFrame: Long, val rate: Int, val durationMs: Long, val status: EngineStatus)

    @Volatile private var cmd = Cmd(0, null, 0L, false)
    @Volatile private var nextItem: Item? = null
    @Volatile private var eosOut = -1L
    private val marks = ArrayList<Mark>()
    private val knownDurations = HashMap<String, Long>()
    private var thread: Thread? = null

    /** Muda o alvo da thread de áudio (outra faixa ou outra posição): zera marcas e fim de fila. */
    private fun restart() {
        synchronized(marks) {
            marks.clear()
            eosOut = -1L
            val item = current
            cmd = Cmd(cmd.gen + 1, if (isHeld || (item?.isRadio == true && !wantPlay)) null else item, pendingStartMs, shouldRun())
        }
        recomputeNext()
        wake()
        ensureTicker()
    }

    private fun publishPlay() {
        val c = cmd
        cmd = Cmd(c.gen, c.item, c.startMs, shouldRun())
        wake()
        ensureTicker()
    }

    private fun shouldRun() = wantPlay && !isEnded && !isFailed && !isHeld

    private fun wake() { thread?.let { LockSupport.unpark(it) } }

    private fun effectiveMark(played: Long): Mark? = synchronized(marks) {
        var found: Mark? = null
        for (i in marks.indices.reversed()) {
            if (marks[i].outStart <= played) { found = marks[i]; break }
        }
        found
    }

    // ── Relógio: troca de faixa e fim da fila, olhando o que já saiu ──

    private var tickerOn = false
    private var reported: EngineStatus? = null
    private var eosWaitedMs = 0L
    private var lastTickAt = 0L
    private val tick = object : Runnable {
        override fun run() {
            onTick()
            if (shouldRun() && queue.isNotEmpty()) main.postDelayed(this, TICK_MS) else tickerOn = false
        }
    }

    private fun ensureTicker() {
        if (tickerOn || !shouldRun() || queue.isEmpty()) return
        tickerOn = true
        lastTickAt = SystemClock.elapsedRealtime()
        main.postDelayed(tick, TICK_MS)
    }

    private fun onTick() {
        val now = SystemClock.elapsedRealtime()
        val dt = (now - lastTickAt).coerceIn(0L, 200L)
        lastTickAt = now
        val played = out.playedFrames()
        var m: Mark? = null
        synchronized(marks) {
            for (i in marks.indices.reversed()) {
                if (marks[i].outStart <= played) {
                    m = marks[i]
                    if (i > 0) marks.subList(0, i).clear()
                    break
                }
            }
        }
        val mark = m
        if (mark != null) {
            knownDurations[mark.key] = mark.durationMs
            if (current?.key != mark.key) {
                val i = queue.indexOfFirst { it.key == mark.key }
                if (i >= 0) {
                    idx = i
                    pendingStartMs = 0L
                    recomputeNext()
                    reported = mark.status
                    OndaEngine.report(mark.status.codec, mark.status.bitsPerSample, mark.status.sampleRate, mark.status.channels, mark.status.floatOutput)
                    changed(timeline = false, disc = true)
                }
            } else if (mark.status != reported) {
                reported = mark.status
                OndaEngine.report(mark.status.codec, mark.status.bitsPerSample, mark.status.sampleRate, mark.status.channels, mark.status.floatOutput)
                changed(timeline = false, disc = false)
            }
        }
        val eos = eosOut
        if (eos >= 0) {
            if (played >= eos) onQueueEnded() else {
                // Reserva: se o hardware não avisar, o tempo restante decide o fim.
                eosWaitedMs += dt
                val remainingMs = ((eos - played) * 1000L / (mark?.rate ?: 44100) / speed.coerceAtLeast(0.1f)).toLong()
                if (eosWaitedMs > remainingMs + END_SLACK_MS && eosWaitedMs > END_SLACK_MS) onQueueEnded()
            }
        } else eosWaitedMs = 0L
    }

    private fun onQueueEnded() {
        eosOut = -1L
        eosWaitedMs = 0L
        isEnded = true
        abandonFocus()
        publishPlay()
        changed(timeline = false, disc = true)
    }

    // ── Avisos ──

    private fun changed(timeline: Boolean, disc: Boolean) {
        syncSystem()
        for (l in listeners.toList()) l.onPlayerChanged(timeline, disc)
    }

    private fun fail(message: String) {
        isFailed = true
        wantPlay = false
        abandonFocus()
        if (current?.isRadio == true) {
            current?.radio?.let { st -> RadioLive.update(st.id) { it.copy(state = RadioLive.State.Failed(message)) } }
            restart()
        } else publishPlay()
        Toast.makeText(app, message, Toast.LENGTH_SHORT).show()
        changed(timeline = false, disc = false)
    }

    // ── Foco de áudio, fone desconectado e tela apagada ──

    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()
    private var focusRequest: AudioFocusRequest? = null
    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                duck = 1f
                applyVolume()
                if (resumeOnGain) { resumeOnGain = false; play() }
            }
            AudioManager.AUDIOFOCUS_LOSS -> { resumeOnGain = false; pause() }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> if (isPlaying) { stop(keepFocus = true); resumeOnGain = true }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> { duck = 0.2f; applyVolume() }
        }
    }

    private fun requestFocus(): Boolean {
        val request = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener(focusListener, main)
            .build().also { focusRequest = it }
        return audio.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonFocus() {
        duck = 1f
        applyVolume()
        focusRequest?.let { runCatching { audio.abandonAudioFocusRequest(it) } }
    }

    private fun applyVolume() {
        if (inited) out.setVolume((userVolume * duck).coerceIn(0f, 1f))
    }

    private var wakeLock: PowerManager.WakeLock? = null
    private var noisyRegistered = false
    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (OndaSettings.playback.value.pauseOnDisconnect) pause()
        }
    }

    /** Wake lock e aviso de "fone desconectado" só enquanto toca. */
    private fun syncSystem() {
        if (!inited) return
        if (isPlaying) {
            if (wakeLock == null) {
                val pm = app.getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Onda:playback").apply { setReferenceCounted(false) }
            }
            if (wakeLock?.isHeld != true) runCatching { wakeLock?.acquire() }
            if (!noisyRegistered) {
                noisyRegistered = true
                app.registerReceiver(noisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
            }
        } else {
            if (wakeLock?.isHeld == true) runCatching { wakeLock?.release() }
            if (noisyRegistered) {
                noisyRegistered = false
                runCatching { app.unregisterReceiver(noisy) }
            }
        }
    }

    // ── A thread de áudio ──

    private class Session(
        val item: Item,
        val handle: Long,
        var rate: Int,
        val wide: Boolean,
        frames: Long,
        codec: String,
        bits: Int,
        /** Rádio ao vivo: o PCM vem do decodificador do Android, não do Lume. */
        val radio: RadioSession? = null,
    ) {
        val block = if (wide) 8 else 4
        var mediaFrame = 0L
        val durationMs = frames * 1000L / rate
        var status = EngineStatus(true, bits, rate, 2, wide, codec)
        fun close() { if (radio != null) radio.close() else LumeNative.close(handle) }
    }

    /** Mensagem do último erro ao abrir (só a thread de áudio mexe). */
    private var openError: String? = null

    /** Rádio: liga a transmissão e espera o primeiro som (até 25 s), sem travar a troca de emissora. */
    private fun openRadio(item: Item, gen: Int): Session? {
        val st = item.radio ?: return null
        val key = item.key
        RadioLive.update(st.id) { it.copy(state = RadioLive.State.Connecting, songTitle = "") }
        val rs = RadioSession(
            st,
            onTitle = { t -> main.post { onRadioTitle(key, t) } },
            onState = { state -> RadioLive.update(st.id) { it.copy(state = state) } },
        )
        rs.start()
        val err = rs.awaitFirstAudio(25_000L) { cmd.gen == gen }
        if (err != null) {
            rs.close()
            // Trocou de rádio no meio: não é erro para mostrar.
            openError = if (cmd.gen != gen) null else err
            return null
        }
        RadioLive.update(st.id) { it.copy(format = rs.label, bits = rs.bits, sampleRate = rs.rate) }
        return Session(item, 0L, rs.rate, true, 0L, rs.label, rs.bits, rs)
    }

    /** A emissora avisou a música no ar: vira o título; o nome da emissora passa para a linha de baixo. */
    private fun onRadioTitle(key: String, song: String) {
        val i = queue.indexOfFirst { it.key == key }
        if (i < 0) return
        val it = queue[i]
        val st = it.radio ?: return
        RadioLive.update(st.id) { info -> info.copy(songTitle = song) }
        val title = song.takeIf { s -> s.isNotBlank() && !s.equals(st.name, ignoreCase = true) }
        queue[i] = Item(it.key, it.id, it.uri, title ?: st.name, if (title != null) st.name else it.album, it.album, it.albumId, 0L, st)
        changed(timeline = true, disc = false)
    }

    private fun openSession(item: Item, startMs: Long, gen: Int = cmd.gen): Session? {
        openError = null
        if (item.isRadio) return openRadio(item, gen)
        if (!LumeNative.available) return null
        val handle = runCatching {
            app.contentResolver.openFileDescriptor(item.uri, "r")?.use { LumeNative.open(it.fd) }
        }.getOrNull() ?: 0L
        if (handle == 0L) return null
        val meta = LumeNative.info(handle)
        val rate = meta[0].toInt()
        val bits = meta[2].toInt()
        val frames = meta[3]
        if (rate <= 0 || frames <= 0) { LumeNative.close(handle); return null }
        val wide = bits > 16 || bits == 0
        val s = Session(item, handle, rate, wide, frames, LumeNative.codec(handle), bits)
        if (startMs > 0) {
            val frame = startMs * rate / 1000L
            if (frame < frames && LumeNative.seek(handle, frame)) s.mediaFrame = frame
        }
        return s
    }

    private fun seekSession(s: Session, startMs: Long): Boolean {
        if (s.radio != null) return false   // rádio ao vivo não anda: reconecta
        val frame = (startMs * s.rate / 1000L).coerceAtLeast(0L)
        if (!LumeNative.seek(s.handle, frame)) return false
        s.mediaFrame = frame
        return true
    }

    private fun audioLoop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val pcm = ByteArray(CHUNK)
        val fx = FxProcessor()
        var session: Session? = null
        var gen = -1
        var finished = false
        var silentFrames = 0L

        fun ensureOut(s: Session): Boolean {
            if (!out.ensure(s.rate, s.wide)) return false
            fx.configure(s.rate)
            return true
        }

        while (true) {
            val c = cmd
            if (c.gen != gen) {
                gen = c.gen
                finished = false
                silentFrames = 0L
                out.flush()
                fx.reset()
                val sameItem = session != null && c.item != null && session.item.key == c.item.key
                if (sameItem && seekSession(session!!, c.startMs)) {
                    // Mesma faixa: só andou no arquivo, sem reabrir.
                } else {
                    session?.close()
                    session = null
                    val item = c.item
                    if (item != null) {
                        val opened = openSession(item, c.startMs, gen)
                        if (opened == null) {
                            val msg = openError ?: "O motor Lume não conseguiu abrir esta faixa"
                            failLater(gen, msg)
                        } else if (!ensureOut(opened)) {
                            opened.close()
                            failLater(gen, "O aparelho não abriu a saída de áudio")
                        } else session = opened
                    }
                }
            }
            val s = session
            if (s == null || !c.play) {
                out.pause()
                LockSupport.parkNanos(30_000_000L)
                continue
            }
            if (finished) {
                // Fim da fila: deixa o resto do buffer tocar; o relógio principal decide o fim.
                LockSupport.parkNanos(30_000_000L)
                continue
            }
            out.play()

            val radio = s.radio
            val n: Int
            if (radio != null) {
                val r = radio.read(pcm)
                if (r == RadioSession.WAIT) {
                    // Enchendo o buffer da rádio: o que já foi escrito continua tocando.
                    LockSupport.parkNanos(10_000_000L)
                    continue
                }
                if (r == RadioSession.FORMAT) {
                    // A emissora mudou a taxa: termina o que está na saída e abre outra.
                    while (cmd.gen == gen && out.playedFrames() < out.writtenFrames()) {
                        if (!cmd.play) out.pause() else out.play()
                        LockSupport.parkNanos(10_000_000L)
                    }
                    if (cmd.gen != gen) continue
                    synchronized(marks) { if (cmd.gen == gen) marks.clear() }
                    s.rate = radio.rate
                    s.status = EngineStatus(true, radio.bits, radio.rate, 2, true, radio.label)
                    if (!ensureOut(s)) {
                        failLater(gen, "O aparelho não abriu a saída de áudio")
                        finished = true
                    }
                    continue
                }
                if (r <= 0) {
                    failLater(gen, "A rádio saiu do ar")
                    finished = true
                    continue
                }
                if (radio.label != s.status.codec) s.status = s.status.copy(codec = radio.label)
                n = r
            } else {
                n = LumeNative.read(s.handle, pcm, s.wide)
            }
            if (n < 0) {
                failLater(gen, "Erro de leitura no motor Lume")
                finished = true
                continue
            }
            if (n == 0) {
                // Fim da faixa: segue para a próxima sem parar a saída (sem pausa entre faixas).
                val nxt = nextItem
                if (nxt == null) {
                    eosOut = out.writtenFrames()
                    finished = true
                    continue
                }
                val opened = openSession(nxt, 0L)
                if (opened == null) {
                    eosOut = out.writtenFrames()
                    finished = true
                    failLater(gen, "O motor Lume não conseguiu abrir a próxima faixa")
                    continue
                }
                if (opened.rate != s.rate || opened.wide != s.wide) {
                    // Outro formato: deixa a faixa que acabou tocar até o fim e abre outra saída.
                    while (cmd.gen == gen && out.playedFrames() < out.writtenFrames()) {
                        if (!cmd.play) out.pause() else out.play()
                        LockSupport.parkNanos(10_000_000L)
                    }
                    if (cmd.gen != gen) { opened.close(); continue }
                    synchronized(marks) { if (cmd.gen == gen) marks.clear() }
                    if (!ensureOut(opened)) {
                        opened.close()
                        failLater(gen, "O aparelho não abriu a saída de áudio")
                        finished = true
                        continue
                    }
                }
                s.close()
                session = opened
                silentFrames = 0L
                continue
            }

            val frames = n / s.block
            fx.process(pcm, n, s.wide)
            if (skipSilence && radio == null && isSilent(pcm, n, s.wide)) {
                silentFrames += frames
                if (silentFrames > s.rate / 4) {
                    s.mediaFrame += frames
                    continue
                }
            } else silentFrames = 0L

            val mark = Mark(out.writtenFrames(), s.item.key, s.mediaFrame, s.rate, s.durationMs, s.status)
            synchronized(marks) { if (cmd.gen == gen) marks.add(mark) }
            s.mediaFrame += frames

            var off = 0
            while (off < n && cmd.gen == gen) {
                if (cmd.play) out.play() else out.pause()
                val w = out.write(pcm, off, n - off)
                if (w < 0) {
                    failLater(gen, "Erro na saída de áudio ($w)")
                    finished = true
                    break
                }
                if (w == 0) LockSupport.parkNanos(8_000_000L) else off += w
            }
        }
    }

    /**
     * Erro visto na thread de áudio, mostrado na principal só se a pessoa ainda estiver no mesmo
     * pedido. [g] vai por valor: o `gen` do laço muda depois, e comparar com ele fazia um pedido
     * cancelado (troca rápida de rádio) derrubar o seguinte com "Cancelado".
     */
    private fun failLater(g: Int, message: String) {
        main.post { if (cmd.gen == g) fail(message) }
    }

    private fun isSilent(data: ByteArray, length: Int, wide: Boolean): Boolean {
        val buf = java.nio.ByteBuffer.wrap(data, 0, length).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        var i = 0
        if (wide) {
            while (i + 4 <= length) { if (kotlin.math.abs(buf.getFloat(i)) > SILENCE_FLOAT) return false; i += 16 }
        } else {
            while (i + 2 <= length) { if (kotlin.math.abs(buf.getShort(i).toInt()) > SILENCE_PCM16) return false; i += 8 }
        }
        return true
    }

    private const val CHUNK = 32768
    private const val TICK_MS = 40L
    private const val END_SLACK_MS = 400L
    private const val PREVIOUS_RESTART_MS = 3000L
    private const val SILENCE_FLOAT = 0.0015f
    private const val SILENCE_PCM16 = 50
}
