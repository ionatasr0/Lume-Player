package com.interbus.ondaplayer

import java.util.Locale

/** Decisions independent of Android so incremental and overlap rules can be tested. Migrado de Java (Objetivo 2). */
internal object LibraryScanPolicy {
    const val RESUME_INTERVAL = 5 * 60 * 1000L
    private val AUDIO_NAME = Regex(".*\\.(flac|mp3|wav|aac|m4a|ogg|oga|opus)$")
    private val PARTIAL = Regex(".*\\.(tmp|part|partial|download)$")
    private val NOISE = Regex("(whatsapp|telegram|voice|voice notes|recordings|recording|gravacoes|gravações|cache|temp|tmp)")

    @JvmStatic fun identity(authority: String?, documentId: String?): String {
        if (authority == null || authority.isEmpty() || documentId == null || documentId.isEmpty()) throw IllegalArgumentException()
        return authority.length.toString() + ":" + authority + documentId
    }

    // Unknown dates are not evidence that a provider's document stayed unchanged.
    @JvmStatic fun unchanged(size: Long, modified: Long, oldSize: Long, oldModified: Long, version: Int): Boolean =
        version == 1 && size > 0 && modified > 0 && size == oldSize && modified == oldModified

    @JvmStatic fun due(automatic: Boolean, now: Long, lastAttempt: Long, launch: Boolean): Boolean =
        automatic && (launch || lastAttempt == 0L || now - lastAttempt >= RESUME_INTERVAL || now < lastAttempt)

    @JvmStatic fun audio(name: String?, mime: String?): Boolean {
        val n = (name ?: "").lowercase(Locale.ROOT)
        val m = (mime ?: "").lowercase(Locale.ROOT)
        return AUDIO_NAME.matches(n) || m.startsWith("audio/")
    }

    @JvmStatic fun unwanted(name: String?): Boolean {
        val n = (name ?: "").lowercase(Locale.ROOT)
        return n.startsWith(".") || PARTIAL.matches(n) || NOISE.matches(n)
    }

    @JvmStatic fun missingAllowed(completed: Boolean, cancelled: Boolean, errors: Int): Boolean = completed && !cancelled && errors == 0
}
