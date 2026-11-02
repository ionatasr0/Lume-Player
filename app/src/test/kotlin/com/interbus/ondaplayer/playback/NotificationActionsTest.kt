package com.interbus.ondaplayer.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import android.os.Looper
import androidx.media3.common.*
import androidx.media3.session.*
import androidx.core.app.NotificationCompat
import androidx.core.graphics.drawable.IconCompat
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.interbus.ondaplayer.data.UserStore
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28,33])
class NotificationActionsTest {
    private val context get()=RuntimeEnvironment.getApplication()
    private class SilentPlayer:SimpleBasePlayer(Looper.getMainLooper()) {
        val items=QueueIdentity.ensure(List(3){MediaItem.Builder().setMediaId("42").setMediaMetadata(MediaMetadata.Builder().setTitle("Faixa").build()).build()})
        var model=State.Builder().setAvailableCommands(Player.Commands.Builder().addAllCommands().build())
            .setPlaylist(items.mapIndexed{i,item->MediaItemData.Builder("uid-$i").setMediaItem(item).setDurationUs(10_000_000).setIsSeekable(true).build()})
            .setCurrentMediaItemIndex(1).setContentPositionMs(1350).setPlaybackState(Player.STATE_READY).build()
        override fun getState()=model
        override fun handleRelease():com.google.common.util.concurrent.ListenableFuture<*> = Futures.immediateVoidFuture()
        override fun handleSetShuffleModeEnabled(shuffleModeEnabled:Boolean):com.google.common.util.concurrent.ListenableFuture<*> {
            model=model.buildUpon().setShuffleModeEnabled(shuffleModeEnabled).build();return Futures.immediateVoidFuture()
        }
    }
    @Before fun setup() {
        context.getSharedPreferences("onda_user",0).edit().clear().commit()
        UserStore::class.java.getDeclaredField("ready").apply{isAccessible=true}.setBoolean(UserStore,false)
        UserStore.init(context)
    }
    @Test fun commandTogglesPreserveQueuePositionAndFavoriteUsesExistingPersistentStore() {
        val player=SilentPlayer()
        try {
            val keys=player.items.map{QueueIdentity.key(it)}
            repeat(2) {
                assertEquals(SessionResult.RESULT_SUCCESS,NotificationActions.execute(player,NotificationActions.ACTION_SHUFFLE))
                assertEquals(it==0,player.shuffleModeEnabled)
                assertEquals(keys,(0 until player.mediaItemCount).map{QueueIdentity.key(player.getMediaItemAt(it))})
                assertEquals(1,player.currentMediaItemIndex);assertEquals(1350L,player.currentPosition)
            }
            NotificationActions.execute(player,NotificationActions.ACTION_FAVORITE)
            assertTrue(42L in UserStore.data.value.favorites)
            assertEquals(CommandButton.ICON_HEART_FILLED,NotificationActions.buttons(true,false)[1].icon)
            UserStore::class.java.getDeclaredField("ready").apply{isAccessible=true}.setBoolean(UserStore,false);UserStore.init(context)
            assertTrue(42L in UserStore.data.value.favorites)
            NotificationActions.execute(player,NotificationActions.ACTION_FAVORITE);assertFalse(42L in UserStore.data.value.favorites)
        } finally {player.release()}
    }
    @Test fun slotFallbacksAndReservedTransportPositionsAreExposed() {
        val buttons=NotificationActions.buttons(false,false)
        assertEquals(listOf("onda.SHUFFLE","onda.FAVORITE"),buttons.map{it.sessionCommand!!.customAction})
        assertTrue(buttons.all{it.slots.contains(CommandButton.SLOT_OVERFLOW)})
        assertTrue(NotificationActions.extras().getBoolean(MediaConstants.EXTRAS_KEY_SLOT_RESERVATION_SEEK_TO_PREV))
        assertTrue(NotificationActions.extras().getBoolean(MediaConstants.EXTRAS_KEY_SLOT_RESERVATION_SEEK_TO_NEXT))
        assertTrue(NotificationActions.buttons(false,false,false).all{!it.isEnabled})
    }
    @Test fun actualNotificationProviderIncludesBothCommandsAndTransportControls() {
        val player=SilentPlayer();val buttons=NotificationActions.buttons(false,false)
        val session=MediaSession.Builder(context,player).setSessionExtras(NotificationActions.extras()).setCustomLayout(buttons).setMediaButtonPreferences(buttons).build()
        try {
            fun pending(action:String)=PendingIntent.getBroadcast(context,action.hashCode(),Intent(action).setPackage(context.packageName),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            fun action(title:CharSequence,tag:String)=NotificationCompat.Action.Builder(android.R.drawable.btn_star,title,pending(tag)).build()
            val factory=object:MediaNotification.ActionFactory {
                override fun createMediaAction(mediaSession:MediaSession,icon:IconCompat,title:CharSequence,command:Int)=action(title,"media-$command")
                override fun createCustomAction(mediaSession:MediaSession,icon:IconCompat,title:CharSequence,customAction:String,extras:Bundle)=action(title,customAction)
                override fun createCustomActionFromCustomCommandButton(mediaSession:MediaSession,button:CommandButton)=action(button.displayName,button.sessionCommand!!.customAction)
                override fun createMediaActionPendingIntent(mediaSession:MediaSession,command:Int)=pending("media-$command")
            }
            val result=DefaultMediaNotificationProvider(context).createNotification(session,ImmutableList.copyOf(buttons),factory,{})
            val titles=result.notification.actions.map{it.title.toString()}
            assertTrue(titles.toString(),"Aleatório" in titles);assertTrue(titles.toString(),"Favoritar" in titles)
            assertTrue("Controles de transporte devem permanecer",titles.size>=5)
        } finally {session.release();player.release()}
    }
}
