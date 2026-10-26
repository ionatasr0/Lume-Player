package com.interbus.ondaplayer;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import android.provider.*;
import org.json.*;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Read-only browser. MediaStore is an audio index, SAF is the authorized real directory tree. */
final class NativeExplorer {
  interface Listener { void send(JSONObject message); }
  private final Context context;
  interface MetadataReader {boolean read(JSONObject record,Uri uri);}
  private final MetadataReader metadata;
  private final Listener listener;
  private final ExecutorService worker=Executors.newSingleThreadExecutor();
  private final ExecutorService browser=Executors.newSingleThreadExecutor(),previewWorker=Executors.newSingleThreadExecutor();
  /** 1.0.3: detalhes (formato real, taxa, capa em alta) das músicas adicionadas pela leitura rápida. */
  private final ExecutorService details=Executors.newSingleThreadExecutor();
  private final ExplorerRepository repository;
  private final ConcurrentMap<String,Listing> listings=new ConcurrentHashMap<>();
  private final ThreadLocal<Listing> listing=new ThreadLocal<>();
  private final class Listing {
    final Semaphore slots=new Semaphore(2);final String request;final CancellationSignal signal=new CancellationSignal();final AtomicBoolean cancelled=new AtomicBoolean();JSONArray batch=new JSONArray();int sequence;
    Listing(String request){this.request=request;}
    void check()throws InterruptedIOException{if(cancelled.get()||Thread.currentThread().isInterrupted())throw new InterruptedIOException();}
    void add(JSONObject row)throws Exception{check();batch.put(row);if(batch.length()>=100||batch.toString().length()>131072){while(!slots.tryAcquire(100,TimeUnit.MILLISECONDS))check();check();emit(request,"batch","items",batch,"sequence",sequence++);batch=new JSONArray();}}
  }
  private void listed(JSONObject row)throws Exception{Listing l=listing.get();if(l!=null)l.add(row);}
  private void listingCheck()throws InterruptedIOException{Listing l=listing.get();if(l!=null)l.check();else if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();}
  void acknowledgeList(String request){Listing l=listings.get(request);if(l!=null&&l.slots.availablePermits()<2)l.slots.release();}
  void cancelList(String request){Listing l=listings.get(request);if(l!=null){l.cancelled.set(true);l.signal.cancel();}}
  void savedFolders(String request,String action,String json){browser.execute(()->{try{
    if("list".equals(action)){emit(request,"done","folders",repository.saved());return;}
    JSONObject item=new JSONObject(json),loc=item.getJSONObject("location");
    if(!"remove".equals(action)){if("tree".equals(loc.optString("kind")))treeUri(loc);else if("media".equals(loc.optString("kind"))){volume(loc);if(!safePath(loc.optString("path")))throw new SecurityException();}else throw new SecurityException();}
    emit(request,"done","folders",repository.change(action,item));
  }catch(Exception e){error(request,"Não foi possível salvar a pasta. Confira a autorização e tente novamente.");}});}

