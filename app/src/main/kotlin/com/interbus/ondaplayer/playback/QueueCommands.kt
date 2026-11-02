package com.interbus.ondaplayer.playback

import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult

@OptIn(UnstableApi::class)
internal object QueueCommands {
    const val ACTION="onda.QUEUE_MOVE"
    val move=SessionCommand(ACTION,Bundle.EMPTY)
    fun args(from:Int,to:Int,keys:List<String>)=Bundle().apply{putInt("from",from);putInt("to",to);putString("revision",QueueOrder.signature(keys))}
    fun execute(player:ExoPlayer,args:Bundle):Int {
        val indices=QueueOrder.upcoming(player)
        val keys=indices.map{QueueIdentity.key(player.getMediaItemAt(it)) ?: return SessionResult.RESULT_ERROR_INVALID_STATE}
        val from=args.getInt("from",-1);val to=args.getInt("to",-1)
        val next=QueueOrder.moved(indices,keys,args.getString("revision").orEmpty(),from,to) ?: return SessionResult.RESULT_ERROR_INVALID_STATE
        if(player.shuffleModeEnabled)QueueShuffle.apply(player,next)
        else player.moveMediaItem(indices[from],indices[to])
        return SessionResult.RESULT_SUCCESS
    }
}
