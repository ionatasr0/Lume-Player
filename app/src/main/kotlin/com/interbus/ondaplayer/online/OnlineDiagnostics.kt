package com.interbus.ondaplayer.online

import java.util.logging.Logger

/** Only fixed fields and validated IDs. Never pass exceptions, headers or URLs here. */
internal object OnlineDiagnostics {
    private val logger = Logger.getLogger("OndaOnline")
    fun record(
        videoId: String, client: String = "unknown", mime: String = "unknown",
        category: String, http: Int? = null, attempt: Int = 0, elapsedMs: Long = 0,
    ) {
        fun safe(value: String) = value.take(80).replace(Regex("[^A-Za-z0-9_./-]"), "_")
        logger.info("track=${safe(videoId)} client=${safe(client)} transport=direct mime=${safe(mime)} " +
            "http=${http ?: 0} category=${safe(category)} attempt=$attempt elapsedMs=$elapsedMs")
    }
}
