package com.interbus.ondaplayer

import java.io.File
import java.io.IOException

/** Pure rules for the narrow, read-only file provider. Migrado de Java (Objetivo 2). */
object ShareImagePolicy {
    const val SIZE = 1080
    const val MAX_BYTES = 3 * 1024 * 1024
    const val MAX_BASE64 = 4 * 1024 * 1024
    /** 0.14.2.4: cartão story em JPEG (1080×1920) além dos PNG do Onda Share. */
    const val STORY_WIDTH = 1080
    const val STORY_HEIGHT = 1920
    private val NAME = Regex("[a-f0-9-]{36}\\.(png|jpg)")

    @JvmStatic fun validName(name: String?): Boolean = name != null && NAME.matches(name)
    @JvmStatic fun mime(name: String?): String = if (name != null && name.endsWith(".jpg")) "image/jpeg" else "image/png"

    @JvmStatic @Throws(IOException::class)
    fun resolve(root: File, name: String?): File {
        if (!validName(name)) throw IOException("Invalid share name")
        val file = File(root, name!!).canonicalFile
        if (root.canonicalFile != file.parentFile) throw IOException("Outside share directory")
        return file
    }
}
