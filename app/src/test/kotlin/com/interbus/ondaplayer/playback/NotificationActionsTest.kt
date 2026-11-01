package com.interbus.ondaplayer.playback
import androidx.media3.session.CommandButton
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class NotificationActionsTest {
    @Test fun bothSessionActionsHaveLegacyNotificationFallbacksInAllStates() {
        for(liked in listOf(false,true)) for(shuffle in listOf(false,true)) {
            val buttons=NotificationActions.buttons(liked,shuffle)
            assertEquals(2,buttons.size)
            assertTrue(buttons.all { it.slots.contains(CommandButton.SLOT_OVERFLOW) })
            assertEquals(NotificationActions.shuffleCommand,buttons[0].sessionCommand)
            assertEquals(NotificationActions.favoriteCommand,buttons[1].sessionCommand)
            assertEquals(if(liked) "Remover das favoritas" else "Favoritar",buttons[1].displayName.toString())
            assertEquals(if(shuffle) "Aleatório ligado" else "Aleatório",buttons[0].displayName.toString())
        }
    }
}
