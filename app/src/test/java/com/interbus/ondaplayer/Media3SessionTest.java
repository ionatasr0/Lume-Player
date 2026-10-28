package com.interbus.ondaplayer;

import static org.junit.Assert.*;
import android.content.*;
import androidx.media3.common.*;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.test.utils.FakePlayer;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={26,28,35})
@LooperMode(LooperMode.Mode.PAUSED)
public class Media3SessionTest {
  @Test public void sessionControlsEnterTheSameTransportAndCannotReplaceTheLibrary(){
    FakePlayer player=new FakePlayer();List<String> calls=new ArrayList<>();
    SessionTransport transport=new SessionTransport(player,new SessionTransport.Commands(){
      public void play(){calls.add("play");}public void pause(){calls.add("pause");}public void stop(){calls.add("stop");}
      public void next(){calls.add("next");}public void previous(){calls.add("previous");}public void seek(long at){calls.add("seek:"+at);}
      public void select(int index,long at){calls.add("select:"+index+":"+at);}public void repeat(int mode){calls.add("repeat:"+mode);}
      public void shuffle(boolean on){calls.add("shuffle:"+on);}public void prepare(){calls.add("prepare");}
    });
    transport.play();transport.pause();transport.seekToNext();transport.seekToPrevious();transport.seekTo(1234);transport.seekTo(2,4567);transport.setRepeatMode(Player.REPEAT_MODE_ALL);transport.setShuffleModeEnabled(true);
    assertEquals(Arrays.asList("play","pause","next","previous","seek:1234","select:2:4567","repeat:2","shuffle:true"),calls);
    assertFalse(transport.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS));assertFalse(transport.isCommandAvailable(Player.COMMAND_SET_MEDIA_ITEM));player.release();
  }
  @Test public void exportedSessionRejectsUntrustedJsonIntents(){
    Context c=RuntimeEnvironment.getApplication();Intent trusted=PlaybackIntents.command(c,"play");
    assertTrue(PlaybackIntents.trusted(c,trusted));assertFalse(PlaybackIntents.trusted(c,new Intent(c,PlaybackService.class).setAction("play").putExtra("payload","{}")));
    assertFalse(PlaybackIntents.trusted(c,null));
  }
  @Test public void productionAudioAttributesAndOffloadPreserveEffectPath(){
    OndaAudioController controller=new OndaAudioController(RuntimeEnvironment.getApplication());
    assertEquals(C.USAGE_MEDIA,controller.player().getAudioAttributes().usage);
    assertEquals(TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED,controller.player().getTrackSelectionParameters().audioOffloadPreferences.audioOffloadMode);
    assertTrue(controller.player() instanceof ExoPlayer);controller.close();controller.close();
  }
  @Test public void serviceCreateDestroyCyclesReleaseSessionAndStaticOwner(){
    for(int i=0;i<3;i++){
      ServiceController<PlaybackService> lifecycle=Robolectric.buildService(PlaybackService.class).create();PlaybackService service=lifecycle.get();
      assertSame(service,PlaybackService.instance);assertNotNull(service.getSessions().get(0));assertEquals(1,service.getSessions().size());
      lifecycle.destroy();assertNull(PlaybackService.instance);assertEquals("{}",PlaybackService.snapshot);assertTrue(service.getSessions().isEmpty());
    }
  }
}
