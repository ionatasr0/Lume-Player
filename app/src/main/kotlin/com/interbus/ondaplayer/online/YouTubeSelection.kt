package com.interbus.ondaplayer.online

import java.net.URI

internal data class YouTubeSelection private constructor(val videoId: String?, val playlistId: String?) {
    val embedUrl: String
        get() {
            val path = videoId?.let { "/embed/$it" } ?: "/embed"
            val playlist = playlistId?.let { "&listType=playlist&list=$it" }.orEmpty()
            return "$BASE$path?playsinline=1$playlist"
        }

    val watchUrl: String
        get() = videoId?.let { "$BASE/watch?v=$it" + playlistId?.let { list -> "&list=$list" }.orEmpty() }
            ?: "$BASE/playlist?list=$playlistId"

    companion object {
        private const val BASE = "https://www.youtube.com"
        private val videoPattern = Regex("[A-Za-z0-9_-]{11}")
        private val playlistPattern = Regex("[A-Za-z0-9_-]{10,128}")
        private val urls = Regex("""https?://[^\s<>"]+""", RegexOption.IGNORE_CASE)
        private val youtubeHosts = setOf("youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com")
        private val videoPaths = setOf("embed", "shorts", "live")

        fun parse(input: String): YouTubeSelection? {
            val value = input.trim()
            if (videoPattern.matches(value)) return YouTubeSelection(value, null)
            return urls.findAll(value).firstNotNullOfOrNull { parseUrl(it.value.trimEnd('.', ',', ')', ']', '}')) }
        }

        private fun parseUrl(value: String): YouTubeSelection? {
            val url = runCatching { URI(value) }.getOrNull() ?: return null
            if (url.rawUserInfo != null || url.port != -1) return null
            val host = url.host?.lowercase() ?: return null
            if (host != "youtu.be" && host !in youtubeHosts) return null
            val path = url.path.orEmpty().trim('/').split('/')
            val query = url.rawQuery.orEmpty().split('&')
            fun queryParam(name: String) = query.firstOrNull { it.startsWith("$name=") }?.substringAfter('=')
            val video = when {
                host == "youtu.be" && path.size == 1 -> path.single()
                host == "youtu.be" -> return null
                path == listOf("watch") -> queryParam("v")
                path.size == 2 && path.first() in videoPaths -> path.last()
                path == listOf("playlist") || path == listOf("embed") -> null
                else -> return null
            }?.takeIf(videoPattern::matches)
            val playlist = queryParam("list")?.takeIf(playlistPattern::matches)
            if (video == null && playlist == null) return null
            return YouTubeSelection(video, playlist)
        }
    }
}
