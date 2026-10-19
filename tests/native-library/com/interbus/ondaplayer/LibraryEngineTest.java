package com.interbus.ondaplayer;
import android.content.*;import android.net.Uri;import android.database.Cursor;import android.provider.DocumentsContract;import java.nio.file.*;import java.util.*;import java.util.concurrent.*;import java.io.*;import org.json.*;

/** Executes production LibraryEngine against actual SQLite with fake document providers. */
public final class LibraryEngineTest {
 static void ok(boolean b,String message){if(!b)throw new AssertionError(message);}
 static final class Doc {
  String id,name,mime;long modified=10;byte[] bytes;
  Doc(String i,String n,String type,String data){id=i;name=n;mime=type;bytes=data.getBytes(java.nio.charset.StandardCharsets.UTF_8);}
  boolean directory(){return mime.equals(DocumentsContract.Document.MIME_TYPE_DIR);}
 }
 static final class Resolver extends ContentResolver{
  final Map<String,Doc> docs=new LinkedHashMap<>();final Set<String> blocked=new HashSet<>();int reads;
  Doc add(String id,String name,String data){Doc d=new Doc(id,name,name.endsWith(".flac")?"audio/flac":"audio/mpeg",data);docs.put(id,d);return d;}
  void dir(String id){docs.put(id,new Doc(id,id.substring(id.lastIndexOf('/')+1),DocumentsContract.Document.MIME_TYPE_DIR,""));}
  public Cursor query(Uri uri,String[] columns,String selection,String[] args,String order){
   String parent=DocumentsContract.getDocumentId(uri);if(blocked.contains(parent))throw new SecurityException("offline provider");
   List<Object[]> rows=new ArrayList<>();if(uri.toString().endsWith("/children")){
    if(!docs.containsKey(parent))throw new IllegalStateException("missing folder");
    for(Doc d:docs.values()){int slash=d.id.lastIndexOf('/');if(slash>=0&&d.id.substring(0,slash).equals(parent))rows.add(row(d,columns));}
   }else{Doc d=docs.get(parent);if(d!=null)rows.add(row(d,columns));}
   return new Cursor(Arrays.asList(columns),rows);
  }
  Object[] row(Doc d,String[] columns){Object[] row=new Object[columns.length];for(int i=0;i<row.length;i++){switch(columns[i]){case "document_id":row[i]=d.id;break;case "_display_name":row[i]=d.name;break;case "mime_type":row[i]=d.mime;break;case "_size":row[i]=d.bytes.length;break;case "last_modified":row[i]=d.modified;break;case "flags":row[i]=0;break;}}return row;}
  public InputStream openInputStream(Uri uri)throws IOException{Doc d=docs.get(DocumentsContract.getDocumentId(uri));if(d==null)throw new FileNotFoundException();reads++;return new ByteArrayInputStream(d.bytes);}
 }
 static final class Run {
  LibraryEngine engine;final BlockingQueue<JSONObject> messages=new LinkedBlockingQueue<>();final Context context;final AndroidMusicDiscovery metadata;final Resolver resolver;int serial;
  Run(Path directory,Resolver r,AndroidMusicDiscovery m){context=new Context(directory,r);resolver=r;metadata=m;engine=new LibraryEngine(context,m,messages::offer);}
  JSONObject waitFor(String id)throws Exception{JSONArray items=new JSONArray();for(;;){JSONObject e=messages.poll(60,TimeUnit.SECONDS);if(e==null)throw new AssertionError("timeout "+id);if(!id.equals(e.optString("requestId")))continue;if(e.optString("type").equals("batch")){JSONArray a=e.getJSONArray("items");for(int i=0;i<a.length();i++)items.put(a.get(i));}if(e.optString("type").equals("done")||e.optString("type").equals("error"))return e.put("items",items);}}
  String id(){return "t"+(++serial);}
  JSONObject add(Uri tree)throws Exception{NativeMusicFiles.grants.add(tree);NativeMusicFiles.known.add(tree);String id=id();engine.addFolder(id,tree);return waitFor(id);}
  JSONObject sync()throws Exception{String id=id();engine.sync(id,true,false);return waitFor(id);}
  JSONObject config(boolean auto,boolean recursive)throws Exception{String id=id();engine.configure(id,auto,recursive);return waitFor(id);}
  JSONObject status()throws Exception{String id=id();engine.status(id);return waitFor(id);}
  void close()throws Exception{engine.close();Thread.sleep(30);}
 }
 static Map<String,JSONObject> byName(JSONObject r){Map<String,JSONObject> out=new HashMap<>();JSONArray items=r.getJSONArray("items");for(int i=0;i<items.length();i++){JSONObject track=items.getJSONObject(i);out.put(track.optString("fileName"),track);}return out;}
 static Uri tree(String root){return Uri.parse("content://sd.provider/tree/"+Uri.encode(root));}
 public static void main(String[] args)throws Exception{
  Path directory=Paths.get(args[0]);Files.createDirectories(directory);Resolver files=new Resolver();files.dir("card:Music");files.dir("card:Music/Albums");files.dir("card:Other");
  files.add("card:Music/a","one.flac","flac one");files.add("card:Music/b","two.mp3","mpeg two");files.add("card:Music/Albums/c","three.flac","flac three");
  files.add("card:Other/out","outside.flac","never read");
  AndroidMusicDiscovery metadata=new AndroidMusicDiscovery();Run r=new Run(directory,files,metadata);Uri music=tree("card:Music"),album=tree("card:Music/Albums");
  r.add(music);JSONObject first=r.sync();ok(first.optString("type").equals("done"),first.toString());ok(first.getJSONArray("items").length()==3,"single folder recursion");ok(metadata.calls==3,"metadata reads first scan");ok(files.reads==3,"only authorized content");String stable=byName(first).get("one.flac").getString("id");
  r.add(album);int before=metadata.calls;JSONObject overlap=r.sync();ok(overlap.getJSONArray("items").length()==3,"overlap dedup by identity");ok(metadata.calls==before,"overlap reused metadata");ok(overlap.getInt("changed")==0,"incremental no reprocess");
  files.add("card:Music/new","new.flac","brand new file");JSONObject added=r.sync();ok(added.getJSONArray("items").length()==4,"new files added");ok(added.getInt("changed")==1,"one incremental addition");
  files.docs.get("card:Music/a").bytes="changed bytes".getBytes("UTF-8");files.docs.get("card:Music/a").modified=11;JSONObject changed=r.sync();ok(byName(changed).get("one.flac").getString("id").equals(stable),"modified file retains internal ID");ok(changed.getInt("changed")==1,"modified file reprocessed once");
  files.docs.remove("card:Music/b");JSONObject deleted=r.sync();ok(byName(deleted).get("two.mp3").getString("availability").equals("missing"),"deleted track retained unavailable");ok(NativeMusicFiles.records.size()==4,"no references erased");
  files.add("card:Music/dup","duplicate.flac","flac three");JSONObject duplicate=r.sync();Set<String> ids=new HashSet<>();JSONArray items=duplicate.getJSONArray("items");for(int i=0;i<items.length();i++)ids.add(items.getJSONObject(i).getString("id"));ok(items.length()==ids.size()&&items.length()==4,"full-content duplicate suppressed");
  NativeMusicFiles.grants.remove(music);JSONObject revoked=r.sync();ok(revoked.getJSONObject("status").getJSONArray("folders").toString().contains("permission"),"revoked grant visible");ok(byName(revoked).values().stream().anyMatch(v->v.optString("availability").equals("available")),"overlapping accessible folder retains its tracks");
  r.add(music);JSONObject restored=r.sync();ok(byName(restored).get("one.flac").getString("availability").equals("available"),"grant reauthorization recovers original IDs");
  r.config(true,false);String removeAlbum=r.id();r.engine.removeFolder(removeAlbum,album.toString());r.waitFor(removeAlbum);JSONObject noRecursion=r.sync();ok(byName(noRecursion).get("three.flac").optString("availability").equals("available"),"disabling recursion does not claim deleted files");
  r.config(true,true);files.blocked.add("card:Music/Albums");JSONObject partial=r.sync();ok(!byName(partial).get("three.flac").optString("availability").equals("missing"),"partial provider scan is not deletion evidence");files.blocked.clear();
  files.add("card:Music/corrupt","corrupt.flac","broken");JSONObject corrupt=r.sync();ok(corrupt.optInt("errors")>0,"corrupt file reported without crash");
  int originalSize=NativeMusicFiles.records.size();files.add("card:Music/cancel","cancel.flac","cancelled new");metadata.hook=()->r.engine.cancel();JSONObject cancelled=r.sync();metadata.hook=null;ok(cancelled.optString("type").equals("error"),"explicit cancellation");ok(NativeMusicFiles.records.size()==originalSize,"cancel never removes references");
  r.sync();before=metadata.calls;r.close();Run restarted=new Run(directory,files,metadata);JSONObject persisted=restarted.sync();ok(persisted.optString("type").equals("done"),"database reopened");ok(metadata.calls-before<=1,"persisted metadata reused across engine restart; corrupt file retried");ok(byName(persisted).get("one.flac").getString("id").equals(stable),"ID survives restart");
  String skip=restarted.id();restarted.engine.sync(skip,false,false);ok(restarted.waitFor(skip).optBoolean("skipped"),"minimum resume interval");
  files.docs.remove("card:Music/corrupt");for(int i=0;i<3000;i++)files.add("card:Music/bulk"+i,"bulk"+i+".flac","original bulk "+i);
  JSONObject bulk=restarted.sync();ok(bulk.getJSONArray("items").length()>=3000,"thousands in bounded batches");before=metadata.calls;int reads=files.reads;JSONObject reused=restarted.sync();ok(metadata.calls==before&&files.reads==reads,"thousands reused without rereading media");
  String remove=restarted.id();restarted.engine.removeFolder(remove,music.toString());restarted.waitFor(remove);JSONObject unmonitored=restarted.sync();ok(unmonitored.getJSONObject("status").getJSONArray("folders").length()==0,"remove folder");ok(NativeMusicFiles.records.size()>=3000,"remove folder preserves tracks");restarted.close();
  // Separate index: alias content must not collapse two subsequently different songs.
  Resolver aliasFiles=new Resolver();aliasFiles.dir("card:Aliases");aliasFiles.add("card:Aliases/a","a.flac","same");aliasFiles.add("card:Aliases/b","b.flac","same");
  Path aliasDir=directory.resolve("alias-test");Files.createDirectories(aliasDir);Run aliases=new Run(aliasDir,aliasFiles,new AndroidMusicDiscovery());
  aliases.add(tree("card:Aliases"));JSONObject same=aliases.sync();ok(same.getJSONArray("items").length()==1,"initial aliases merge");
  aliasFiles.docs.get("card:Aliases/b").bytes="different".getBytes("UTF-8");aliasFiles.docs.get("card:Aliases/b").modified=12;
  JSONObject diverged=aliases.sync();ok(diverged.getJSONArray("items").length()==2,"changed identical copy becomes its own document");aliases.close();
  System.out.println("Native LibraryEngine passed: actual SQLite, one/multiple/overlapping folders, FLAC/MP3 candidates, subfolders, original identity/content dedup, new/modified/missing/corrupt files, permission loss/recovery, incomplete/cancelled scans, removed roots, persistent index restart, interval, and 3000 unchanged files with zero media rereads. SAF grants and decoders use test doubles; physical Android/reboot not tested.");
 }
}
