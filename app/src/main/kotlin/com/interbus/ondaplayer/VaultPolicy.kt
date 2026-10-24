package com.interbus.ondaplayer

import java.util.Locale

/** Pure rules for Onda Vault, kept free of Android types so they can be tested on the JVM. Migrado de Java (Objetivo 2). */
internal object VaultPolicy {
    /** Free space kept untouched after a copy, so the Vault never fills the device. */
    const val RESERVE_BYTES = 200L * 1024 * 1024
    const val MAX_FILE_BYTES = 4L * 1024 * 1024 * 1024
    private val HASH = Regex("[0-9a-f]{64}")
    private val BLOB = Regex("[0-9a-f]{64}\\.audio")

    /** Blob names are the SHA-256 of the exact bytes, so identical files are stored once. */
    @JvmStatic fun blobName(sha256: String?): String {
        if (sha256 == null || !HASH.matches(sha256)) throw IllegalArgumentException("hash")
        return "$sha256.audio"
    }

    @JvmStatic fun validBlobName(name: String?): Boolean = name != null && BLOB.matches(name)

    @JvmStatic fun hex(digest: ByteArray): String {
        val out = StringBuilder(digest.size * 2)
        for (b in digest) out.append(String.format(Locale.ROOT, "%02x", b.toInt() and 0xff))
        return out.toString()
    }

    /** Unknown source size (-1) is accepted; the copy itself checks space again while writing. */
    @JvmStatic fun hasRoom(usableBytes: Long, sourceBytes: Long): Boolean {
        if (sourceBytes > MAX_FILE_BYTES) return false
        val needed = Math.max(0L, sourceBytes) + RESERVE_BYTES
        return usableBytes >= needed
    }

    /** A copy is valid only if every byte arrived: same length as the source when the source reports one. */
    @JvmStatic fun completeCopy(expectedBytes: Long, writtenBytes: Long): Boolean =
        writtenBytes > 0 && (expectedBytes <= 0 || expectedBytes == writtenBytes)

    /** A blob is deleted only when no library entry points to it anymore. */
    @JvmStatic fun deleteBlob(remainingReferences: Int): Boolean = remainingReferences <= 0
}
