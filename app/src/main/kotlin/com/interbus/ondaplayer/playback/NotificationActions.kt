package com.interbus.ondaplayer.playback
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.SessionCommand

@OptIn(UnstableApi::class)
internal object NotificationActions {
    const val ACTION_FAVORITE = "onda.FAVORITE"
    const val ACTION_SHUFFLE = "onda.SHUFFLE"
    val favoriteCommand = SessionCommand(ACTION_FAVORITE, Bundle.EMPTY)
    val shuffleCommand = SessionCommand(ACTION_SHUFFLE, Bundle.EMPTY)
    fun buttons(liked: Boolean, shuffle: Boolean): List<CommandButton> {
        return listOf(
            CommandButton.Builder(if (shuffle) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF)
                .setDisplayName(if (shuffle) "Aleatório ligado" else "Aleatório")
                .setSessionCommand(shuffleCommand)
                .setSlots(CommandButton.SLOT_BACK_SECONDARY, CommandButton.SLOT_OVERFLOW)
                .build(),
            CommandButton.Builder(if (liked) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED)
                .setDisplayName(if (liked) "Remover das favoritas" else "Favoritar")
                .setSessionCommand(favoriteCommand)
                .setSlots(CommandButton.SLOT_FORWARD_SECONDARY, CommandButton.SLOT_OVERFLOW)
                .build(),
        )
    }
}
