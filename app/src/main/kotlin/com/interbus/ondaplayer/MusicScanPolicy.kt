package com.interbus.ondaplayer

import java.text.Normalizer
import java.util.Locale

/** Existing discovery boundaries, shared with Java callers through the unchanged static API. */
internal object MusicScanPolicy {
    private fun normal(path: String) = Normalizer.normalize(path, Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").lowercase(Locale.ROOT)
    private fun permitted(normal: String): Boolean {
        for (part in normal.split('/')) {
            if (part.startsWith(".") || Regex("whatsapp(?:[ -].*)?|telegram(?:[ -].*)?|voice[ _-]?(?:notes|messages)?|recordings?|recorder|gravacoes|gravador|temp|tmp|cache").matches(part)) return false
        }
        return !Regex(".*(?:\\.(?:tmp|part|temp|download|crdownload)$|/(?:ptt[-_]|aud[-_]\\d{8}[-_].*wa|(?:voice|recording|gravacao)[-_ ]\\d).*)").matches(normal)
    }
    @JvmStatic fun allowedPath(relative: String?): Boolean {
        if (relative == null) return false
        val path = relative.replace('\\', '/')
        if (!path.regionMatches(0, "Music/", 0, 6, true) && !path.regionMatches(0, "Download/", 0, 9, true)) return false
        return permitted(normal(path))
    }
    @JvmStatic fun devicePath(relative: String?): Boolean {
        if (relative.isNullOrEmpty()) return false
        val path = relative.replace('\\', '/')
        if (path.startsWith('/')) return false
        val normalized = normal(path)
        val first = if (normalized.contains('/')) normalized.substringBefore('/') else ""
        if (Regex("android|ringtones|notifications|alarms|recordings|call ?recordings?|dcim|pictures|movies").matches(first)) return false
        return permitted(normalized)
    }
    @JvmStatic fun allowed(relative: String?, wholeDevice: Boolean): Boolean = if (wholeDevice) devicePath(relative) else allowedPath(relative)
    @JvmStatic fun documentPath(id: String?): String? {
        if (id == null) return null
        val colon = id.indexOf(':')
        if (colon < 1 || !Regex("[A-Za-z0-9_-]+").matches(id.substring(0, colon))) return null
        val relative = id.substring(colon + 1)
        if (relative.startsWith('/') || relative.contains('\\')) return null
        val root = relative.equals("Music", true) || relative.equals("Download", true)
        return relative.takeIf { allowedPath(if (root) "$relative/" else relative) }
    }
    @JvmStatic fun withinTree(treeId: String?, documentId: String?): Boolean = documentPath(treeId) != null && documentPath(documentId) != null && (documentId == treeId || documentId!!.startsWith("$treeId/"))
    @JvmStatic fun relativePath(absolute: String?, roots: Iterable<String>): String? = relativePath(absolute, roots, false)
    @JvmStatic fun relativePath(absolute: String?, roots: Iterable<String>, wholeDevice: Boolean): String? {
        if (absolute == null) return null
        for (root in roots) {
            val prefix = if (root.endsWith('/')) root else "$root/"
            if (absolute.startsWith(prefix)) {
                val relative = absolute.substring(prefix.length)
                if (allowed(relative, wholeDevice)) return relative
            }
        }
        return null
    }
    @JvmStatic fun audio(name: String?, mime: String?, flacOnly: Boolean): Boolean {
        val n = name.orEmpty().lowercase(Locale.ROOT)
        val m = mime.orEmpty().lowercase(Locale.ROOT)
        if (n.endsWith(".flac") || m == "audio/flac" || m == "audio/x-flac") return true
        if (flacOnly) return false
        return Regex(".*\\.(?:mp3|m4a|aac|wav|ogg|oga|opus|aif|aiff)$").matches(n) || m.startsWith("audio/")
    }
}
