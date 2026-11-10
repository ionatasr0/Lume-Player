package com.interbus.ondaplayer.flow

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import com.interbus.ondaplayer.playback.QueueIdentity
import com.interbus.ondaplayer.playback.QueueOrder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

/** O que a interface precisa saber do Onda Flow. */
data class FlowState(
    val enabled: Boolean = true,
    /** Gerando recomendações agora. */
    val generating: Boolean = false,
    /** Nenhuma fonte confiável devolveu candidatos para a semente atual. */
    val exhausted: Boolean = false,
    /** Fontes que falharam na última geração (rede, catálogo). */
    val failedSources: Set<FlowSource> = emptySet(),
    /** Quantas recomendações ainda vão tocar. */
    val pendingAuto: Int = 0,
    /** Quantas músicas escolhidas pelo usuário ainda vão tocar. */
    val pendingManual: Int = 0,
    /** Título da música que ancorou as recomendações atuais. */
    val seedTitle: String? = null,
)

/**
 * Coordena a fila manual e a automática em cima da única fila real: a timeline do Media3.
 * Itens do Flow levam a marca [FlowQueueTag]; tudo o mais é manual e tem prioridade absoluta.
 *
 * - "Tocar a seguir" entra logo depois da atual.
 * - "Adicionar à fila" entra depois da última manual pendente, antes das recomendações.
 * - Quando a fila manual está acabando, o Flow prepara uma janela pequena de recomendações
 *   depois dela. Repetição explícita (fila ou música) desliga a continuidade.
 * - Voltar usa a própria timeline: nunca gera recomendação nova.
 */
