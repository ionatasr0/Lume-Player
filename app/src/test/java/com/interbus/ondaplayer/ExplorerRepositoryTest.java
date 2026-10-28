package com.interbus.ondaplayer;

import static org.junit.Assert.*;
import android.content.Context;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
public class ExplorerRepositoryTest {
  Context context;ExplorerRepository repository;
  @Before public void setup(){context=RuntimeEnvironment.getApplication();context.deleteDatabase("onda-explorer.db");repository=new ExplorerRepository(context);}
  @After public void close(){repository.close();}
  JSONObject location(String volume)throws Exception{return new JSONObject().put("kind","media").put("volume",volume).put("path","Music/Rock/");}
  @Test public void savedFoldersSurviveRestartWithoutRegisteringAnyMusic()throws Exception{
    JSONObject item=new JSONObject().put("name","Rock").put("location",location("external_primary"));
    assertEquals(1,repository.change("save",item).length());
    repository.change("pin",new JSONObject(item.toString()).put("pinned",true));
    repository.close();repository=new ExplorerRepository(context);
    JSONArray saved=repository.saved();assertEquals(1,saved.length());assertTrue(saved.getJSONObject(0).getBoolean("pinned"));
    assertTrue(NativeMusicFiles.knownByHash(context).isEmpty());
    assertEquals(0,repository.change("remove",item).length());repository.close();repository=new ExplorerRepository(context);assertEquals(0,repository.saved().length());
  }
  @Test public void pinOnlyDoesNotClaimLibraryInclusionAndSavePreservesItOnRestart()throws Exception{
    JSONObject item=new JSONObject().put("name","Rock").put("location",location("external_primary")).put("pinned",true);
    JSONArray result=repository.change("pin",item);assertFalse(result.getJSONObject(0).getBoolean("included"));
    result=repository.change("save",item);assertTrue(result.getJSONObject(0).getBoolean("included"));
    repository.close();repository=new ExplorerRepository(context);assertTrue(repository.saved().getJSONObject(0).getBoolean("included"));
    assertTrue(repository.change("pin",new JSONObject(item.toString()).put("pinned",false)).getJSONObject(0).getBoolean("included"));
    assertTrue(NativeMusicFiles.knownByHash(context).isEmpty());
  }
  @Test public void volumesRemainDistinctAndLocationOrderDoesNotDuplicateSavedFolders()throws Exception{
    JSONObject item=new JSONObject().put("name","Rock").put("location",location("external_primary"));repository.change("save",item);
    JSONObject reordered=new JSONObject().put("path","Music/Rock/").put("volume","external_primary").put("kind","media");repository.change("save",new JSONObject().put("name","Renamed").put("location",reordered));
    assertEquals(1,repository.saved().length());repository.change("save",new JSONObject().put("name","Rock SD").put("location",location("abcd-1234")));assertEquals(2,repository.saved().length());
  }
  @Test public void cacheIsDisposableAndNewProcessMustRevalidateTheProvider()throws Exception{
    JSONObject loc=location("external_primary");JSONArray items=new JSONArray().put(new JSONObject().put("name","a.flac"));repository.cache(loc,items);assertEquals(1,repository.cached(loc).length());
    assertEquals(1,repository.cached(new JSONObject(loc.toString()).put("_refresh",true)).length());
    repository.close();repository=new ExplorerRepository(context);assertNull(repository.cached(loc));
    repository.change("save",new JSONObject().put("name","Rock").put("location",loc));repository.invalidate();assertEquals(1,repository.saved().length());
  }
}
