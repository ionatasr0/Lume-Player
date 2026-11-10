package com.interbus.ondaplayer.online

import java.util.concurrent.ConcurrentHashMap

/**
 * Faixas online que o catálogo recusou de forma definitiva nesta sessão (indisponível, restrita
 * por idade, sem formato tocável), já depois de tentar a contraparte em áudio.
 * Erros de rede e limite de requisições não entram aqui: esses se resolvem tentando de novo.
 * O veredito expira para não marcar para sempre algo que pode voltar a funcionar.
 */
object OnlineAvailability {
    /** Categorias de [OnlineStreamException] que não mudam tentando de novo agora. */
    val TERMINAL = setOf(
        "UNAVAILABLE", "AGE_RESTRICTED", "NO_PLAYABLE_STREAM", "NO_MUSIC_VIDEO",
        "EXPLICIT_UNSUPPORTED", "UNSUPPORTED_TRANSPORT", "AUTHORIZATION_REQUIRED",
    )
    private const val TTL_MS = 30 * 60 * 1000L
    private val verdicts = ConcurrentHashMap<String, Pair<String, Long>>()

    fun markUnavailable(videoId: String, category: String, now: Long = System.currentTimeMillis()) {
        if (category in TERMINAL) verdicts[videoId] = category to now + TTL_MS
    }

    fun isUnavailable(videoId: String?, now: Long = System.currentTimeMillis()): Boolean {
        val id = videoId ?: return false
        val v = verdicts[id] ?: return false
        if (v.second <= now) { verdicts.remove(id, v); return false }
        return true
    }

    fun categoryOf(videoId: String): String? = verdicts[videoId]?.first

    fun clear(videoId: String) { verdicts.remove(videoId) }

    /** Só para testes. */
    internal fun reset() = verdicts.clear()
}
