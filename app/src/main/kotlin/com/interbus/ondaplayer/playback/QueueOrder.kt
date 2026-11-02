package com.interbus.ondaplayer.playback

import androidx.media3.common.C
import androidx.media3.common.Player
import java.security.MessageDigest

internal object QueueOrder {
    fun signature(keys:List<String>):String {
        val digest=MessageDigest.getInstance("SHA-256")
        keys.forEach{digest.update(it.toByteArray(Charsets.UTF_8));digest.update(0)}
        return digest.digest().joinToString(""){"%02x".format(it)}
    }
    fun moved(indices:List<Int>,keys:List<String>,expected:String,from:Int,to:Int):List<Int>? {
        if(indices.size!=keys.size || keys.toSet().size!=keys.size || expected!=signature(keys) || from !in indices.indices || to !in indices.indices || from==to)return null
        return indices.toMutableList().apply{add(to,removeAt(from))}
    }
    fun upcoming(player:Player):List<Int> {
        val timeline=player.currentTimeline
        if(timeline.isEmpty)return emptyList()
        val result=ArrayList<Int>();var index=player.currentMediaItemIndex
        while(result.size<player.mediaItemCount){index=timeline.getNextWindowIndex(index,Player.REPEAT_MODE_OFF,player.shuffleModeEnabled);if(index==C.INDEX_UNSET)break;result+=index}
        return result
    }
}
