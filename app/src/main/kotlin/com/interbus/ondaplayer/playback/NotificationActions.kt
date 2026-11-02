package com.interbus.ondaplayer.playback

import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaConstants
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.interbus.ondaplayer.data.UserStore

@OptIn(UnstableApi::class)
internal object NotificationActions {
    const val ACTION_FAVORITE="onda.FAVORITE"
    const val ACTION_SHUFFLE="onda.SHUFFLE"
    val favoriteCommand=SessionCommand(ACTION_FAVORITE,Bundle.EMPTY)
    val shuffleCommand=SessionCommand(ACTION_SHUFFLE,Bundle.EMPTY)
    fun extras()=Bundle().apply {
        putBoolean(MediaConstants.EXTRAS_KEY_SLOT_RESERVATION_SEEK_TO_PREV,true)
        putBoolean(MediaConstants.EXTRAS_KEY_SLOT_RESERVATION_SEEK_TO_NEXT,true)
    }
    fun buttons(liked:Boolean,shuffle:Boolean,hasSong:Boolean=true):List<CommandButton> = listOf(
        CommandButton.Builder(if(shuffle)CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF)
            .setDisplayName(if(shuffle)"Aleatório ligado" else "Aleatório")
            .setSessionCommand(shuffleCommand).setEnabled(hasSong)
            .setSlots(CommandButton.SLOT_BACK_SECONDARY,CommandButton.SLOT_OVERFLOW).build(),
        CommandButton.Builder(if(liked)CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED)
            .setDisplayName(if(liked)"Remover das favoritas" else "Favoritar")
            .setSessionCommand(favoriteCommand).setEnabled(hasSong)
            .setSlots(CommandButton.SLOT_FORWARD_SECONDARY,CommandButton.SLOT_OVERFLOW).build(),
    )
    /** Shared by notification/controllers; no alternate favorite store or queue rebuild. */
    fun execute(player:Player,action:String):Int=when(action) {
        ACTION_FAVORITE -> {
            val id=player.currentMediaItem?.mediaId?.toLongOrNull()
            if(id==null)SessionResult.RESULT_ERROR_INVALID_STATE else {UserStore.toggleFavorite(id);SessionResult.RESULT_SUCCESS}
        }
        ACTION_SHUFFLE -> {player.shuffleModeEnabled=!player.shuffleModeEnabled;SessionResult.RESULT_SUCCESS}
        else -> SessionResult.RESULT_ERROR_NOT_SUPPORTED
    }
}
