package com.interbus.ondaplayer;

import static org.junit.Assert.*;
import android.content.Context;
import android.net.Uri;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
@LooperMode(LooperMode.Mode.PAUSED)
public class ExplorerSessionTest {
  /** 30/10: playing from Pastas › No aparelho is the last song too; reopening the app must come back to it. */
  @Test public void deviceSessionsBecomeTheBookmarkAndCarryWhatRestoresThem()throws Exception{
    Context c=RuntimeEnvironment.getApplication();JSONObject track=new JSONObject().put("id","durable").put("title","Saved");JSONArray queue=new JSONArray().put(track);
    NativeSessionStore.save(c,track,queue,"off",9000,30000,.7f,false);
    String id=ExternalOpen.register(Uri.parse("content://files/session-song"),"audio/flac","song.flac",42);
    assertTrue("preview IDs must pass the bridge gate before Media3 Play",MainActivity.hasPlayableTrack(c,id));
    JSONObject temporary=new JSONObject().put("id",id).put("title","Song");NativeSessionStore.save(c,temporary,new JSONArray().put(temporary),"all",4000,0,.7f,false,true);
    NativeSessionStore.State restored=NativeSessionStore.read(c);assertEquals(id,restored.track.getString("id"));assertEquals(4000,restored.position);assertTrue(restored.temporary);
    JSONObject externals=new JSONObject(c.getSharedPreferences("onda_native_session",Context.MODE_PRIVATE).getString("externals","{}"));
    assertEquals("content://files/session-song",externals.getJSONObject(id).getString("uri"));
    ExternalOpen.release(id);assertFalse(MainActivity.hasPlayableTrack(c,id));
    // After a restart the file must still be readable to come back; an unreadable one is not offered.
    assertFalse(NativeSessionStore.restoreExternal(c,id));assertEquals("{}",NativeSessionStore.snapshot(c));
  }
  @Test public void temporaryFolderOfCanonicalTracksAlsoKeepsTheLastLibraryBookmark()throws Exception{
    Context c=RuntimeEnvironment.getApplication();JSONObject track=new JSONObject().put("id","demo-orbita").put("demo",true).put("asset","audio/orbita.mp3").put("title","Orbita");JSONArray original=new JSONArray().put(track);
    NativeSessionStore.save(c,track,original,"off",9000,30000,.7f,false);
    ServiceController<PlaybackService> lifecycle=Robolectric.buildService(PlaybackService.class).create();
    try{
      JSONObject another=new JSONObject(track.toString()).put("id","other");
      lifecycle.get().handle(new JSONObject().put("action","queue").put("queue",new JSONArray().put(track).put(another)).put("temporary",true));
      JSONArray saved=new JSONArray(c.getSharedPreferences("onda_native_session",Context.MODE_PRIVATE).getString("queue","[]"));assertEquals(1,saved.length());assertEquals("demo-orbita",saved.getJSONObject(0).getString("id"));
    }finally{lifecycle.destroy();}
  }
}
