package com.interbus.ondaplayer;

import static org.junit.Assert.*;
import android.content.Context;
import android.net.Uri;
import java.io.IOException;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** Java callers exercise the migrated controller's static source and nested resolver contracts. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
public class KotlinPlaybackInteropTest {
  @Test public void externalFlacKeepsItsOriginalUriAndIsReleasedWhenRemoved()throws Exception{
    Context context=RuntimeEnvironment.getApplication();
    Uri original=Uri.parse("content://core-interop/document/original.flac");
    String id=ExternalOpen.register(original,"audio/flac","original.flac",123);
    JSONObject track=new JSONObject().put("id",id).put("title","Original FLAC");
    OndaAudioController.NativeSources sources=new OndaAudioController.NativeSources(context);
    try{
      assertEquals(original,OndaAudioController.sourceUri(context,track));
      assertEquals("Original FLAC",OndaAudioController.metadata(track).title.toString());
      // The Java SAM must retain its checked-exception contract.
      OndaAudioController.Resolver resolver=sources;
      assertEquals(id,resolver.resolve(track).mediaId);
      assertTrue(sources.opened.isEmpty());
      sources.retain(java.util.Collections.emptySet());
      assertFalse(ExternalOpen.has(id));
    }finally{sources.clear();ExternalOpen.release(id);}
  }

  @Test public void staticSourceResolutionStillReportsIoFailuresToJava()throws Exception{
    Context context=RuntimeEnvironment.getApplication();
    for(JSONObject track:new JSONObject[]{
      new JSONObject().put("id","../invalid"),
      new JSONObject().put("id","core-video").put("video",true),
      new JSONObject().put("id","core-demo").put("demo",true).put("asset","audio/../x.mp3"),
      new JSONObject().put("id","core-missing-original")
    }){
      try{OndaAudioController.sourceUri(context,track);fail("invalid source accepted");}
      catch(IOException expected){}
    }
    assertEquals(Uri.parse("asset:///www/audio/orbita.mp3"),OndaAudioController.sourceUri(context,
      new JSONObject().put("id","core-demo").put("demo",true).put("asset","audio/orbita.mp3")));
  }
}
