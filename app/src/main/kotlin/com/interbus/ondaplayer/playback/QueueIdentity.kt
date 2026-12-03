package com.interbus.ondaplayer.playback

import android.os.Bundle
import androidx.media3.common.MediaItem
import java.util.UUID

/** Identity belongs to an occurrence, so repeated songs never share a Compose key. */
internal object QueueIdentity {
    const val EXTRA = "onda.queueOccurrence"
    fun key(item: MediaItem): String? = item.mediaMetadata.extras?.getString(EXTRA)?.takeIf { it.isNotBlank() }
    fun withKey(item: MediaItem, key: String = UUID.randomUUID().toString()): MediaItem = item.buildUpon()
        .setMediaMetadata(item.mediaMetadata.buildUpon().setExtras(Bundle(item.mediaMetadata.extras ?: Bundle()).apply { putString(EXTRA, key) }).build()).build()
    fun unique(items: List<MediaItem>, occupied: Set<String> = emptySet()): List<MediaItem> {
        val used = occupied.toMutableSet()
        return items.map { item ->
            val existing = key(item)
            if (existing != null && used.add(existing)) item else withKey(item).also { used.add(key(it)!!) }
        }
    }
}