class FlowQueueCoordinator internal constructor(
    private val player: Player,
    private val scope: CoroutineScope,
    private val provider: FlowCandidateProvider,
    private val settings: () -> FlowSettings,
    private val profile: () -> FlowProfile,
    private val favorites: () -> Set<String>,
    private val record: (FlowEvent) -> Unit,
    private val engine: (FlowWeights) -> FlowRecommendationEngine = { FlowRecommendationEngine(it) },
    private val shuffleOrder: (List<Int>) -> Unit = {},
    private val worker: CoroutineDispatcher = Dispatchers.Default,
    private val now: () -> Long = System::currentTimeMillis,
    private val random: () -> Random = { Random.Default },
) : Player.Listener {
    private val _state = MutableStateFlow(FlowState(enabled = settings().enabled))
    val state: StateFlow<FlowState> = _state
    private var generation: Job? = null
    private var generationSeed: String? = null
    /** Semente em geração neste exato momento (protege contra reentrada síncrona). */
    private var inFlight: String? = null
    private var lastKey: String? = null
    private var exhaustedSeed: String? = null
    private var attached = false

    fun attach() {
        if (attached) return
        attached = true
        player.addListener(this)
        lastKey = currentKey()
        refreshCounts()
    }

    fun release() {
        generation?.cancel()
        if (attached) player.removeListener(this)
        attached = false
    }

    // ── Leitura da fila ──

    private fun keyAt(index: Int): String =
        QueueIdentity.key(player.getMediaItemAt(index)) ?: player.currentTimeline.getWindow(index, Timeline.Window()).uid.toString()

    private fun currentKey(): String? = if (player.mediaItemCount == 0) null else keyAt(player.currentMediaItemIndex)

    /** Índices que ainda vão tocar depois da atual, na ordem real (respeita o aleatório). */
    internal fun upcoming(): List<Int> {
        val tl = player.currentTimeline
        if (tl.isEmpty) return emptyList()
        val out = ArrayList<Int>()
        var i = player.currentMediaItemIndex
        while (true) {
            i = tl.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
            if (i == C.INDEX_UNSET || out.size >= player.mediaItemCount) break
            out += i
        }
        return out
    }

    private fun isAuto(index: Int) = FlowQueueTag.isAuto(player.getMediaItemAt(index))

    internal fun pendingManual(): List<Int> = upcoming().filterNot(::isAuto)
    internal fun pendingAuto(): List<Int> = upcoming().filter(::isAuto)

    private fun refreshCounts() {
        // "enabled" é do coordenador (setEnabled); aqui só as contagens mudam.
        _state.value = _state.value.copy(pendingAuto = pendingAuto().size, pendingManual = pendingManual().size)
    }

    // ── Inserção manual ──

    /**
     * Enfileira escolhas do usuário. [next] = logo após a atual; senão, depois da última manual
     * pendente e antes das recomendações.
     */
    fun enqueueManual(items: List<MediaItem>, next: Boolean) {
        if (items.isEmpty()) return
        val manual = items.map { FlowQueueTag.tagged(it, auto = false) }
        manual.forEach { record(FlowEvent.AddedManually(FlowTrack.of(it))) }
        if (player.mediaItemCount == 0) {
            player.setMediaItems(manual)
            player.prepare()
            player.play()
            return
        }
        val up = upcoming()
        val at = when {
            next -> player.currentMediaItemIndex + 1
            player.shuffleModeEnabled -> player.mediaItemCount
            else -> {
                // Último manual pendente na timeline (em ordem sequencial, upcoming é crescente).
                val lastManual = up.lastOrNull { !isAuto(it) }
                if (lastManual != null) lastManual + 1 else player.currentMediaItemIndex + 1
            }
        }
        player.addMediaItems(at, manual)
        if (player.shuffleModeEnabled) {
            val shifted = up.map { if (it >= at) it + manual.size else it }
            val added = (at until at + manual.size).toList()
            val order = if (next) added + shifted else shifted.filterNot(::isAutoShifted) + added + shifted.filter(::isAutoShifted)
            shuffleOrder(order)
        }
        afterQueueChange()
    }

    private fun isAutoShifted(index: Int) = index in 0 until player.mediaItemCount && isAuto(index)

    // ── Comandos do usuário sobre a fila automática ──

    fun setEnabled(enabled: Boolean) {
        // O estado muda antes de mexer na fila: a remoção não pode disparar nova geração.
        _state.value = _state.value.copy(enabled = enabled, exhausted = false)
        if (!enabled) {
            generation?.cancel()
            removePendingAuto()
        } else {
            exhaustedSeed = null
        }
        afterQueueChange()
    }

    /** Troca as recomendações pendentes por novas. */
    fun refreshSuggestions() {
        generation?.cancel()
        generationSeed = null
        exhaustedSeed = null
        removePendingAuto()
        afterQueueChange(force = true)
    }

    fun removeAuto(key: String) {
        val index = (0 until player.mediaItemCount).firstOrNull { keyAt(it) == key } ?: return
        if (!isAuto(index) || index == player.currentMediaItemIndex) return
        player.removeMediaItem(index)
        afterQueueChange()
    }

    /** Uma recomendação vira escolha do usuário: perde a marca e vai para depois da última manual. */
    fun promote(key: String) {
        val index = (0 until player.mediaItemCount).firstOrNull { keyAt(it) == key } ?: return
        if (!isAuto(index)) return
        val item = FlowQueueTag.tagged(player.getMediaItemAt(index), auto = false)
        if (index == player.currentMediaItemIndex) {
            player.replaceMediaItem(index, item)
            afterQueueChange()
            return
        }
        player.removeMediaItem(index)
        enqueueManual(listOf(item), next = false)
    }

    private fun removePendingAuto() {
        pendingAuto().sortedDescending().forEach { if (it != player.currentMediaItemIndex) player.removeMediaItem(it) }
    }

    // ── Continuidade automática ──

    private fun afterQueueChange(force: Boolean = false) {
        refreshCounts()
        maybeTopUp(force)
    }

    /** Decide se é hora de preparar recomendações. Pode ser chamado à vontade: é barato. */
    fun maybeTopUp(force: Boolean = false) {
        val cfg = settings()
        if (!cfg.enabled || !_state.value.enabled || player.mediaItemCount == 0) return
        // Repetição explícita vence a continuidade automática.
        if (player.repeatMode != Player.REPEAT_MODE_OFF) return
        val manual = pendingManual()
        val auto = pendingAuto()
        if (manual.size > 1) return
        if (!force && auto.size >= (cfg.windowSize + 1) / 2) return
        val seedIndex = manual.lastOrNull() ?: player.currentMediaItemIndex
        val seedItem = player.getMediaItemAt(seedIndex)
        val seedKey = keyAt(seedIndex)
        if (!force && seedKey == exhaustedSeed) return
        if (inFlight == seedKey || (generation?.isActive == true && generationSeed == seedKey)) return
        generation?.cancel()
        generationSeed = seedKey
        inFlight = seedKey
        val want = (cfg.windowSize - auto.size).coerceIn(0, FlowSettings.MAX_WINDOW)
        if (want <= 0) return
        val seed = FlowTrack.of(seedItem)
        _state.value = _state.value.copy(generating = true, exhausted = false, seedTitle = seed.title)
        // Tudo o que vem do player é lido aqui, na thread dele; a pontuação roda fora da principal.
        val queuedIds = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }.toSet()
        val queuedRecordings = (0 until player.mediaItemCount).map { FlowTrack.of(player.getMediaItemAt(it)).recordingKey }.toSet()
        val recent = recentArtists(seedIndex)
        generation = scope.launch {
            try {
                // Rede e varredura da biblioteca local fora da thread principal.
                val result = withContext(worker) { provider.candidates(seed, cfg) }
                val picks = withContext(worker) {
                    val ctx = FlowContext(
                        seed = seed,
                        queuedIds = queuedIds,
                        queuedRecordings = queuedRecordings,
                        recentArtists = recent,
                        favorites = favorites(),
                        profile = profile(),
                        now = now(),
                    )
                    engine(cfg.weights).rank(result.candidates, ctx, want, random())
                }
                // A fila pode ter mudado enquanto gerávamos: só aplica se a semente continua lá.
                val stillThere = (0 until player.mediaItemCount).any { keyAt(it) == seedKey }
                if (!stillThere || !_state.value.enabled || player.repeatMode != Player.REPEAT_MODE_OFF) return@launch
                if (picks.isEmpty()) {
                    exhaustedSeed = seedKey
                    _state.value = _state.value.copy(exhausted = true, failedSources = result.failedSources)
                    return@launch
                }
                val items = picks.map { FlowQueueTag.tagged(it.track.toMediaItem(), auto = true) }
                val up = upcoming()
                val at = player.mediaItemCount
                player.addMediaItems(at, items)
                if (player.shuffleModeEnabled) shuffleOrder(QueueOrder.afterInsertion(up, at, items.size, next = false))
                _state.value = _state.value.copy(failedSources = result.failedSources)
            } catch (c: CancellationException) {
                throw c
            } catch (_: Exception) {
                exhaustedSeed = seedKey
                _state.value = _state.value.copy(exhausted = true)
            } finally {
                if (inFlight == seedKey) inFlight = null
                if (generationSeed == seedKey) _state.value = _state.value.copy(generating = false)
                refreshCounts()
            }
        }
    }

    /** Artistas das últimas músicas antes da semente, do mais recente ao mais antigo. */
    private fun recentArtists(seedIndex: Int): List<String> {
        val tl = player.currentTimeline
        val out = ArrayList<String>()
        var i = seedIndex
        while (out.size < 6) {
            i = tl.getPreviousWindowIndex(i, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
            if (i == C.INDEX_UNSET) break
            out += FlowTrack.of(player.getMediaItemAt(i)).artistKey
        }
        return out
    }

    // ── Eventos do player: aprendizado e gatilhos ──

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        val key = currentKey()
        if (mediaItem != null && key != lastKey) record(FlowEvent.Started(FlowTrack.of(mediaItem)))
        if (mediaItem != null && key == lastKey && reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) record(FlowEvent.Repeated(FlowTrack.of(mediaItem)))
        lastKey = key
        // Fila nova traz chaves novas: a marca de "sem candidatos" é por ocorrência e não precisa zerar.
        afterQueueChange()
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
        val old = oldPosition.mediaItem ?: return
        if (oldPosition.mediaItemIndex == newPosition.mediaItemIndex && reason != Player.DISCONTINUITY_REASON_AUTO_TRANSITION) return
        val track = FlowTrack.of(old)
        when (reason) {
            Player.DISCONTINUITY_REASON_AUTO_TRANSITION -> record(FlowEvent.Completed(track, oldPosition.positionMs))
            Player.DISCONTINUITY_REASON_SEEK -> {
                // Pulou para frente = pulou a música. Voltar não é rejeição.
                val forward = isForward(oldPosition.mediaItemIndex, newPosition.mediaItemIndex)
                if (forward) record(FlowEvent.Skipped(track, oldPosition.positionMs))
            }
            else -> Unit // REMOVE, SKIP (pular silêncio), INTERNAL: não dizem nada sobre gosto.
        }
    }

    private fun isForward(from: Int, to: Int): Boolean {
        val tl = player.currentTimeline
        if (tl.isEmpty || from == to) return false
        var i = from
        repeat(player.mediaItemCount) {
            i = tl.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
            if (i == C.INDEX_UNSET) return false
            if (i == to) return true
        }
        return false
    }

    override fun onTimelineChanged(timeline: Timeline, reason: Int) {
        if (!timeline.isEmpty) afterQueueChange() else refreshCounts()
    }

    override fun onRepeatModeChanged(repeatMode: Int) {
        if (repeatMode == Player.REPEAT_MODE_OFF) afterQueueChange() else refreshCounts()
    }

    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = refreshCounts()
}

/** Ponto de acesso da interface ao coordenador que vive no serviço de reprodução. */
object OndaFlow {
    private val idle = MutableStateFlow(FlowState())
    @Volatile internal var coordinator: FlowQueueCoordinator? = null

    val state: StateFlow<FlowState> get() = coordinator?.state ?: idle

    fun setEnabled(enabled: Boolean) {
        FlowStore.setEnabled(enabled)
        coordinator?.setEnabled(enabled)
    }
    fun refreshSuggestions() = coordinator?.refreshSuggestions() ?: Unit
    fun removeSuggestion(key: String) = coordinator?.removeAuto(key) ?: Unit
    fun keepSuggestion(key: String) = coordinator?.promote(key) ?: Unit

    /** O usuário favoritou/desfavoritou: sinal para o perfil local. */
    fun onFavoriteToggled(track: FlowTrack, favorite: Boolean) {
        FlowStore.record(if (favorite) FlowEvent.Favorited(track) else FlowEvent.Unfavorited(track))
        // Com conta conectada, favoritar uma música online também a curte no YouTube Music.
        track.videoId?.let { com.interbus.ondaplayer.online.AccountLibrary.syncLike(it, favorite) }
    }
}
