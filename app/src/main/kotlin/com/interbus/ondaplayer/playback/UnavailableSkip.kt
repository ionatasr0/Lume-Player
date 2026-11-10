package com.interbus.ondaplayer.playback

import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import com.interbus.ondaplayer.online.OnlineAvailability
import com.interbus.ondaplayer.online.OnlineIds

/**
 * Faixas online indisponíveis não podem travar a reprodução. Sem isto, o ExoPlayer fica parado no
 * fim da música anterior tentando preparar a próxima, até estourar o tempo (erro 1003).
 * As regras são puras sobre a timeline, para serem testadas sem rede.
 */
internal object UnavailableSkip {
    /** Antecedência, no fim da faixa, para pular uma próxima que já se sabe indisponível. */
    const val NEAR_END_MS = 500L

    fun isUnavailable(player: Player, index: Int): Boolean =
        index in 0 until player.mediaItemCount &&
            OnlineAvailability.isUnavailable(OnlineIds.videoId(player.getMediaItemAt(index).mediaId))

    /**
     * O primeiro índice tocável depois de [from], na ordem real (aleatório incluído), pulando os
     * indisponíveis. Repetir-música conta como desligado: pular é sair dela. Nulo se não houver.
     */
    fun nextPlayable(player: Player, from: Int): Int? {
        val timeline: Timeline = player.currentTimeline
        if (timeline.isEmpty) return null
        val mode = if (player.repeatMode == Player.REPEAT_MODE_ONE) Player.REPEAT_MODE_OFF else player.repeatMode
        var i = from
        repeat(player.mediaItemCount) {
            i = timeline.getNextWindowIndex(i, mode, player.shuffleModeEnabled)
            if (i == C.INDEX_UNSET || i == from) return null
            if (!isUnavailable(player, i)) return i
        }
        return null
    }

    /**
     * Onde ir agora, se algo indisponível está no caminho:
     * - a faixa atual é indisponível → a próxima tocável;
     * - a próxima é indisponível e a atual está no fim (ou o player travou nela) → a seguinte tocável.
     * Nulo quando não há nada a fazer.
     */
    fun target(player: Player, stuck: Boolean = false): Int? {
        if (player.mediaItemCount == 0) return null
        val current = player.currentMediaItemIndex
        if (isUnavailable(player, current)) return nextPlayable(player, current)
        val next = player.nextMediaItemIndex.takeIf { it != C.INDEX_UNSET } ?: return null
        if (!isUnavailable(player, next)) return null
        val duration = player.duration
        val nearEnd = duration != C.TIME_UNSET && duration > 0 && duration - player.currentPosition <= NEAR_END_MS
        if (!stuck && !nearEnd) return null
        return nextPlayable(player, next)
    }

    /** O ExoPlayer reporta o travamento como StuckPlayerException (erro 1003). */
    fun isStuck(error: Throwable?): Boolean =
        generateSequence(error) { it.cause }.take(12).any { it.javaClass.simpleName == "StuckPlayerException" }
}
