package com.interbus.ondaplayer.online

import java.util.concurrent.ConcurrentHashMap

/** Consulta (e lembra) a contraparte "música ⇄ vídeo" de uma gravação no catálogo. */
internal object OnlineCounterpart {
    private val related by lazy { RelatedSongs() }
    private val known = ConcurrentHashMap<String, String>()
    private val missing = ConcurrentHashMap.newKeySet<String>()

    suspend fun lookup(videoId: String): String? {
        known[videoId]?.let { return it }
        if (videoId in missing) return null
        val found = related.counterpartOf(videoId)
        if (found != null) known[videoId] = found else missing += videoId
        return found
    }
}
