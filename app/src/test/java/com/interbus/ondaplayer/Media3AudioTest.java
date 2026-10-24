package com.interbus.ondaplayer;

import static org.junit.Assert.*;
import android.content.Context;
import android.net.Uri;
import androidx.media3.common.*;
import androidx.media3.exoplayer.*;
import androidx.media3.test.utils.*;
import androidx.media3.test.utils.robolectric.*;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

/** Real ExoPlayer/extractors with a fake renderer: no physical codec or DAC claim. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
@LooperMode(LooperMode.Mode.PAUSED)
public class Media3AudioTest {
  private ExoPlayer player;
  private FakeRenderer renderer;
  private OndaAudioController controller;
  private final Map<String,File> files=new HashMap<>();
  private final Map<String,Integer> sourceOpens=new java.util.concurrent.ConcurrentHashMap<>();
  private JSONObject track(String id)throws Exception{return new JSONObject().put("id",id).put("title",id).put("duration",.25);}
  private JSONArray queue(String... ids)throws Exception{JSONArray q=new JSONArray();for(String id:ids)q.put(track(id));return q;}
  @Before public void setup()throws Exception{
    Context context=RuntimeEnvironment.getApplication();
    for(String[] fixture:new String[][]{{"a","mp3-uslt.mp3"},{"b","flac-plain.flac"},{"c","flac-synced.flac"}}){
      File file=new File(context.getCacheDir(),fixture[1]);try(InputStream in=getClass().getResourceAsStream("/lyrics/"+fixture[1])){assertNotNull(in);Files.copy(in,file.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);}files.put(fixture[0],file);
    }
    renderer=new FakeRenderer(C.TRACK_TYPE_AUDIO);
    androidx.media3.datasource.DefaultDataSource.Factory data=new androidx.media3.datasource.DefaultDataSource.Factory(context).setTransferListener(new androidx.media3.datasource.TransferListener(){
      public void onTransferInitializing(androidx.media3.datasource.DataSource s,androidx.media3.datasource.DataSpec d,boolean network){}
      public void onTransferStart(androidx.media3.datasource.DataSource s,androidx.media3.datasource.DataSpec d,boolean network){sourceOpens.merge(d.uri.toString(),1,Integer::sum);}
      public void onBytesTransferred(androidx.media3.datasource.DataSource s,androidx.media3.datasource.DataSpec d,boolean network,int count){}
      public void onTransferEnd(androidx.media3.datasource.DataSource s,androidx.media3.datasource.DataSpec d,boolean network){}
    });
    player=new ExoPlayer.Builder(context,(handler,video,audio,text,metadata)->new Renderer[]{renderer})
      .setMediaSourceFactory(new androidx.media3.exoplayer.source.DefaultMediaSourceFactory(data)).setClock(new FakeClock(true)).build();
    controller=new OndaAudioController(player,t->{File f=files.get(t.optString("id"));if(f==null)throw new FileNotFoundException();
      return new MediaItem.Builder().setMediaId(t.optString("id")).setUri(Uri.fromFile(f)).setMediaMetadata(OndaAudioController.metadata(t)).build();});
  }
  @After public void teardown(){if(controller!=null)controller.close();}
  @Test public void mp3AndFlacUseOneEngineAndAdvanceThroughRealExtractors()throws Exception{
    List<String> transitions=new ArrayList<>();player.addListener(new Player.Listener(){@Override public void onMediaItemTransition(MediaItem item,int reason){if(item!=null)transitions.add(item.mediaId);}});
    controller.synchronize(queue("a","b"),track("a"));controller.select("a",0,true);
    TestPlayerRunHelper.runUntilPlaybackState(player,Player.STATE_ENDED);
    assertSame(player,controller.player());assertEquals("b",player.getCurrentMediaItem().mediaId);
    assertTrue(transitions.contains("a"));assertTrue(transitions.contains("b"));
    List<String> formats=new ArrayList<>();for(Format format:renderer.getFormatsRead())formats.add(format.sampleMimeType);
    assertTrue(formats.toString(),formats.contains(MimeTypes.AUDIO_MPEG));assertTrue(formats.toString(),formats.contains(MimeTypes.AUDIO_FLAC));assertTrue(renderer.sampleBufferReadCount>0);
  }
  @Test public void productionSourcesSniffLegacyExtensionsAndLeaveOriginalsUntouched()throws Exception{
    productionSourcesPreserveOriginals(true);
  }
  @Test public void productionFlacExtractionDoesNotDependOnNormalization()throws Exception{
    productionSourcesPreserveOriginals(false);
  }
  private void productionSourcesPreserveOriginals(boolean normalization)throws Exception{
    controller.close();Context context=RuntimeEnvironment.getApplication();
    OndaAudioController.NativeSources sources=new OndaAudioController.NativeSources(context);
    for(String id:Arrays.asList("a","b")){File target=MainActivity.musicFile(context,id);target.getParentFile().mkdirs();Files.copy(files.get(id).toPath(),target.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);}
    renderer=new FakeRenderer(C.TRACK_TYPE_AUDIO);
    player=new ExoPlayer.Builder(context,(handler,video,audio,text,metadata)->new Renderer[]{renderer}).setMediaSourceFactory(sources.factory()).setClock(new FakeClock(true)).build();
    controller=new OndaAudioController(player,sources);controller.loudness.setEnabled(normalization);controller.synchronize(queue("a","b"),track("a"));
    assertTrue("timeline construction must defer source access",sources.opened.isEmpty());
    controller.select("a",0,true);TestPlayerRunHelper.runUntilPlaybackState(player,Player.STATE_ENDED);
    assertEquals(Uri.fromFile(MainActivity.musicFile(context,"b")),sources.opened.get("b"));
    for(String id:Arrays.asList("a","b"))assertArrayEquals(Files.readAllBytes(files.get(id).toPath()),Files.readAllBytes(MainActivity.musicFile(context,id).toPath()));
    List<String> formats=new ArrayList<>();for(Format format:renderer.getFormatsRead())formats.add(format.sampleMimeType);
    assertTrue(formats.contains(MimeTypes.AUDIO_MPEG));assertTrue(formats.contains(MimeTypes.AUDIO_FLAC));
    assertEquals(normalization,controller.loudness.enabled());
  }
  @Test public void metadataAndQueueEditsRetainTheEngineAndCurrentPosition()throws Exception{
    controller.synchronize(queue("a","b","c"),track("b"));controller.select("b",80,false);
    TestPlayerRunHelper.runUntilPlaybackState(player,Player.STATE_READY);
    TestPlayerRunHelper.advance(player).untilFullyBuffered();TestPlayerRunHelper.runUntilPendingCommandsAreFullyHandled(player);
    long at=player.getCurrentPosition();int opens=sourceOpens.get(Uri.fromFile(files.get("b")).toString());
    JSONObject current=track("b").put("title","Nome editado");controller.synchronize(queue("a","b","c"),current);
    TestPlayerRunHelper.runUntilPendingCommandsAreFullyHandled(player);
    assertEquals("metadata edit reopened the source",opens,(int)sourceOpens.get(Uri.fromFile(files.get("b")).toString()));
    assertEquals("Nome editado",player.getMediaMetadata().title.toString());assertEquals(at,player.getCurrentPosition());
    controller.synchronize(queue("c","b","a"),current);TestPlayerRunHelper.runUntilPendingCommandsAreFullyHandled(player);
    // Media3 may reconfigure a renderer to discard a preloaded next item when the order changes.
    assertSame(player,controller.player());assertFalse(renderer.isReleased);
    assertEquals("b",player.getCurrentMediaItem().mediaId);assertEquals("position after reorder",at,player.getCurrentPosition());
    assertFalse(player.getPlayWhenReady());assertEquals("c",player.getMediaItemAt(0).mediaId);
    assertEquals("a",player.getMediaItemAt(player.getNextMediaItemIndex()).mediaId);
  }
  @Test public void seekPauseAndResumeUseTheRealPlayerClock()throws Exception{
    controller.synchronize(queue("b"),track("b"));controller.select("b",50,false);TestPlayerRunHelper.runUntilPlaybackState(player,Player.STATE_READY);
    assertEquals(50,player.getCurrentPosition());player.seekTo(120);TestPlayerRunHelper.runUntilPendingCommandsAreFullyHandled(player);assertEquals(120,player.getCurrentPosition());
    player.pause();long at=player.getCurrentPosition();assertFalse(player.isPlaying());assertEquals(at,player.getCurrentPosition());
    player.play();TestPlayerRunHelper.runUntilPlaybackState(player,Player.STATE_ENDED);assertTrue(player.getCurrentPosition()>=at);
  }
  @Test public void repeatOneAndPauseAtEndPreserveNativeSemantics()throws Exception{
    controller.synchronize(queue("a","b"),track("a"));controller.repeat("one");
    final int[] repetitions={0};player.addListener(new Player.Listener(){@Override public void onMediaItemTransition(MediaItem item,int reason){if(reason==Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT){repetitions[0]++;player.pause();}}});
    controller.select("a",0,true);RobolectricUtil.runMainLooperUntil(()->repetitions[0]>0);assertEquals("a",player.getCurrentMediaItem().mediaId);
    controller.repeat("off");controller.pauseAtEnd(true);controller.select("a",0,true);TestPlayerRunHelper.runUntilPlayWhenReady(player,false);
    assertEquals("a",player.getCurrentMediaItem().mediaId);assertFalse(player.getPlayWhenReady());
    controller.select("b",0,false);assertEquals("b",player.getCurrentMediaItem().mediaId);assertFalse(player.getPlayWhenReady());
  }
  @Test public void unavailableQueuedFileReportsAnErrorAndCanBeReleased()throws Exception{
    controller.synchronize(queue("a","missing"),track("a"));
    // Select the missing entry explicitly: preloading may report an error before a natural transition.
    controller.select("missing",0,true);
    PlaybackException error=TestPlayerRunHelper.runUntilError(player);assertNotNull(error);assertEquals("missing",player.getCurrentMediaItem().mediaId);
    assertEquals(2,player.getMediaItemCount());controller.close();controller.close();assertTrue(renderer.isReleased);
  }
  @Test public void shuffleUsesExistingOrderAndCloseRejectsFurtherOperations()throws Exception{
    controller.synchronize(queue("b","c","a"),track("b"));controller.shuffle(true);controller.repeat("all");
    assertTrue(player.getShuffleModeEnabled());assertEquals(Player.REPEAT_MODE_ALL,player.getRepeatMode());assertEquals("c",player.getMediaItemAt(1).mediaId);
    controller.close();controller.close();try{controller.synchronize(queue("a"),track("a"));fail("released controller accepted work");}catch(IllegalStateException expected){}
  }
}
