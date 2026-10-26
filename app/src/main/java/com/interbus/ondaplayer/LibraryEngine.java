package com.interbus.ondaplayer;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import android.net.Uri;
import android.provider.DocumentsContract;
import org.json.*;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** User-authorized SAF directories only. Stores an index and references, never media bytes. */
final class LibraryEngine {
  interface Listener {void send(JSONObject message);}
  private final Context context;
  private final Listener listener;
  private final AndroidMusicDiscovery metadata;
  private final LibraryIoWorker worker=new LibraryIoWorker();
  private final AtomicBoolean cancelled=new AtomicBoolean(),busy=new AtomicBoolean();
  private final Index index;
  private final LibrarySyncCoordinator coordinator;
  private volatile boolean closed;
  private final SharedPreferences preferences;
  private long lastProgress,journalSent;
  private volatile android.os.CancellationSignal activeQuery;
  private int examined,reused,changed,errors;
  private static final String[] COLUMNS={DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME,DocumentsContract.Document.COLUMN_MIME_TYPE,DocumentsContract.Document.COLUMN_SIZE,DocumentsContract.Document.COLUMN_LAST_MODIFIED,DocumentsContract.Document.COLUMN_FLAGS};
  LibraryEngine(Context c,AndroidMusicDiscovery m,Listener l){context=c.getApplicationContext();metadata=m;listener=l;index=new Index(context);preferences=context.getSharedPreferences("onda_library_engine",Context.MODE_PRIVATE);coordinator=new LibrarySyncCoordinator(context,()->sync("catalog-auto",false,false));}
  private static final class Index extends SQLiteOpenHelper {
    Index(Context c){super(c,"onda-library-index.db",null,3);}
    @Override public void onCreate(SQLiteDatabase d){
      d.execSQL("CREATE TABLE folders(uri TEXT PRIMARY KEY,name TEXT NOT NULL,state TEXT NOT NULL DEFAULT 'pending',error TEXT NOT NULL DEFAULT '',last_scan INTEGER NOT NULL DEFAULT 0)");
      d.execSQL("CREATE TABLE documents(identity TEXT PRIMARY KEY,record TEXT NOT NULL,size INTEGER NOT NULL,modified INTEGER NOT NULL,version INTEGER NOT NULL DEFAULT 1)");
      d.execSQL("CREATE TABLE membership(folder TEXT NOT NULL,document TEXT NOT NULL,seen INTEGER NOT NULL,state TEXT NOT NULL,depth INTEGER NOT NULL DEFAULT 0,PRIMARY KEY(folder,document))");
      d.execSQL("CREATE INDEX member_document ON membership(document)");
      LibraryCatalogRepository.migrate(d);
    }
    @Override public void onUpgrade(SQLiteDatabase d,int old,int current){if(old<3)LibraryCatalogRepository.migrate(d);}
  }
  private void emit(String request,String type,Object... pairs){try{JSONObject o=new JSONObject().put("requestId",request).put("type",type);for(int i=0;i<pairs.length;i+=2)o.put((String)pairs[i],pairs[i+1]);listener.send(o);}catch(JSONException ignored){}}
  void error(String request,String message){emit(request,"error","message",message);}
  private void check()throws InterruptedIOException{if(cancelled.get()||Thread.currentThread().isInterrupted())throw new InterruptedIOException();}
  private static JSONObject json(String s){try{return new JSONObject(s);}catch(Exception e){return new JSONObject();}}
  private static String value(Cursor c,String column){int i=c.getColumnIndex(column);return i<0||c.isNull(i)?"":c.getString(i);}
  private static long number(Cursor c,String column){int i=c.getColumnIndex(column);return i<0||c.isNull(i)?0:c.getLong(i);}
  private void migrateFolders(SQLiteDatabase db){
    if(preferences.getBoolean("foldersMigrated",false))return;
    for(Uri tree:NativeMusicFiles.knownTrees(context))putFolder(db,tree,tree.getLastPathSegment());
    preferences.edit().putBoolean("foldersMigrated",true).commit();
  }
  private void putFolder(SQLiteDatabase db,Uri tree,String name){
    ContentValues v=new ContentValues();v.put("uri",tree.toString());v.put("name",name==null?"Pasta de músicas":name);db.insertWithOnConflict("folders",null,v,SQLiteDatabase.CONFLICT_IGNORE);
  }
  private JSONObject status(SQLiteDatabase db)throws JSONException{
    JSONArray folders=new JSONArray();Set<String> availableFolders=new HashSet<>();
    try(Cursor c=db.rawQuery("SELECT * FROM folders ORDER BY name COLLATE NOCASE",null)){while(c.moveToNext()){
      String uri=value(c,"uri"),state=value(c,"state"),error=value(c,"error");
      if(!NativeMusicFiles.hasTreePermission(context,Uri.parse(uri))){state="permission";error="Permissão de leitura revogada. Adicione esta pasta novamente.";}
      long count=0;try(Cursor n=db.rawQuery("SELECT COUNT(*) FROM membership WHERE folder=? AND state='available'",new String[]{uri})){if(n.moveToFirst())count=n.getLong(0);}
      if("available".equals(state))availableFolders.add(uri);
      folders.put(new JSONObject().put("uri",uri).put("name",value(c,"name")).put("state",state).put("error",error).put("count",count).put("lastScan",number(c,"last_scan")));
    }}
    Set<String> trackIds=new HashSet<>();try(Cursor n=db.rawQuery("SELECT d.record,m.folder FROM documents d JOIN membership m ON m.document=d.identity JOIN folders f ON f.uri=m.folder WHERE m.state='available' AND f.state='available'",null)){while(n.moveToNext())if(availableFolders.contains(n.getString(1)))trackIds.add(json(n.getString(0)).optString("id"));}try(Cursor c=db.rawQuery("SELECT record FROM catalog_published",null)){while(c.moveToNext()){JSONObject r=json(c.getString(0));if("available".equals(r.optString("availability")))trackIds.add(r.optString("id"));}}long count=trackIds.size();
    return new JSONObject().put("folders",folders).put("automatic",preferences.getBoolean("automatic",true)).put("recursive",preferences.getBoolean("recursive",true)).put("lastSync",preferences.getLong("lastSync",0)).put("lastAttempt",preferences.getLong("lastAttempt",0)).put("count",count).put("busy",busy.get()).put("interval",LibraryScanPolicy.RESUME_INTERVAL).put("diagnostics",LibraryDiagnostics.snapshot());
  }
  void status(String request){worker.execute(()->{try{SQLiteDatabase db=index.getWritableDatabase();migrateFolders(db);emit(request,"done","status",status(db));}catch(Exception e){error(request,"Não foi possível ler o índice da biblioteca.");}});}
  void configure(String request,boolean automatic,boolean recursive){worker.execute(()->{try{preferences.edit().putBoolean("automatic",automatic).putBoolean("recursive",recursive).commit();emit(request,"done","status",status(index.getWritableDatabase()));}catch(Exception e){error(request,"Não foi possível salvar as opções da biblioteca.");}});}
  void addFolder(String request,Uri tree){worker.execute(()->{try{
    SQLiteDatabase db=index.getWritableDatabase();migrateFolders(db);String name="Pasta de músicas";
    Uri root=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));
    try(Cursor c=context.getContentResolver().query(root,new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst())name=c.getString(0);}
    putFolder(db,tree,name);coordinator.refreshTrees(context);emit(request,"done","status",status(db));
  }catch(Exception e){error(request,"A pasta foi autorizada, mas não pôde ser lida. Confira o cartão ou selecione a pasta novamente.");}});}
  void removeFolder(String request,String uri){worker.execute(()->{try{
    SQLiteDatabase db=index.getWritableDatabase();db.delete("folders","uri=?",new String[]{uri});
    // Keep document links and grants: playlists and existing playback still use the originals.
    emit(request,"done","status",status(db));
  }catch(Exception e){error(request,"Não foi possível remover a pasta da sincronização.");}});}
  void cancel(){cancelled.set(true);android.os.CancellationSignal signal=activeQuery;if(signal!=null)signal.cancel();}
  void close(){closed=true;coordinator.close();cancel();worker.execute(()->index.close());worker.shutdown();}
  void setActive(boolean active){coordinator.setActive(active);if(!active)cancel();}
  void storageChanged(){coordinator.invalidate();}
  void configureDiscovery(boolean enabled){boolean previous=preferences.getBoolean("deviceAutomatic",false);preferences.edit().putBoolean("deviceAutomatic",enabled).apply();if(enabled&&!previous)coordinator.invalidate();}
  void ack(long start,long sequence){if(!closed)worker.execute(()->new LibraryCatalogRepository(context,index.getWritableDatabase()).ackRange(start,sequence));}
  private void replay(SQLiteDatabase db,String request)throws Exception{
    try(Cursor c=db.rawQuery("SELECT sequence,record FROM catalog_journal WHERE sequence>? ORDER BY sequence",new String[]{String.valueOf(journalSent)})){
      JSONArray batch=new JSONArray();List<JSONObject> references=new ArrayList<>();long sequence=0,start=0;
      while(c.moveToNext()){
        check();sequence=c.getLong(0);if(batch.length()==0)start=sequence;JSONObject r=json(c.getString(1));batch.put(r);references.add(r);
        if(batch.length()==50){if(!NativeMusicFiles.registerAll(context,references))throw new IOException();emit(request,"batch","items",batch,"sequence",sequence,"startSequence",start);journalSent=sequence;batch=new JSONArray();references=new ArrayList<>();}
      }
      if(batch.length()>0){if(!NativeMusicFiles.registerAll(context,references))throw new IOException();emit(request,"batch","items",batch,"sequence",sequence,"startSequence",start);journalSent=sequence;}
    }
  }
  void sync(String request,boolean force,boolean launch){
    if(closed)return;
    if(!busy.compareAndSet(false,true)){if("catalog-auto".equals(request))coordinator.invalidate();emit(request,"done","skipped",true);return;}
    cancelled.set(false);
    worker.execute(()->{SQLiteDatabase db=null;long started=LibraryDiagnostics.start();LibraryDiagnostics.Outcome outcome=LibraryDiagnostics.Outcome.OK;try{
      db=index.getWritableDatabase();migrateFolders(db);
      long now=System.currentTimeMillis();
      journalSent=0;replay(db,request);
      boolean dirty=coordinator.takeDirty();int mediaExamined=0;
      if(force||preferences.getBoolean("automatic",true)&&preferences.getBoolean("deviceAutomatic",false)){
        android.os.CancellationSignal signal=new android.os.CancellationSignal();activeQuery=signal;
        try{mediaExamined=new MediaStoreCatalogSource(context,db).sync(force,dirty,signal);}finally{activeQuery=null;}
        replay(db,request);
      }
      boolean safDirty=coordinator.takeSafDirty();
      if(!force&&!(safDirty&&preferences.getBoolean("automatic",true))&&!LibraryScanPolicy.due(preferences.getBoolean("automatic",true),now,preferences.getLong("lastAttempt",0),false)){emit(request,"done","skipped",mediaExamined==0,"status",status(db),"examined",mediaExamined);return;}
      long generation=Math.max(now,preferences.getLong("generation",0)+1);
      preferences.edit().putLong("lastAttempt",now).putLong("generation",generation).commit();examined=reused=changed=errors=0;lastProgress=0;
      List<String> folders=new ArrayList<>();try(Cursor c=db.rawQuery("SELECT uri FROM folders ORDER BY uri",null)){while(c.moveToNext())folders.add(c.getString(0));}
      Map<String,String> hashIds=new HashMap<>();Map<String,JSONObject> identityRecords=new HashMap<>();
      for(List<JSONObject> group:NativeMusicFiles.knownByHash(context).values())for(JSONObject r:group){hashIds.putIfAbsent(r.optString("contentHash"),r.optString("id"));String key=NativeMusicFiles.documentIdentity(r.optJSONObject("nativeSource"));if(key!=null)identityRecords.put(key,r);}
      // The native reference table may lag a previous interrupted scan; the index remains authoritative for its IDs.
      try(Cursor c=db.rawQuery("SELECT identity,record FROM documents",null)){while(c.moveToNext()){JSONObject r=json(c.getString(1));identityRecords.put(c.getString(0),r);hashIds.putIfAbsent(r.optString("contentHash"),r.optString("id"));}}
      for(String folder:folders){check();scanFolder(db,request,Uri.parse(folder),generation,hashIds,identityRecords);}
      check();publishRecords(db,request);if(force)new LibraryCatalogRepository(context,db).forceSnapshot();replay(db,request);check();
      enrichPending(db,request);
      preferences.edit().putLong("lastSync",System.currentTimeMillis()).commit();
      busy.set(false);emit(request,"done","status",status(db),"examined",examined+mediaExamined,"reused",reused,"changed",changed,"errors",errors);
    }catch(InterruptedIOException|android.os.OperationCanceledException e){outcome=LibraryDiagnostics.Outcome.CANCELLED;error(request,"Atualização interrompida. As músicas e os vínculos existentes foram mantidos.");}
    catch(Exception e){outcome=LibraryDiagnostics.failure(e);error(request,"Não foi possível concluir a atualização. Os arquivos originais e suas playlists foram mantidos.");}
    finally{busy.set(false);LibraryDiagnostics.finish(LibraryDiagnostics.Operation.SYNC,started,outcome);}});
  }
  private void progress(String request,String folder){long now=android.os.SystemClock.elapsedRealtime();if(now-lastProgress<120)return;lastProgress=now;emit(request,"progress","folder",folder,"processed",examined,"reused",reused,"changed",changed,"errors",errors);}
  private void folderState(SQLiteDatabase db,String folder,String state,String error,long time){ContentValues v=new ContentValues();v.put("state",state);v.put("error",error);if(time>0)v.put("last_scan",time);db.update("folders",v,"uri=?",new String[]{folder});}
  private void scanFolder(SQLiteDatabase db,String request,Uri tree,long generation,Map<String,String> hashIds,Map<String,JSONObject> identityRecords)throws Exception{
    String folder=tree.toString();int folderErrors=0;
    if(!NativeMusicFiles.hasTreePermission(context,tree)){errors++;folderState(db,folder,"permission","Permissão revogada. Adicione esta pasta novamente.",0);return;}
    String root=DocumentsContract.getTreeDocumentId(tree);Deque<String> pending=new ArrayDeque<>();Set<String> visited=new HashSet<>();Map<String,Integer> depths=new HashMap<>();depths.put(root,0);pending.add(root);
    boolean recursive=preferences.getBoolean("recursive",true);
    while(!pending.isEmpty()){
      check();String parent=pending.removeFirst();if(!visited.add(parent))continue;
      Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,parent);
      android.os.CancellationSignal signal=new android.os.CancellationSignal();activeQuery=signal;
      long queryStarted=LibraryDiagnostics.start();LibraryDiagnostics.Outcome queryOutcome=LibraryDiagnostics.Outcome.OK;
      try(Cursor c=context.getContentResolver().query(children,COLUMNS,null,null,null,signal)){
        if(c==null)throw new IOException();
        while(c.moveToNext()){
          check();String id=value(c,DocumentsContract.Document.COLUMN_DOCUMENT_ID),name=value(c,DocumentsContract.Document.COLUMN_DISPLAY_NAME),mime=value(c,DocumentsContract.Document.COLUMN_MIME_TYPE);
          if(id.isEmpty()||LibraryScanPolicy.unwanted(name))continue;
          Uri uri=DocumentsContract.buildDocumentUriUsingTree(tree,id);
          if(!NativeMusicFiles.belongsToTree(context,tree,uri))continue;
          if(DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)){if(recursive){pending.addLast(id);depths.put(id,depths.get(parent)+1);}continue;}
          if(!LibraryScanPolicy.audio(name,mime)||(number(c,DocumentsContract.Document.COLUMN_FLAGS)&DocumentsContract.Document.FLAG_VIRTUAL_DOCUMENT)!=0)continue;
          examined++;String key=LibraryScanPolicy.identity(tree.getAuthority(),id);long size=number(c,DocumentsContract.Document.COLUMN_SIZE),modified=number(c,DocumentsContract.Document.COLUMN_LAST_MODIFIED);
          JSONObject cached=null;long oldSize=0,oldModified=0;int version=0;
          try(Cursor old=db.rawQuery("SELECT record,size,modified,version FROM documents WHERE identity=?",new String[]{key})){if(old.moveToFirst()){cached=json(old.getString(0));oldSize=old.getLong(1);oldModified=old.getLong(2);version=old.getInt(3);}}
          try{
            JSONObject record;
            if(cached!=null&&LibraryScanPolicy.unchanged(size,modified,oldSize,oldModified,version)&&!cached.optBoolean("readError")){record=cached;reused++;}
            else{
              record=new JSONObject().put("fileName",name).put("fileSize",size).put("lastModified",modified).put("mime",mime).put("kind","audio");
              String hash=QuickImport.quickHash(uri.toString(),size,modified);String stable=cached!=null?cached.optString("id"):identityRecords.containsKey(key)?identityRecords.get(key).optString("id"):hashIds.get(hash);
              if(stable==null||stable.isEmpty())stable="library-"+digest(key.getBytes("UTF-8")).substring(0,32);
              record.put("id",stable).put("contentHash",hash);
              record.put("format",QuickImport.format(name,mime));
              if(cached!=null)for(String field:new String[]{"title","artist","album","duration"})if(cached.has(field))record.put(field,cached.get(field));
              if(record.optString("title").isEmpty())record.put("title",name.replaceFirst("\\.[^.]+$",""));
              if(record.optString("artist").isEmpty())record.put("artist","Artista desconhecido");
              if(!record.has("album"))record.put("album","");changed++;
            }
            JSONObject source=new JSONObject().put("provider","document-tree").put("uri",uri.toString()).put("treeUri",folder).put("documentId",id);
            record.put("nativeSource",source).put("sourceFolder",folder).put("sourceIdentity",key).put("availability","available").put("libraryManaged",true).put("storageVersion",3).put("scanVersion",1).put("fileName",name).put("fileSize",size).put("lastModified",modified).put("storageLabel","Pasta autorizada");
            LibraryCatalogRepository catalog=new LibraryCatalogRepository(context,db);
            String alias=catalog.alias(key),mapped=catalog.documentCanonical(uri);
            if(alias!=null)record.put("id",alias);else if(mapped!=null)record.put("id",mapped);
            catalog.bind(key,record.getString("id"));
            record.remove("readError");hashIds.putIfAbsent(record.optString("contentHash"),record.optString("id"));identityRecords.put(key,record);
            ContentValues d=new ContentValues();d.put("identity",key);d.put("record",record.toString());d.put("size",size);d.put("modified",modified);d.put("version",1);
            ContentValues member=new ContentValues();member.put("folder",folder);member.put("document",key);member.put("seen",generation);member.put("state","available");member.put("depth",depths.get(parent));
            db.beginTransaction();try{db.insertWithOnConflict("documents",null,d,SQLiteDatabase.CONFLICT_REPLACE);db.insertWithOnConflict("membership",null,member,SQLiteDatabase.CONFLICT_REPLACE);db.setTransactionSuccessful();}finally{db.endTransaction();}
          }catch(InterruptedIOException e){throw e;}catch(Exception e){
            errors++;ContentValues v=new ContentValues();v.put("seen",generation);v.put("state","unreadable");db.update("membership",v,"folder=? AND document=?",new String[]{folder,key});
            if(cached!=null){cached.put("readError",true);ContentValues r=new ContentValues();r.put("record",cached.toString());db.update("documents",r,"identity=?",new String[]{key});}
          }
          progress(request,folder);
        }
      }catch(InterruptedIOException|android.os.OperationCanceledException e){queryOutcome=LibraryDiagnostics.Outcome.CANCELLED;throw e;}catch(Exception e){queryOutcome=LibraryDiagnostics.failure(e);folderErrors++;errors++;}finally{activeQuery=null;LibraryDiagnostics.finish(LibraryDiagnostics.Operation.SAF_QUERY,queryStarted,queryOutcome);}
    }
    check();
    // Incomplete enumeration or cancellation never proves a file was deleted.
    if(LibraryScanPolicy.missingAllowed(true,cancelled.get(),folderErrors))db.execSQL("UPDATE membership SET state='missing' WHERE folder=? AND seen<>?"+(recursive?"":" AND depth=0"),new Object[]{folder,generation});
    folderState(db,folder,folderErrors==0?"available":"unavailable",folderErrors==0?"":"Pasta ou subpasta indisponível. Confira a permissão e o armazenamento.",folderErrors==0?System.currentTimeMillis():0);
  }
  private static String hex(byte[] bytes){StringBuilder s=new StringBuilder();for(byte b:bytes)s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();}
  private static String digest(byte[] bytes)throws Exception{return hex(MessageDigest.getInstance("SHA-256").digest(bytes));}
  private void enrichPending(SQLiteDatabase db,String request)throws Exception{
    List<String[]> pending=new ArrayList<>();
    try(Cursor c=db.rawQuery("SELECT d.identity,d.record FROM documents d WHERE EXISTS(SELECT 1 FROM membership m JOIN folders f ON f.uri=m.folder WHERE m.document=d.identity AND m.state='available' AND f.state='available')",null)){
      while(c.moveToNext()){JSONObject r=json(c.getString(1));if(!r.optBoolean("catalogMetadataAttempted"))pending.add(new String[]{c.getString(0),c.getString(1)});}
    }
    LibraryCatalogRepository catalog=new LibraryCatalogRepository(context,db);List<String> enriched=new ArrayList<>();
    for(String[] item:pending){
      check();JSONObject r=json(item[1]);Uri uri=NativeMusicFiles.checkedUri(context,r);if(uri==null)continue;
      metadata.readCatalogMetadata(r,uri);r.put("catalogMetadataAttempted",true);
      db.beginTransaction();try{
        ContentValues v=new ContentValues();v.put("record",r.toString());db.update("documents",v,"identity=?",new String[]{item[0]});
        catalog.put("saf",item[0],r);catalog.publishIds(Collections.singletonList(r.getString("id")));db.setTransactionSuccessful();
      }finally{db.endTransaction();}
      if(enriched.size()>=20){replay(db,request);enriched.clear();}enriched.add(r.getString("id"));
    }
    if(!enriched.isEmpty())replay(db,request);
  }
  private void publishRecords(SQLiteDatabase db,String request)throws Exception{
    Map<String,JSONObject> tracks=new LinkedHashMap<>();
    try(Cursor c=db.rawQuery("SELECT d.record,m.state,f.state FROM documents d JOIN membership m ON m.document=d.identity LEFT JOIN folders f ON f.uri=m.folder",null)){
      while(c.moveToNext()){
        check();JSONObject r=json(c.getString(0));String state=c.isNull(2)?c.getString(1):!"available".equals(c.getString(2))?c.getString(2):c.getString(1);
        boolean available="available".equals(state);
        r.put("availability",available?"available":state);
        JSONObject previous=tracks.get(r.optString("id"));
        if(previous!=null&&previous.optString("contentHash").startsWith("sha256:")&&r.optString("contentHash").startsWith("sha256:")&&!previous.optString("contentHash").equals(r.optString("contentHash"))){
          // Identical files may later become different music. Preserve the canonical
          // original's ID and give the other document its own stable identity.
          String key=r.optString("sourceIdentity"),id=r.optString("id");
          JSONObject canonical=NativeMusicFiles.record(context,id);
          boolean usePrevious=canonical==null||!key.equals(canonical.optString("sourceIdentity"));
          JSONObject split=usePrevious?r:previous;
          split.put("id","library-"+digest(split.optString("sourceIdentity").getBytes("UTF-8")).substring(0,32));
          if(id.equals(split.optString("id")))split.put("id","library-"+digest((split.optString("sourceIdentity")+":split").getBytes("UTF-8")).substring(0,32));
          ContentValues update=new ContentValues();update.put("record",split.toString());db.update("documents",update,"identity=?",new String[]{split.optString("sourceIdentity")});
          tracks.put(split.optString("id"),split);
          if(!usePrevious)tracks.put(id,r);
        }else if(previous==null||!"available".equals(previous.optString("availability")))tracks.put(r.optString("id"),r);
      }
    }
    LibraryCatalogRepository catalog=new LibraryCatalogRepository(context,db);
    db.beginTransaction();try{
      for(JSONObject r:tracks.values())catalog.put("saf",r.optString("sourceIdentity"),r);
      catalog.publish();db.setTransactionSuccessful();
    }finally{db.endTransaction();}
  }
}
