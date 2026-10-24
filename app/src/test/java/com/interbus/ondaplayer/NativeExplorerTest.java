package com.interbus.ondaplayer;

import static org.junit.Assert.*;
import android.app.Application;
import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.*;
import android.provider.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowContentResolver;

/** Real ContentResolver/cursors/files in Robolectric. Metadata decoding is injected, not a device test. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
public class NativeExplorerTest {
  Context context;NativeExplorer explorer;Provider provider;
  final BlockingQueue<JSONObject> events=new LinkedBlockingQueue<>();
  @Before public void prepare()throws Exception{
    context=RuntimeEnvironment.getApplication();
    Shadows.shadowOf((Application)context).grantPermissions(android.Manifest.permission.READ_EXTERNAL_STORAGE);
    provider=new Provider();android.content.pm.ProviderInfo info=new android.content.pm.ProviderInfo();info.authority="media";provider.attachInfo(context,info);
    ShadowContentResolver.registerProviderInternal("media",provider);
    explorer=new NativeExplorer(context,(NativeExplorer.MetadataReader)(record,uri)->{try{record.put("format",record.optString("fileName").endsWith(".flac")?"FLAC":"MP3").put("title","Tag original").put("artist","Artista").put("duration",30);return true;}catch(Exception e){return false;}},events::add);
  }
  @After public void close(){explorer.close();}
  JSONObject finish(String request)throws Exception{JSONObject event;long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(10);while(System.nanoTime()<deadline){event=events.poll(1,TimeUnit.SECONDS);if(event!=null&&request.equals(event.optString("requestId"))&&("done".equals(event.optString("type"))||"error".equals(event.optString("type"))))return event;}throw new AssertionError("worker timeout");}
  @Test public void browseIndexedFoldersAndImportOnlyRequestedDepth()throws Exception{
    explorer.roots("roots");JSONObject roots=finish("roots");JSONArray sources=roots.getJSONArray("roots");assertTrue(sources.length()>=1);assertEquals("Armazenamento interno",sources.getJSONObject(0).getString("name"));Set<String> rootIds=new HashSet<>();for(int i=0;i<sources.length();i++)assertTrue(rootIds.add(sources.getJSONObject(i).getJSONObject("location").toString()));
    explorer.list("root",NativeExplorer.mediaLocation("external","").toString());JSONArray top=finish("root").getJSONArray("items");assertEquals("Music",top.getJSONObject(0).getString("name"));
    JSONObject loc=NativeExplorer.mediaLocation("external","Music/");explorer.list("folder",loc.toString());JSONArray rows=finish("folder").getJSONArray("items");assertEquals(2,rows.length());assertTrue(rows.getJSONObject(0).getBoolean("directory")||rows.getJSONObject(1).getBoolean("directory"));
    explorer.importNodes("flat",new JSONArray().put(new JSONObject().put("directory",true).put("location",loc)).toString(),false,false);
    JSONObject done=finish("flat");assertFalse(done.optBoolean("cancelled"));assertEquals(1,done.getInt("processed"));assertEquals(done.toString(),0,done.getInt("errors"));
    // All native references retain the original content URI and contain no copied media bytes.
    Map<String,List<JSONObject>> known=NativeMusicFiles.knownByHash(context);assertEquals(1,known.size());JSONObject record=known.values().iterator().next().get(0);
    assertEquals("content://media/external/audio/media/1",record.getJSONObject("nativeSource").getString("uri"));assertEquals("Tag original",record.getString("title"));assertFalse(record.has("file"));assertEquals(0,new File(context.getFilesDir(),"music").listFiles()==null?0:new File(context.getFilesDir(),"music").listFiles().length);
    explorer.importNodes("deep",new JSONArray().put(new JSONObject().put("directory",true).put("location",loc)).toString(),true,true);
    done=finish("deep");assertEquals(done.toString(),"done",done.optString("type"));assertEquals(2,done.getInt("processed"));assertEquals(1,done.getInt("skipped"));assertEquals(2,NativeMusicFiles.knownByHash(context).size());
  }
  @Test public void flatDeviceListAndPreviewPlayWithoutTouchingTheLibrary()throws Exception{
    JSONObject all=NativeExplorer.mediaLocation("external","").put("all",true);
    explorer.list("all",all.toString());JSONArray rows=finish("all").getJSONArray("items");
    assertEquals(2,rows.length());for(int i=0;i<rows.length();i++)assertFalse(rows.getJSONObject(i).getBoolean("directory"));
    assertEquals("Music/Sub/",rows.getJSONObject(1).getString("folder"));
    JSONArray nodes=new JSONArray().put(rows.getJSONObject(0)).put(new JSONObject().put("location",NativeExplorer.mediaLocation("external","../").put("id",9)));
    explorer.preview("preview",nodes.toString());JSONArray ids=finish("preview").getJSONArray("ids");
    assertTrue(ids.getString(0).startsWith(ExternalOpen.PREFIX));assertTrue(ids.isNull(1));
    assertEquals("content://media/external/audio/media/1",ExternalOpen.uri(ids.getString(0)).toString());
    assertTrue("preview never registers library references",NativeMusicFiles.knownByHash(context).isEmpty());
  }
  @Test public void cancellationAndRevocationKeepOriginalsAndReferencesRecoverable()throws Exception{
    byte[] original=provider.files.get(1L).toPath().toFile().isFile()?java.nio.file.Files.readAllBytes(provider.files.get(1L).toPath()):new byte[0];
    NativeExplorer[] handle={null};NativeExplorer cancelled=new NativeExplorer(context,(NativeExplorer.MetadataReader)(r,u)->true,event->{events.add(event);if("progress".equals(event.optString("type")))handle[0].cancel();});handle[0]=cancelled;
    try{
      JSONObject loc=NativeExplorer.mediaLocation("external","Music/").put("id",1);
      cancelled.importNodes("cancel",new JSONArray().put(new JSONObject().put("directory",false).put("location",loc)).toString(),false,false);
      assertTrue(finish("cancel").getBoolean("cancelled"));assertArrayEquals(original,java.nio.file.Files.readAllBytes(provider.files.get(1L).toPath()));assertTrue(NativeMusicFiles.knownByHash(context).isEmpty());
      Shadows.shadowOf((Application)context).denyPermissions(android.Manifest.permission.READ_EXTERNAL_STORAGE);
      explorer.list("denied",NativeExplorer.mediaLocation("external","Music/").toString());assertEquals("error",finish("denied").getString("type"));
    }finally{cancelled.close();}
  }
  @Test public void forgedLocationsAndParentTraversalCannotEscapeAuthorizedSources()throws Exception{
    assertFalse(NativeExplorer.safePath("../Music/"));assertFalse(NativeExplorer.safePath("Music/../Download/"));assertFalse(NativeExplorer.safePath("/data/"));assertTrue(NativeExplorer.safePath("Music/Rock/"));
    explorer.list("forged",NativeExplorer.mediaLocation("unmounted-sd","").toString());assertEquals("error",finish("forged").optString("type"));
    explorer.list("traversal",NativeExplorer.mediaLocation("external","../").toString());assertEquals("error",finish("traversal").optString("type"));
    Uri tree=DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents","primary:Music");
    explorer.list("ungranted",NativeExplorer.treeLocation(tree,"primary:Music").toString());assertEquals("error",finish("ungranted").optString("type"));
  }
  @Test public void authorizedTreeShowsEmptyFoldersAndPersistsUntilGrantRevoked()throws Exception{
    Uri tree=DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents","primary:Music");
    TreeProvider provider=new TreeProvider();android.content.pm.ProviderInfo info=new android.content.pm.ProviderInfo();info.authority="com.android.externalstorage.documents";provider.attachInfo(context,info);ShadowContentResolver.registerProviderInternal("com.android.externalstorage.documents",provider);
    context.getContentResolver().takePersistableUriPermission(tree,Intent.FLAG_GRANT_READ_URI_PERMISSION);
    assertTrue(NativeMusicFiles.rememberTree(context,tree));assertTrue(NativeMusicFiles.hasTreePermission(context,tree));
    explorer.selectedTree("chosen",tree);assertEquals("Music",finish("chosen").getString("name"));
    JSONObject loc=NativeExplorer.treeLocation(tree,"primary:Music");explorer.list("tree",loc.toString());JSONArray rows=finish("tree").getJSONArray("items");
    assertEquals(2,rows.length());assertTrue(rows.getJSONObject(0).getBoolean("directory"));assertEquals("Empty",rows.getJSONObject(0).getString("name"));
    explorer.list("empty",NativeExplorer.treeLocation(tree,"primary:Music/Empty").toString());assertEquals(0,finish("empty").getJSONArray("items").length());
    context.getContentResolver().releasePersistableUriPermission(tree,Intent.FLAG_GRANT_READ_URI_PERMISSION);
    explorer.list("revoked",loc.toString());assertEquals("error",finish("revoked").getString("type"));assertEquals(1,NativeMusicFiles.knownTrees(context).size());
  }
  @Test public void largeListingStreamsAndPreviewDoesNotWaitForAcknowledgements()throws Exception{
    provider.rows=350;explorer.list("stream",NativeExplorer.mediaLocation("external","").put("all",true).toString());
    JSONObject first=events.poll(5,TimeUnit.SECONDS);assertNotNull(first);assertEquals("batch",first.getString("type"));assertEquals(100,first.getJSONArray("items").length());
    JSONObject second=events.poll(5,TimeUnit.SECONDS);assertNotNull(second);assertEquals("batch",second.getString("type"));
    // Browser is waiting on backpressure; chosen-track resolution has its own executor.
    explorer.preview("urgent",new JSONArray().put(new JSONObject().put("location",NativeExplorer.mediaLocation("external","Music/").put("id",1))).toString());
    assertTrue(finish("urgent").getJSONArray("ids").getString(0).startsWith("ext-"));
    explorer.acknowledgeList("stream");explorer.acknowledgeList("stream");JSONObject done=finish("stream");assertTrue(done.getBoolean("complete"));assertEquals(50,done.getJSONArray("items").length());
    assertTrue(NativeMusicFiles.knownByHash(context).isEmpty());
  }
  @Test public void cancelledListingCannotMarkAPartialSnapshotComplete()throws Exception{
    provider.rows=350;explorer.list("cancel-list",NativeExplorer.mediaLocation("external","").put("all",true).toString());
    assertEquals("batch",events.poll(5,TimeUnit.SECONDS).getString("type"));explorer.cancelList("cancel-list");JSONObject done=finish("cancel-list");assertTrue(done.getBoolean("cancelled"));assertFalse(done.getBoolean("complete"));
  }
  public static class TreeProvider extends ContentProvider {
    @Override public boolean onCreate(){return true;}
    @Override public Cursor query(Uri uri,String[] columns,String selection,String[] args,String order){
      MatrixCursor cursor=new MatrixCursor(columns);String id=DocumentsContract.getDocumentId(uri);boolean children="children".equals(uri.getLastPathSegment());
      String[] ids=children?(id.equals("primary:Music")?new String[]{"primary:Music/Empty","primary:Music/a.flac","primary:Music2/outside.flac"}:new String[0]):new String[]{id};
      for(String doc:ids){boolean dir=doc.equals("primary:Music")||doc.endsWith("Empty");Object[] values=new Object[columns.length];for(int i=0;i<columns.length;i++){
        String col=columns[i];values[i]=col.equals(DocumentsContract.Document.COLUMN_DOCUMENT_ID)?doc:col.equals(DocumentsContract.Document.COLUMN_DISPLAY_NAME)?doc.substring(doc.lastIndexOf('/')+1).replace("primary:",""):col.equals(DocumentsContract.Document.COLUMN_MIME_TYPE)?(dir?DocumentsContract.Document.MIME_TYPE_DIR:"audio/flac"):col.equals(DocumentsContract.Document.COLUMN_FLAGS)?0L:1L;
      }cursor.addRow(values);}return cursor;
    }
    @Override public String getType(Uri uri){return DocumentsContract.Document.MIME_TYPE_DIR;}
    @Override public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
    @Override public int delete(Uri u,String s,String[] a){throw new AssertionError("must not delete");}
    @Override public int update(Uri u,ContentValues v,String s,String[] a){throw new AssertionError("must not update");}
  }
  public static class Provider extends ContentProvider {
    int rows=2;final Map<Long,File> files=new HashMap<>();
    @Override public boolean onCreate(){try{for(long i=1;i<=2;i++){File f=File.createTempFile("explorer-"+i,".audio",getContext().getCacheDir());try(FileOutputStream out=new FileOutputStream(f)){out.write(("original-bytes-"+i).getBytes("UTF-8"));}files.put(i,f);}return true;}catch(Exception e){throw new RuntimeException(e);}}
    @Override public Cursor query(Uri uri,String[] columns,String selection,String[] args,String order){MatrixCursor result=new MatrixCursor(columns);String last=uri.getLastPathSegment();for(long i=1;i<=rows;i++){
      if(last.matches("\\d+")&&!last.equals(String.valueOf(i)))continue;
      Object[] values=new Object[columns.length];for(int n=0;n<columns.length;n++){
        String col=columns[n];values[n]=col.equals("_id")?i:col.equals("_display_name")?(i==1?"a.mp3":"b.flac"):col.equals("mime_type")?(i==1?"audio/mpeg":"audio/flac"):col.equals("_data")?Environment.getExternalStorageDirectory()+"/Music/"+(i==1?"a.mp3":"Sub/b.flac"):col.equals("_size")?(files.containsKey(i)?files.get(i).length():1L):col.equals("date_modified")?1L:0L;
      }result.addRow(values);
    }return result;}
    @Override public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException{return ParcelFileDescriptor.open(files.get(Long.parseLong(uri.getLastPathSegment())),ParcelFileDescriptor.MODE_READ_ONLY);}
    @Override public String getType(Uri uri){return "audio/mpeg";}
    @Override public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
    @Override public int delete(Uri u,String s,String[] a){throw new AssertionError("Explorer must never delete originals");}
    @Override public int update(Uri u,ContentValues v,String s,String[] a){throw new AssertionError("Explorer must never modify originals");}
  }
}

