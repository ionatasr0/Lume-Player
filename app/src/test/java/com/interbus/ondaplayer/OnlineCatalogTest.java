package com.interbus.ondaplayer;

import static org.junit.Assert.*;
import android.content.Context;
import android.net.Uri;
import android.webkit.WebResourceResponse;
import androidx.media3.exoplayer.ExoPlayer;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
@LooperMode(LooperMode.Mode.PAUSED)
public class OnlineCatalogTest {
  private static final String MBID="550e8400-e29b-41d4-a716-446655440000";
  private Uri request(String query){return Uri.parse("https://appassets.androidplatform.net/assets/www/online-catalog?"+query);}
  private static final class Connection extends HttpURLConnection {
    int code=200;byte[] bytes="{\"recordings\":[]}".getBytes(StandardCharsets.UTF_8);boolean disconnected,timeout;
    Connection() throws Exception {super(new URL("https://musicbrainz.org"));}
    public void disconnect(){disconnected=true;}public boolean usingProxy(){return false;}public void connect(){}
    public int getResponseCode()throws IOException{if(timeout)throw new SocketTimeoutException();return code;}
    public InputStream getInputStream(){return new ByteArrayInputStream(bytes);}
  }
  private String body(WebResourceResponse response)throws Exception{
    try(InputStream in=response.getData();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)out.write(b,0,n);return out.toString("UTF-8");}
  }
  @Test public void searchEscapesLiteralInputAndFixesServer()throws Exception{
    String url=OnlineCatalog.endpoint(request("op=search&kind=recording&q="+Uri.encode("Belchior \"x\" & y")+"&offset=20"));
    assertTrue(url.startsWith("https://musicbrainz.org/ws/2/recording?query="));
    assertTrue(url.contains("%5C%22x%5C%22"));assertTrue(url.endsWith("&limit=20&offset=20&fmt=json"));
  }
  @Test public void rejectsArbitraryEndpointsInvalidIdsAndUnboundedPaging(){
    for(String query:new String[]{"op=search&kind=https://evil.example&q=aa","op=search&kind=artist&q=x","op=artist&id=../foo","op=album&id="+MBID+"&offset=1001","op=album&id="+MBID+"&offset=-20","op=search&kind=artist&q=aa&offset=oops","op=other&id="+MBID}){
      try{OnlineCatalog.endpoint(request(query));fail(query);}catch(IOException expected){}
    }
  }
  @Test public void browseUsesDocumentedResources()throws Exception{
    assertTrue(OnlineCatalog.endpoint(request("op=artist&id="+MBID)).contains("release-group?artist="+MBID));
    assertTrue(OnlineCatalog.endpoint(request("op=album&id="+MBID)).contains("release?release-group="+MBID));
    assertTrue(OnlineCatalog.endpoint(request("op=release&id="+MBID)).contains("release/"+MBID+"?inc=recordings+artist-credits"));
    assertTrue(OnlineCatalog.endpoint(request("op=recording&id="+MBID)).contains("recording/"+MBID+"?inc=artists+releases"));
  }
  @Test public void cachesResponsesAndIdentifiesAppWithoutFollowingRedirects()throws Exception{
    Connection connection=new Connection();int[] calls={0};OnlineCatalog catalog=new OnlineCatalog(url->{calls[0]++;return connection;});
    assertEquals(200,catalog.handle(request("op=search&kind=artist&q=Belchior")).getStatusCode());
    assertTrue(body(catalog.handle(request("op=search&kind=artist&q=Belchior"))).contains("recordings"));
    assertEquals(1,calls[0]);assertTrue(connection.disconnected);assertFalse(connection.getInstanceFollowRedirects());
    assertTrue(connection.getRequestProperty("User-Agent").contains("OndaAPI/0.1.0-alpha"));assertEquals(8000,connection.getConnectTimeout());
  }
  @Test public void throttledServiceBacksOffInsteadOfRetryingInALoop()throws Exception{
    Connection connection=new Connection();connection.code=429;int[] calls={0};OnlineCatalog catalog=new OnlineCatalog(url->{calls[0]++;return connection;});
    assertEquals(503,catalog.handle(request("op=search&kind=artist&q=Belchior")).getStatusCode());
    assertTrue(body(catalog.handle(request("op=search&kind=artist&q=Outro"))).contains("Aguarde um minuto"));assertEquals(1,calls[0]);
  }
  @Test public void rejectsRedirectsTimeoutsAndOversizedResponses()throws Exception{
    for(int mode=0;mode<3;mode++){
      Connection c=new Connection();if(mode==0)c.code=302;else if(mode==1)c.timeout=true;else c.bytes=new byte[2*1024*1024+1];
      WebResourceResponse response=new OnlineCatalog(url->c).handle(request("op=search&kind=artist&q=Belchior"));
      assertEquals(503,response.getStatusCode());assertTrue(new JSONObject(body(response)).has("error"));assertTrue(c.disconnected);
    }
  }
  @Test public void onlineSourceResolvesByAuditedIdIgnoringSuppliedUrl()throws Exception{
    Context context=RuntimeEnvironment.getApplication();JSONObject track=new JSONObject().put("id","online-moonlight-presto").put("online",true).put("url","https://evil.example/audio.mp3");
    assertEquals(OnlineSources.url("online-moonlight-presto"),OndaAudioController.sourceUri(context,track).toString());
    track.put("id","online-unreviewed");try{OndaAudioController.sourceUri(context,track);fail();}catch(IOException expected){}
  }
  @Test public void mixedQueuePersistsAndCanResumeWithoutCatalogRequests()throws Exception{
    Context context=RuntimeEnvironment.getApplication();JSONObject online=new JSONObject().put("id","online-moonlight-presto").put("online",true);
    JSONObject local=new JSONObject().put("id","demo-orbita").put("demo",true).put("asset","audio/orbita.mp3");JSONArray queue=new JSONArray().put(local).put(online);
    OndaAudioController controller=new OndaAudioController(context);
    try{
      controller.synchronize(queue,online);assertEquals(2,controller.player().getMediaItemCount());
      assertEquals("online-moonlight-presto",controller.player().getMediaItemAt(1).mediaId);
      NativeSessionStore.save(context,online,queue,"all",15000,494000,.75f,false);
      JSONObject resumed=new JSONObject(NativeSessionStore.snapshot(context));assertEquals("online-moonlight-presto",resumed.getString("id"));assertEquals(2,resumed.getJSONArray("queue").length());assertEquals(15,resumed.getDouble("position"),.01);
    }finally{controller.close();}
  }
  @Test public void packageAndShareAuthorityAreIndependent(){
    assertEquals("com.interbus.ondaapi",BuildConfig.APPLICATION_ID);
    assertEquals("com.interbus.ondaapi.share",OndaShareFileProvider.AUTHORITY);
    assertTrue(OndaWidgets.ACTION_PREFIX.startsWith("com.interbus.ondaapi."));
  }
}
