package com.interbus.ondaplayer.playback

import android.os.Bundle
import androidx.media3.common.MediaItem
import java.util.UUID

/** Media ID identifies a song; this UUID identifies one occurrence of it in the queue. */
internal object QueueIdentity {
    const val EXTRA="onda.queue.occurrence"
    fun key(item:MediaItem):String?=item.mediaMetadata.extras?.getString(EXTRA)?.takeIf{it.isNotBlank()}
    fun withKey(item:MediaItem,key:String):MediaItem=item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon()
        .setExtras(Bundle(item.mediaMetadata.extras ?: Bundle.EMPTY).apply{putString(EXTRA,key)}).build()).build()
    fun ensure(items:List<MediaItem>,reserved:Set<String> = emptySet()):List<MediaItem> {
        val seen=HashSet<String>(reserved)
        return items.map { item ->
            val key=key(item)
            if(key!=null && seen.add(key)) item else withKey(item,UUID.randomUUID().toString().also{seen.add(it)})
        }
    }
}