  private final AtomicBoolean importing=new AtomicBoolean(),cancelled=new AtomicBoolean();
  private volatile CancellationSignal activeQuery;
  private static final String[] DOCUMENT_COLUMNS={DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME,DocumentsContract.Document.COLUMN_MIME_TYPE,DocumentsContract.Document.COLUMN_SIZE,DocumentsContract.Document.COLUMN_LAST_MODIFIED,DocumentsContract.Document.COLUMN_FLAGS};
  NativeExplorer(Context c,AndroidMusicDiscovery m,Listener l){this(c,m::readLibraryMetadata,l);}
  NativeExplorer(Context c,MetadataReader m,Listener l){context=c.getApplicationContext();metadata=m;listener=l;repository=new ExplorerRepository(context);}
  private void emit(String request,String type,Object... fields){try{JSONObject o=new JSONObject().put("requestId",request).put("type",type);for(int i=0;i<fields.length;i+=2)o.put((String)fields[i],fields[i+1]);listener.send(o);}catch(JSONException ignored){}}
  void error(String request,String message){emit(request,"error","message",message);}
  void selectedTree(String request,Uri tree){worker.execute(()->{try{emit(request,"done","location",treeLocation(tree,DocumentsContract.getTreeDocumentId(tree)),"name",documentName(tree));}catch(Exception e){error(request,"Pasta indisponível. Selecione-a novamente.");}});}
  static JSONObject treeLocation(Uri tree,String id)throws JSONException{return new JSONObject().put("kind","tree").put("treeUri",tree.toString()).put("documentId",id);}
  static JSONObject mediaLocation(String volume,String path)throws JSONException{return new JSONObject().put("kind","media").put("volume",volume).put("path",path);}
  private static String str(Cursor c,String name){int i=c.getColumnIndex(name);return i<0||c.isNull(i)?"":c.getString(i);}
  /** MediaStore writes "<unknown>" for missing tags. */
  static String tag(String v){return v==null||v.trim().isEmpty()||"<unknown>".equals(v.trim())?"":v.trim();}
  private static long num(Cursor c,String name){int i=c.getColumnIndex(name);return i<0||c.isNull(i)?-1:c.getLong(i);}
  private void check()throws InterruptedIOException{if(cancelled.get()||Thread.currentThread().isInterrupted())throw new InterruptedIOException();}
  private Uri treeUri(JSONObject location){
    Uri tree=Uri.parse(location.optString("treeUri"));
    if(!NativeMusicFiles.validTree(tree)||!NativeMusicFiles.readableTrees(context).contains(tree))throw new SecurityException();
    Uri uri=DocumentsContract.buildDocumentUriUsingTree(tree,location.optString("documentId"));
    if(!NativeMusicFiles.belongsToTree(context,tree,uri))throw new SecurityException();return uri;
  }
  private String volume(JSONObject location){String volume=location.optString("volume");if(!NativeMusicFiles.permitted(context)||!MusicStorage.volumes(context).contains(volume))throw new SecurityException();return volume;}
  static boolean safePath(String path){return path!=null&&!path.startsWith("/")&&!path.contains("\0")&&!Arrays.asList(path.split("/")).contains("..")&&!Arrays.asList(path.split("/")).contains(".");}
  private String legacyRoot(JSONObject location){
    String root=location.optString("legacyRoot",MusicStorage.roots(context).get(0));
    if(!MusicStorage.roots(context).contains(root))throw new SecurityException();return root;
  }
  private static JSONObject mediaChild(JSONObject parent,String path)throws JSONException{
    JSONObject child=mediaLocation(parent.getString("volume"),path);
    if(parent.has("legacyRoot"))child.put("legacyRoot",parent.getString("legacyRoot"));return child;
  }
  private String documentName(Uri tree)throws Exception{
    Uri root=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));
    try(Cursor c=context.getContentResolver().query(root,DOCUMENT_COLUMNS,null,null,null)){if(c==null||!c.moveToFirst())throw new FileNotFoundException();return str(c,DocumentsContract.Document.COLUMN_DISPLAY_NAME);}
  }
  void roots(String request){browser.execute(()->{try{
    JSONArray roots=new JSONArray(),folders=new JSONArray();
    if(NativeMusicFiles.permitted(context))for(String v:MusicStorage.volumes(context)){
      // A concrete collection must be queryable; absent/inaccessible volumes are not advertised.
      Uri collection=Build.VERSION.SDK_INT>=29?MediaStore.Audio.Media.getContentUri(v):MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
      try(Cursor c=context.getContentResolver().query(collection,new String[]{MediaStore.MediaColumns._ID},null,null,null)){
        if(c!=null){
          if(Build.VERSION.SDK_INT<29){
            for(String root:MusicStorage.roots(context)){
              roots.put(new JSONObject().put("name",root.equals(MusicStorage.roots(context).get(0))?"Armazenamento interno":"Cartão SD · "+new File(root).getName()).put("location",mediaLocation(v,"").put("legacyRoot",root)));
            }
          }else roots.put(new JSONObject().put("name",MediaStore.VOLUME_EXTERNAL_PRIMARY.equals(v)?"Armazenamento interno":"Cartão SD · "+v).put("location",mediaLocation(v,"")));
        }
      }catch(RuntimeException ignored){}
    }
    for(Uri tree:NativeMusicFiles.knownTrees(context)){
      String name=tree.getLastPathSegment(),problem="";
      try{if(!NativeMusicFiles.hasTreePermission(context,tree))throw new SecurityException();name=documentName(tree);}catch(Exception e){problem="Pasta indisponível ou permissão revogada. Selecione novamente.";}
      folders.put(new JSONObject().put("name",name).put("location",treeLocation(tree,DocumentsContract.getTreeDocumentId(tree))).put("error",problem));
    }
    emit(request,"done","roots",roots,"folders",folders,"permitted",NativeMusicFiles.permitted(context));
  }catch(Exception e){error(request,"Não foi possível consultar o armazenamento. Escolha uma pasta pelo Android.");}});}
  /**
   * Plays device songs without adding them to the library: each validated location is registered
   * like "Abrir com Onda" (ExternalOpen, process lifetime only). Nothing is copied or persisted.
   */
  void preview(String request,String json){preview(request,json,"");}
  void preview(String request,String json,String token){ExplorerPlaybackTrace.mark(token,"previewQueued");previewWorker.execute(()->{ExplorerPlaybackTrace.mark(token,"previewStart");try{
    JSONArray nodes=new JSONArray(json),ids=new JSONArray();
    for(int i=0;i<nodes.length()&&i<2000;i++){
      String id=null;
      try{JSONObject record=file(nodes.getJSONObject(i).getJSONObject("location"));
        if(record!=null){JSONObject source=record.getJSONObject("nativeSource");id=ExternalOpen.register(Uri.parse(source.getString("uri")),record.optString("mime"),record.optString("fileName"),record.optLong("fileSize",-1),record);}
      }catch(Exception ignored){}
      ids.put(id==null?JSONObject.NULL:id);
    }
    ExplorerPlaybackTrace.mark(token,"previewReady");emit(request,"done","ids",ids);
  }catch(Exception e){ExplorerPlaybackTrace.mark(token,"error");error(request,"Não foi possível tocar estas músicas agora.");}});}
  void list(String request,String json){
    Listing job=new Listing(request);listings.put(request,job);
    browser.execute(()->{listing.set(job);try{
      JSONObject location=new JSONObject(json);job.check();
      if("tree".equals(location.optString("kind")))treeUri(location);else if("media".equals(location.optString("kind"))){volume(location);if(!safePath(location.optString("path")))throw new SecurityException();}else throw new SecurityException();
      JSONArray items=location.optBoolean("_refresh")?null:repository.cached(location);boolean cached=items!=null;
      if(cached){for(int i=0;i<items.length();i++)job.add(items.getJSONObject(i));}else{items=children(location);job.check();try{repository.cache(location,items);}catch(Exception ignored){}}
      job.check();emit(request,"done","items",job.batch,"sequence",job.sequence,"complete",true,"cached",cached,"location",location);
    }catch(InterruptedIOException|OperationCanceledException e){emit(request,"done","items",new JSONArray(),"complete",false,"cancelled",true);}
    catch(SecurityException e){error(request,"Acesso perdido. Autorize a leitura de áudio ou selecione a pasta novamente.");}
    catch(Exception e){error(request,"Não foi possível abrir esta pasta. Ela pode ter sido movida ou o cartão foi removido.");}
    finally{listing.remove();listings.remove(request);}});
  }
  private JSONArray children(JSONObject location)throws Exception{
    if("tree".equals(location.optString("kind")))return treeChildren(location);
    if("media".equals(location.optString("kind")))return mediaChildren(location);
    throw new SecurityException();
  }
  private JSONArray treeChildren(JSONObject location)throws Exception{
    Uri parent=treeUri(location),tree=Uri.parse(location.getString("treeUri"));JSONArray result=new JSONArray();
    Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,DocumentsContract.getDocumentId(parent));
    Listing l=listing.get();CancellationSignal signal=l!=null?l.signal:new CancellationSignal();if(l==null)activeQuery=signal;
    try(Cursor c=context.getContentResolver().query(children,DOCUMENT_COLUMNS,null,null,null,signal)){
      if(c==null)throw new IOException();
      while(c.moveToNext()){
        listingCheck();
        String id=str(c,DocumentsContract.Document.COLUMN_DOCUMENT_ID),name=str(c,DocumentsContract.Document.COLUMN_DISPLAY_NAME),mime=str(c,DocumentsContract.Document.COLUMN_MIME_TYPE);
        Uri uri=DocumentsContract.buildDocumentUriUsingTree(tree,id);if(!NativeMusicFiles.belongsToTree(context,tree,uri))continue;
        long flags=num(c,DocumentsContract.Document.COLUMN_FLAGS);
        boolean dir=DocumentsContract.Document.MIME_TYPE_DIR.equals(mime),virtual=(flags&DocumentsContract.Document.FLAG_VIRTUAL_DOCUMENT)!=0;
        JSONObject entry=new JSONObject().put("name",name).put("directory",dir).put("mime",mime).put("size",num(c,DocumentsContract.Document.COLUMN_SIZE)).put("modified",num(c,DocumentsContract.Document.COLUMN_LAST_MODIFIED)).put("audio",!virtual&&LibraryScanPolicy.audio(name,mime)).put("uri",uri.toString()).put("location",treeLocation(tree,id));result.put(entry);listed(entry);
      }
    }finally{if(l==null)activeQuery=null;}
    return result;
  }
  @SuppressWarnings("deprecation") private JSONArray mediaChildren(JSONObject location)throws Exception{
    String v=volume(location),prefix=location.optString("path");if(!safePath(prefix)||!prefix.isEmpty()&&!prefix.endsWith("/"))throw new SecurityException();
    boolean modern=Build.VERSION.SDK_INT>=29;String pathColumn=modern?MediaStore.MediaColumns.RELATIVE_PATH:MediaStore.MediaColumns.DATA;
    Uri collection=modern?MediaStore.Audio.Media.getContentUri(v):MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
    String[] columns={MediaStore.MediaColumns._ID,MediaStore.MediaColumns.DISPLAY_NAME,MediaStore.MediaColumns.MIME_TYPE,pathColumn,MediaStore.MediaColumns.SIZE,MediaStore.MediaColumns.DATE_MODIFIED,MediaStore.Audio.AudioColumns.TITLE,MediaStore.Audio.AudioColumns.ARTIST,MediaStore.Audio.AudioColumns.ALBUM,MediaStore.Audio.AudioColumns.DURATION};
    // "all": every song under the prefix as one flat list (Pastas › No aparelho › Todas as músicas).
    boolean all=location.optBoolean("all");
    String selection=modern?MediaStore.MediaColumns.IS_PENDING+"=0":null;List<String> selectionArgs=new ArrayList<>();
    if(Build.VERSION.SDK_INT>=30)selection+=" AND "+MediaStore.MediaColumns.IS_TRASHED+"=0";
    if(modern&&!prefix.isEmpty()){
      selection+=" AND "+pathColumn+" LIKE ? ESCAPE '\\'";
      selectionArgs.add(prefix.replace("\\","\\\\").replace("%","\\%").replace("_","\\_")+"%");
    }

    Map<String,JSONObject> dirs=new LinkedHashMap<>();JSONArray files=new JSONArray();Listing l=listing.get();CancellationSignal signal=l!=null?l.signal:new CancellationSignal();if(l==null)activeQuery=signal;
    try(Cursor c=context.getContentResolver().query(collection,columns,selection,selectionArgs.isEmpty()?null:selectionArgs.toArray(new String[0]),null,signal)){
      if(c==null)throw new IOException();
      while(c.moveToNext()){
        listingCheck();
        String path=str(c,pathColumn),name=str(c,MediaStore.MediaColumns.DISPLAY_NAME);
        if(!modern&&!path.startsWith(legacyRoot(location)+"/"))continue;
        if(!modern){String rel=MusicScanPolicy.relativePath(path,MusicStorage.roots(context),true);if(rel==null)continue;int at=rel.lastIndexOf('/');path=at<0?"":rel.substring(0,at+1);}
        if(!safePath(path)||!path.startsWith(prefix)||!MusicScanPolicy.devicePath(path+name))continue;
        String tail=path.substring(prefix.length());
        if(!all&&!tail.isEmpty()){
          String part=tail.split("/")[0];if(!part.isEmpty()&&!dirs.containsKey(part)){JSONObject dir=new JSONObject().put("name",part).put("directory",true).put("size",-1).put("modified",-1).put("location",mediaChild(location,prefix+part+"/"));dirs.put(part,dir);listed(dir);}
        }else{
          long id=num(c,MediaStore.MediaColumns._ID);Uri uri=ContentUris.withAppendedId(collection,id);
          JSONObject fileLoc=mediaChild(location,path).put("id",id);
          JSONObject entry=new JSONObject().put("name",name).put("directory",false).put("audio",true).put("mime",str(c,MediaStore.MediaColumns.MIME_TYPE)).put("size",num(c,MediaStore.MediaColumns.SIZE)).put("modified",num(c,MediaStore.MediaColumns.DATE_MODIFIED)*1000).put("uri",uri.toString()).put("location",fileLoc).put("folder",path)
            .put("title",tag(str(c,MediaStore.Audio.AudioColumns.TITLE))).put("artist",tag(str(c,MediaStore.Audio.AudioColumns.ARTIST))).put("album",tag(str(c,MediaStore.Audio.AudioColumns.ALBUM))).put("duration",Math.max(0,num(c,MediaStore.Audio.AudioColumns.DURATION))/1000.0);files.put(entry);listed(entry);
        }
      }
    }finally{if(l==null)activeQuery=null;}
    JSONArray result=new JSONArray();for(JSONObject dir:dirs.values())result.put(dir);for(int i=0;i<files.length();i++)result.put(files.get(i));return result;
  }
  /** Resolve selected nodes afresh; never trust JS names, sizes, MIME types or arbitrary URIs. */
  private JSONObject file(JSONObject location)throws Exception{
    if("tree".equals(location.optString("kind"))){
      Uri uri=treeUri(location),tree=Uri.parse(location.getString("treeUri"));
      try(Cursor c=context.getContentResolver().query(uri,DOCUMENT_COLUMNS,null,null,null)){
        if(c==null||!c.moveToFirst())throw new FileNotFoundException();String mime=str(c,DocumentsContract.Document.COLUMN_MIME_TYPE),name=str(c,DocumentsContract.Document.COLUMN_DISPLAY_NAME);
        if(DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)||!LibraryScanPolicy.audio(name,mime)||(num(c,DocumentsContract.Document.COLUMN_FLAGS)&DocumentsContract.Document.FLAG_VIRTUAL_DOCUMENT)!=0)return null;
        return new JSONObject().put("fileName",name).put("fileSize",num(c,DocumentsContract.Document.COLUMN_SIZE)).put("lastModified",num(c,DocumentsContract.Document.COLUMN_LAST_MODIFIED)).put("mime",mime).put("kind","audio").put("storageLabel","Pasta autorizada").put("nativeSource",new JSONObject().put("provider","document-tree").put("uri",uri.toString()).put("treeUri",tree.toString()).put("documentId",location.getString("documentId")));
      }
    }
    String v=volume(location);long id=location.optLong("id",-1);if(id<0)throw new SecurityException();
    Uri uri=ContentUris.withAppendedId(Build.VERSION.SDK_INT>=29?MediaStore.Audio.Media.getContentUri(v):MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,id);
    String pc=Build.VERSION.SDK_INT>=29?MediaStore.MediaColumns.RELATIVE_PATH:MediaStore.MediaColumns.DATA;
    try(Cursor c=context.getContentResolver().query(uri,new String[]{MediaStore.MediaColumns.DISPLAY_NAME,MediaStore.MediaColumns.MIME_TYPE,pc,MediaStore.MediaColumns.SIZE,MediaStore.MediaColumns.DATE_MODIFIED},null,null,null)){
      if(c==null||!c.moveToFirst())throw new FileNotFoundException();String path=str(c,pc),name=str(c,MediaStore.MediaColumns.DISPLAY_NAME);
      if(Build.VERSION.SDK_INT<29){if(!path.startsWith(legacyRoot(location)+"/"))throw new SecurityException();String rel=MusicScanPolicy.relativePath(path,MusicStorage.roots(context),true);if(rel==null)throw new SecurityException();int at=rel.lastIndexOf('/');path=at<0?"":rel.substring(0,at+1);}
      if(!MusicScanPolicy.devicePath(path+name))throw new SecurityException();
      return new JSONObject().put("fileName",name).put("fileSize",num(c,MediaStore.MediaColumns.SIZE)).put("lastModified",num(c,MediaStore.MediaColumns.DATE_MODIFIED)*1000).put("mime",str(c,MediaStore.MediaColumns.MIME_TYPE)).put("path",path+name).put("kind","audio").put("storageLabel","Arquivo indexado pelo Android").put("nativeSource",new JSONObject().put("provider","mediastore").put("uri",uri.toString()).put("volume",v).put("relativePath",path).put("mediaStoreVersion",NativeMusicFiles.storeVersion(context,v)));
    }
  }
  void importNodes(String request,String json,boolean recursive,boolean flac){
    if(!importing.compareAndSet(false,true)){error(request,"Aguarde a importação atual terminar.");return;}cancelled.set(false);
    worker.execute(()->{int processed=0,errors=0,skipped=0;String lastError="";JSONArray batch=new JSONArray();try{
      JSONArray nodes=new JSONArray(json);Deque<JSONObject> pending=new ArrayDeque<>();for(int i=0;i<nodes.length();i++)pending.add(nodes.getJSONObject(i));
      Set<String> visited=new HashSet<>(),hashes=new HashSet<>();Map<String,JSONObject> knownHash=new HashMap<>(),knownUri=new HashMap<>(),knownDocument=new HashMap<>();
      for(List<JSONObject> records:NativeMusicFiles.knownByHash(context).values())for(JSONObject r:records){knownHash.putIfAbsent(r.optString("contentHash"),r);JSONObject s=r.optJSONObject("nativeSource");if(s!=null){knownUri.put(s.optString("uri"),r);String identity=NativeMusicFiles.documentIdentity(s);if(identity!=null)knownDocument.put(identity,r);}}
      while(!pending.isEmpty()){
        check();JSONObject node=pending.removeFirst(),loc=node.getJSONObject("location");String key=loc.toString();if(!visited.add(key))continue;
        if(node.optBoolean("directory")){
          try{JSONArray entries=children(loc);for(int i=0;i<entries.length();i++){check();JSONObject e=entries.getJSONObject(i);if(e.optBoolean("directory")){if(recursive)pending.addLast(e);}else if(e.optBoolean("audio"))pending.addLast(e);}}catch(InterruptedIOException e){throw e;}catch(Exception e){errors++;lastError=LibraryDiagnostics.publicError(e);LibraryDiagnostics.finish(LibraryDiagnostics.Operation.EXPLORER_IMPORT,LibraryDiagnostics.start(),LibraryDiagnostics.failure(e));}
        }else{
          processed++;emit(request,"progress","processed",processed,"errors",errors,"file",node.optString("name"));
          try{
            JSONObject record=file(loc);if(record==null){skipped++;continue;}Uri uri=Uri.parse(record.getJSONObject("nativeSource").getString("uri"));
            MessageDigest digest=MessageDigest.getInstance("SHA-256");byte[] buffer=new byte[65536];try(InputStream in=context.getContentResolver().openInputStream(uri)){if(in==null)throw new IOException();int n;while((n=in.read(buffer))!=-1){check();digest.update(buffer,0,n);}}
            String hash="sha256:"+hex(digest.digest());if(!hashes.add(hash)){skipped++;continue;}
            JSONObject old=knownUri.get(uri.toString());String identity=NativeMusicFiles.documentIdentity(record.optJSONObject("nativeSource"));if(old==null&&identity!=null)old=knownDocument.get(identity);if(old==null)old=knownHash.get(hash);
            String id=old!=null?old.optString("id"):"explorer-"+hex(MessageDigest.getInstance("SHA-256").digest(uri.toString().getBytes("UTF-8"))).substring(0,32);
            record.put("id",id).put("contentHash",hash);
            if(!metadata.read(record,uri))throw new IOException();
            if(flac&&!"FLAC".equals(record.optString("format"))){skipped++;continue;}
            if(record.optString("title").isEmpty())record.put("title",record.optString("fileName").replaceFirst("\\.[^.]+$",""));
            if(record.optString("artist").isEmpty())record.put("artist","Artista desconhecido");
            record.put("availability","available").put("storageVersion",3);
            check();if(NativeMusicFiles.checkedUri(context,record)==null)throw new IOException("Source validation failed");if(!NativeMusicFiles.register(context,record))throw new IOException("Reference persistence failed");batch.put(record);
            // Batches are committed independently. Cancel keeps finished batches and all originals intact.
            if(batch.length()>=20){emit(request,"batch","items",batch);batch=new JSONArray();}
          }catch(InterruptedIOException e){throw e;}catch(Exception e){errors++;lastError=LibraryDiagnostics.publicError(e);LibraryDiagnostics.finish(LibraryDiagnostics.Operation.EXPLORER_IMPORT,LibraryDiagnostics.start(),LibraryDiagnostics.failure(e));}
        }
      }
      check();if(batch.length()>0)emit(request,"batch","items",batch);importing.set(false);emit(request,"done","processed",processed,"errors",errors,"skipped",skipped,"cancelled",false,"lastError",lastError);
    }catch(InterruptedIOException|OperationCanceledException e){importing.set(false);emit(request,"done","processed",processed,"errors",errors,"skipped",skipped,"cancelled",true,"lastError",lastError);}catch(Exception e){importing.set(false);error(request,"Importação interrompida. Os lotes já adicionados foram mantidos; nenhum original foi alterado.");}});
  }
  /**
   * 1.0.3 — estrela na pasta: adiciona as músicas com o que o índice do Android já informa, sem ler o
   * arquivo inteiro (SHA-256) nem abrir o decodificador de cada uma. Grava as referências em lote.
   * Formato real, taxa de amostragem, tags completas e capa em alta chegam depois por "details".
   */
  void addQuick(String request,String json,boolean recursive,boolean flac){
    if(!importing.compareAndSet(false,true)){error(request,"Aguarde a importação atual terminar.");return;}cancelled.set(false);
    worker.execute(()->{int processed=0,errors=0,skipped=0;String lastError="";JSONArray batch=new JSONArray();List<JSONObject> pendingRefs=new ArrayList<>();List<String> added=new ArrayList<>();try{
      JSONArray nodes=new JSONArray(json);Deque<JSONObject> pending=new ArrayDeque<>();for(int i=0;i<nodes.length();i++)pending.add(nodes.getJSONObject(i));
      Set<String> visited=new HashSet<>(),uris=new HashSet<>(),trusted=new HashSet<>();Map<String,JSONObject> knownUri=new HashMap<>(),knownDocument=new HashMap<>();
      for(List<JSONObject> records:NativeMusicFiles.knownByHash(context).values())for(JSONObject r:records){JSONObject s=r.optJSONObject("nativeSource");if(s!=null){knownUri.put(s.optString("uri"),r);String identity=NativeMusicFiles.documentIdentity(s);if(identity!=null)knownDocument.put(identity,r);}}
      while(!pending.isEmpty()){
        check();JSONObject node=pending.removeFirst(),loc=node.getJSONObject("location");String key=loc.toString();if(!visited.add(key))continue;
        if(node.optBoolean("directory")){
          // Linhas vindas da leitura nativa desta tarefa: as tags do índice podem ser usadas direto.
          try{JSONArray entries=children(loc);for(int i=0;i<entries.length();i++){check();JSONObject e=entries.getJSONObject(i);if(e.optBoolean("directory")){if(recursive)pending.addLast(e);}else if(e.optBoolean("audio")){trusted.add(e.getJSONObject("location").toString());pending.addLast(e);}}}catch(InterruptedIOException e){throw e;}catch(Exception e){errors++;lastError=LibraryDiagnostics.publicError(e);LibraryDiagnostics.finish(LibraryDiagnostics.Operation.EXPLORER_IMPORT,LibraryDiagnostics.start(),LibraryDiagnostics.failure(e));}
          continue;
        }
        processed++;if(processed%25==1)emit(request,"progress","processed",processed,"errors",errors,"file",node.optString("name"));
        try{
          JSONObject record=file(loc);if(record==null){skipped++;continue;}
          JSONObject source=record.getJSONObject("nativeSource");String uriText=source.getString("uri");if(!uris.add(uriText)){skipped++;continue;}
          if(!QuickImport.acceptsFlacFilter(flac,record.optString("fileName"),record.optString("mime"))){skipped++;continue;}
          JSONObject tags=trusted.contains(key)?node:"media".equals(loc.optString("kind"))?mediaTags(Uri.parse(uriText)):new JSONObject();
          JSONObject old=knownUri.get(uriText);String identity=NativeMusicFiles.documentIdentity(source);if(old==null&&identity!=null)old=knownDocument.get(identity);
          String id=old!=null?old.optString("id"):"explorer-"+hex(MessageDigest.getInstance("SHA-256").digest(uriText.getBytes("UTF-8"))).substring(0,32);
          // A referência que já existe mantém a identidade (playlists, favoritos e estatísticas continuam ligados).
          String hash=old!=null&&!old.optString("contentHash").isEmpty()?old.optString("contentHash"):QuickImport.quickHash(uriText,record.optLong("fileSize",-1),record.optLong("lastModified",-1));
          record.put("id",id).put("contentHash",hash).put("format",QuickImport.format(record.optString("fileName"),record.optString("mime")))
            .put("title",QuickImport.title(tags.optString("title"),record.optString("fileName"))).put("artist",QuickImport.artist(tags.optString("artist")))
            .put("availability","available").put("storageVersion",3).put("quickImport",true);
          if(!tags.optString("album").isEmpty())record.put("album",tags.optString("album"));
          if(tags.optDouble("duration",0)>0)record.put("duration",tags.optDouble("duration"));
          if(tags.optInt("trackNumber",0)>0)record.put("trackNumber",tags.optInt("trackNumber"));
          // A capa sai da miniatura do Android na primeira vez que a biblioteca pedir (rota native-art).
          record.put("nativeArtwork",true);
          if(NativeMusicFiles.checkedUri(context,record)==null)throw new IOException("Source validation failed");
          pendingRefs.add(record);batch.put(record);added.add(id);
          if(batch.length()>=QuickImport.BATCH){if(!NativeMusicFiles.registerAll(context,pendingRefs))throw new IOException("Reference persistence failed");pendingRefs.clear();emit(request,"batch","items",batch);batch=new JSONArray();}
        }catch(InterruptedIOException e){throw e;}catch(Exception e){errors++;lastError=LibraryDiagnostics.publicError(e);LibraryDiagnostics.finish(LibraryDiagnostics.Operation.EXPLORER_IMPORT,LibraryDiagnostics.start(),LibraryDiagnostics.failure(e));}
      }
      check();
      if(batch.length()>0){if(!NativeMusicFiles.registerAll(context,pendingRefs))throw new IOException("Reference persistence failed");emit(request,"batch","items",batch);}
      importing.set(false);emit(request,"done","processed",processed,"errors",errors,"skipped",skipped,"cancelled",false,"lastError",lastError,"details",added.size());
    }catch(InterruptedIOException|OperationCanceledException e){
      if(batch.length()>0&&NativeMusicFiles.registerAll(context,pendingRefs))emit(request,"batch","items",batch);
      importing.set(false);emit(request,"done","processed",processed,"errors",errors,"skipped",skipped,"cancelled",true,"lastError",lastError,"details",added.size());
    }catch(Exception e){importing.set(false);error(request,"Não foi possível adicionar a pasta agora. Os lotes concluídos foram mantidos.");}
    finally{if(!added.isEmpty())completeDetails(added);}
    });
  }
  /** Tags do índice para um arquivo que a interface enviou (não confiamos em nomes vindos do JS). */
  private JSONObject mediaTags(Uri uri){
    JSONObject tags=new JSONObject();
    try(Cursor c=context.getContentResolver().query(uri,new String[]{MediaStore.Audio.AudioColumns.TITLE,MediaStore.Audio.AudioColumns.ARTIST,MediaStore.Audio.AudioColumns.ALBUM,MediaStore.Audio.AudioColumns.DURATION,MediaStore.Audio.AudioColumns.TRACK},null,null,null)){
      if(c!=null&&c.moveToFirst()){tags.put("title",tag(str(c,MediaStore.Audio.AudioColumns.TITLE))).put("artist",tag(str(c,MediaStore.Audio.AudioColumns.ARTIST))).put("album",tag(str(c,MediaStore.Audio.AudioColumns.ALBUM))).put("duration",Math.max(0,num(c,MediaStore.Audio.AudioColumns.DURATION))/1000.0);long track=num(c,MediaStore.Audio.AudioColumns.TRACK);if(track>0)tags.put("trackNumber",(int)(track%1000));}
    }catch(Exception ignored){}
    return tags;
  }
  /**
   * Segundo plano, uma música por vez: lê formato real, tags e capa como a importação completa e
   * manda as mudanças em lotes ("details"). A identidade (id e contentHash) não muda.
   */
  private void completeDetails(List<String> ids){details.execute(()->{
    JSONArray batch=new JSONArray();int done=0;
    for(String id:ids){
      if(Thread.currentThread().isInterrupted())return;
      try{
        JSONObject record=NativeMusicFiles.record(context,id);if(record==null||!record.optBoolean("quickImport"))continue;
        Uri uri=NativeMusicFiles.checkedUri(context,record);if(uri==null)continue;
        JSONObject full=new JSONObject(record.toString());full.remove("format");full.remove("mime");
        if(!metadata.read(full,uri))continue;
        full.put("id",id).put("contentHash",record.optString("contentHash")).put("nativeSource",record.getJSONObject("nativeSource")).put("quickImport",false);
        if(full.optString("title").isEmpty())full.put("title",record.optString("title"));
        if(full.optString("artist").isEmpty())full.put("artist",record.optString("artist"));
        if(!MainActivity.artFile(context,id).isFile())full.remove("nativeArtwork");
        if(!NativeMusicFiles.register(context,full))continue;
        batch.put(full);done++;
        if(batch.length()>=20){emit("explorer-details","details","items",batch);batch=new JSONArray();}
      }catch(Exception ignored){}
    }
    if(batch.length()>0)emit("explorer-details","details","items",batch);
    emit("explorer-details","details-done","completed",done);
  });}
  static String hex(byte[] bytes){StringBuilder s=new StringBuilder();for(byte b:bytes)s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();}
  void validate(String request,String json){worker.execute(()->{try{JSONArray ids=new JSONArray(json),result=new JSONArray();for(int i=0;i<ids.length();i++){String id=ids.optString(i);if(!MainActivity.validId(id))continue;JSONObject r=NativeMusicFiles.record(context,id);if(r==null||!r.has("nativeSource"))continue;result.put(new JSONObject().put("id",id).put("uri",r.getJSONObject("nativeSource").optString("uri")).put("contentHash",r.optString("contentHash")).put("availability",(NativeMusicFiles.checkedUri(context,r)!=null||OndaVault.has(context,id)||NativeMusicFiles.legacyFallback(context,id))?"available":"unavailable"));}emit(request,"done","items",result);}catch(Exception e){error(request,"Não foi possível conferir os arquivos. Tente atualizar novamente.");}});}
  void cancel(){cancelled.set(true);CancellationSignal s=activeQuery;if(s!=null)s.cancel();}
  void close(){cancel();for(String id:listings.keySet())cancelList(id);worker.shutdownNow();browser.shutdownNow();previewWorker.shutdownNow();details.shutdownNow();new Thread(()->{try{worker.awaitTermination(30,TimeUnit.SECONDS);browser.awaitTermination(30,TimeUnit.SECONDS);previewWorker.awaitTermination(30,TimeUnit.SECONDS);if(worker.isTerminated()&&browser.isTerminated()&&previewWorker.isTerminated())repository.close();}catch(InterruptedException e){Thread.currentThread().interrupt();}},"onda-explorer-close").start();}
}

