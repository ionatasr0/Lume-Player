package com.interbus.ondaplayer;

import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.provider.DocumentsContract;
import android.util.Size;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.*;

/** MediaStore discovery runs off the UI and JavaScript bridge threads. */
final class AndroidMusicDiscovery {
  interface Listener {void send(JSONObject message);}
  private final Context context;
  private final Listener listener;
  private final ExecutorService worker=Executors.newSingleThreadExecutor();
  private final Map<String,AtomicBoolean> jobs=new ConcurrentHashMap<>();
  private final Map<String,JSONObject> candidates=new ConcurrentHashMap<>();
  AndroidMusicDiscovery(Context c,Listener l){context=c.getApplicationContext();listener=l;}
  private void emit(String request,String type,Object... pairs){
    try{JSONObject message=new JSONObject().put("requestId",request).put("type",type);for(int i=0;i<pairs.length;i+=2)message.put((String)pairs[i],pairs[i+1]);listener.send(message);}catch(JSONException ignored){}
  }
  void error(String request,String code,String message){emit(request,"error","code",code,"message",message);}
  void cancel(String request){AtomicBoolean flag=jobs.get(request);if(flag!=null)flag.set(true);}
  void close(){for(AtomicBoolean flag:jobs.values())flag.set(true);worker.shutdownNow();candidates.clear();}
  private static void check(AtomicBoolean flag)throws InterruptedIOException{if(flag.get()||Thread.currentThread().isInterrupted())throw new InterruptedIOException();}
  private static String string(Cursor c,String key){int at=c.getColumnIndex(key);return at<0||c.isNull(at)?"":c.getString(at);}
  private static long number(Cursor c,String key){int at=c.getColumnIndex(key);return at<0||c.isNull(at)?0:c.getLong(at);}
  private static String text(String s){return s==null||s.equals("<unknown>")?"":s.replace("\0","").trim();}
  private static String hex(byte[] data){StringBuilder s=new StringBuilder();for(byte b:data)s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();}
  private String hash(Uri uri,AtomicBoolean flag)throws Exception{
    MessageDigest digest=MessageDigest.getInstance("SHA-256");byte[] buffer=new byte[64*1024];
    try(InputStream input=context.getContentResolver().openInputStream(uri)){
      if(input==null)throw new FileNotFoundException();int n;
      while((n=input.read(buffer))!=-1){check(flag);digest.update(buffer,0,n);}
    }
    return "sha256:"+hex(digest.digest());
  }
  private final class ScanWork {
    final String request;
    final boolean flacOnly;
    final AtomicBoolean cancelled;
    final Map<String,List<JSONObject>> known=NativeMusicFiles.knownByHash(context);
    final Set<String> hashes=new HashSet<>(),uris=new HashSet<>();
    final Set<String> locations=new LinkedHashSet<>();
    JSONArray batch=new JSONArray();
    int examined,excluded,unreadable,duplicates,sourceErrors,volumes,folders;
    ScanWork(String id,boolean flac,AtomicBoolean flag){request=id;flacOnly=flac;cancelled=flag;}
    void progress(){emit(request,"progress","processed",examined);}
    void accept(JSONObject track)throws InterruptedIOException {
      check(cancelled);
      try{
        JSONObject source=track.getJSONObject("nativeSource");Uri uri=Uri.parse(source.getString("uri"));
        if(!uris.add(uri.toString()))return;
        probe(track,uri);
        if(flacOnly&&!"FLAC".equals(track.optString("format"))){excluded++;progress();return;}
        String contentHash=hash(uri,cancelled);if(!hashes.add(contentHash)){duplicates++;return;}
        String token=UUID.randomUUID().toString(),id="device-"+hex(MessageDigest.getInstance("SHA-256").digest(uri.toString().getBytes("UTF-8"))).substring(0,32);
        track.put("id",id).put("token",token).put("contentHash",contentHash);if(!track.has("kind"))track.put("kind","audio");
        if(!"mediastore".equals(source.optString("provider")))enrich(track,uri,false);
        check(cancelled);NativeMusicFiles.refreshKnown(context,track,known);
        candidates.put(token,track);batch.put(track);
        if(batch.length()>=50){emit(request,"batch","items",batch);batch=new JSONArray();}
      }catch(InterruptedIOException e){throw e;}catch(Exception e){unreadable++;}
      progress();
    }
    void finish()throws Exception {
      check(cancelled);if(batch.length()>0)emit(request,"batch","items",batch);
      emit(request,"done","stats",new JSONObject().put("examined",examined).put("excluded",excluded).put("unreadable",unreadable).put("duplicates",duplicates).put("sourceErrors",sourceErrors),"volumes",volumes,"folders",folders,"locations",new JSONArray(locations));
    }
  }
  void scan(String request,boolean flacOnly){runScan(request,flacOnly,null);}
  void scanFolder(String request,boolean flacOnly,Uri tree){runScan(request,flacOnly,tree);}
  void selectedFiles(String request,boolean flacOnly,boolean videos,List<Uri> uris,int unavailable){
    AtomicBoolean cancelled=new AtomicBoolean();jobs.put(request,cancelled);
    worker.execute(()->{
      candidates.clear();ScanWork work=new ScanWork(request,flacOnly,cancelled);work.unreadable=unavailable;
      try{
        for(Uri uri:uris){
          check(cancelled);work.examined++;
          try(Cursor cursor=context.getContentResolver().query(uri,new String[]{android.provider.OpenableColumns.DISPLAY_NAME,android.provider.OpenableColumns.SIZE},null,null,null)){
            if(cursor==null||!cursor.moveToFirst()){work.unreadable++;continue;}
            String name=string(cursor,android.provider.OpenableColumns.DISPLAY_NAME),mime=context.getContentResolver().getType(uri);if(mime==null)mime="";
            boolean video=videos&&(mime.startsWith("video/")||name.toLowerCase(Locale.ROOT).matches(".*\\.(mp4|m4v|webm|mkv|mov|avi|ogv|3gp)$"));
            if(!(video&&!flacOnly)&&!MusicScanPolicy.audio(name,mime,false)){work.excluded++;continue;}
            JSONObject source=new JSONObject().put("provider","document").put("uri",uri.toString());
            JSONObject track=new JSONObject().put("nativeSource",source).put("fileName",name).put("fileSize",number(cursor,android.provider.OpenableColumns.SIZE)).put("mime",mime).put("kind",video?"video":"audio").put("storageLabel","Arquivo original").put("path",name);
            work.accept(track);
          }catch(InterruptedIOException e){throw e;}catch(Exception e){work.unreadable++;}
        }
        work.locations.add("Arquivos escolhidos no Android");work.finish();
      }catch(InterruptedIOException e){error(request,"cancelled","Seleção cancelada.");}catch(Exception e){error(request,"document_read","Não foi possível ler os originais selecionados. Escolha arquivos locais e mantenha a autorização de leitura.");}
      finally{jobs.remove(request);}
    });
  }
  private void runScan(String request,boolean flacOnly,Uri selectedTree){
    AtomicBoolean cancelled=new AtomicBoolean();jobs.put(request,cancelled);
    worker.execute(()->{
      candidates.clear();ScanWork work=new ScanWork(request,flacOnly,cancelled);
      try{
        check(cancelled);work.progress();
        List<Uri> trees=selectedTree==null?NativeMusicFiles.readableTrees(context):Collections.singletonList(selectedTree);
        if(selectedTree==null&&NativeMusicFiles.permitted(context)){
          // Query every concrete mounted volume, including each removable SD card.
          for(String volume:MusicStorage.volumes(context)){
            check(cancelled);try{scanVolume(work,volume);work.volumes++;work.locations.add(Build.VERSION.SDK_INT>=29&&!MediaStore.VOLUME_EXTERNAL_PRIMARY.equals(volume)?"Cartão SD":"Armazenamento interno");}catch(InterruptedIOException e){throw e;}catch(Exception e){work.sourceErrors++;}
          }
        }else if(selectedTree==null&&trees.isEmpty())throw new SecurityException();
        for(Uri tree:trees){
          check(cancelled);try{scanTree(work,tree);work.folders++;work.locations.add(DocumentsContract.getTreeDocumentId(tree).startsWith("primary:")?"Pasta autorizada no aparelho":"Pasta autorizada no SD");}catch(InterruptedIOException e){throw e;}catch(Exception e){work.sourceErrors++;}
        }
        if(work.volumes==0&&work.folders==0&&work.sourceErrors>0)error(request,"source_unavailable","Não foi possível acessar as pastas. Toque em Escolher pasta do SD e autorize Music ou uma subpasta de Download novamente.");
        else work.finish();
      }catch(InterruptedIOException e){error(request,"cancelled","Busca cancelada.");}catch(SecurityException e){error(request,"permission","Permita o acesso a músicas e áudios ou toque em Escolher pasta do SD para autorizar Music ou uma subpasta de Download.");}catch(Exception e){error(request,"scan_failed","O Android não conseguiu consultar suas músicas. Tente Escolher pasta do SD ou a seleção manual.");}
      finally{jobs.remove(request);}
    });
  }
  private void scanVolume(ScanWork work,String volume)throws Exception {
    boolean modern=Build.VERSION.SDK_INT>=29;
    String pathColumn=modern?MediaStore.MediaColumns.RELATIVE_PATH:MediaStore.MediaColumns.DATA;
    List<String> columns=new ArrayList<>(Arrays.asList(MediaStore.Audio.Media._ID,MediaStore.Audio.Media.DISPLAY_NAME,MediaStore.Audio.Media.MIME_TYPE,pathColumn,MediaStore.Audio.Media.TITLE,MediaStore.Audio.Media.ARTIST,MediaStore.Audio.Media.ALBUM,MediaStore.Audio.Media.ALBUM_ID,MediaStore.Audio.Media.DURATION,MediaStore.Audio.Media.SIZE,MediaStore.Audio.Media.DATE_MODIFIED,MediaStore.Audio.Media.TRACK,MediaStore.Audio.Media.IS_RINGTONE,MediaStore.Audio.Media.IS_ALARM,MediaStore.Audio.Media.IS_NOTIFICATION));
    if(Build.VERSION.SDK_INT>=31)columns.add(MediaStore.Audio.Media.IS_RECORDING);
    if(Build.VERSION.SDK_INT>=30)columns.add(MediaStore.Audio.AudioColumns.GENRE); // 2026: Biblioteca por gênero
    List<String> roots=modern?Collections.emptyList():MusicStorage.roots(context),args=new ArrayList<>(),pathTests=new ArrayList<>();
    boolean wholeDevice=NativeMusicFiles.wholeDevice(context);
    if(wholeDevice){/* 0.14: todo o aparelho. As exclusões ficam em MusicScanPolicy.devicePath. */}
    else if(modern){pathTests.add(pathColumn+" LIKE ? OR "+pathColumn+" LIKE ?");args.add("Music/%");args.add("Download/%");}
    else for(String root:roots){pathTests.add(pathColumn+" LIKE ? OR "+pathColumn+" LIKE ?");args.add(root+"/Music/%");args.add(root+"/Download/%");}
    String selection=(pathTests.isEmpty()?"":"("+String.join(" OR ",pathTests)+") AND ")+MediaStore.MediaColumns.SIZE+">0";
    if(modern)selection+=" AND "+MediaStore.MediaColumns.IS_PENDING+"=0";
    if(Build.VERSION.SDK_INT>=30)selection+=" AND "+MediaStore.MediaColumns.IS_TRASHED+"=0";
    // Probe compatible audio inside these roots before applying FLAC-only. Providers
    // sometimes index a FLAC stream as audio/mpeg or keep a misleading extension.
    Uri collection=modern?MediaStore.Audio.Media.getContentUri(volume):MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
    try(Cursor cursor=context.getContentResolver().query(collection,columns.toArray(new String[0]),selection,args.toArray(new String[0]),MediaStore.Audio.Media.DISPLAY_NAME+" COLLATE NOCASE ASC")){
      if(cursor==null)throw new IOException("MediaStore unavailable");
      while(cursor.moveToNext()){
        check(work.cancelled);work.examined++;
        String name=string(cursor,MediaStore.Audio.Media.DISPLAY_NAME),mime=string(cursor,MediaStore.Audio.Media.MIME_TYPE),relative=string(cursor,pathColumn);
        if(!modern)relative=MusicScanPolicy.relativePath(relative,roots,wholeDevice);
        String path=modern?relative+name:relative;
        if(!MusicScanPolicy.allowed(path,wholeDevice)||!MusicScanPolicy.audio(name,mime,false)||number(cursor,MediaStore.Audio.Media.IS_RINGTONE)>0||number(cursor,MediaStore.Audio.Media.IS_ALARM)>0||number(cursor,MediaStore.Audio.Media.IS_NOTIFICATION)>0||(Build.VERSION.SDK_INT>=31&&number(cursor,MediaStore.Audio.Media.IS_RECORDING)>0)){work.excluded++;continue;}
        Uri uri=ContentUris.withAppendedId(collection,number(cursor,MediaStore.Audio.Media._ID));
        JSONObject source=new JSONObject().put("provider","mediastore").put("uri",uri.toString()).put("volume",volume).put("relativePath",relative==null?"":relative).put("mediaStoreVersion",NativeMusicFiles.storeVersion(context,volume));
        JSONObject track=new JSONObject().put("nativeSource",source).put("storageLabel",modern&&!MediaStore.VOLUME_EXTERNAL_PRIMARY.equals(volume)?"Cartão SD":"Armazenamento interno").put("fileName",name).put("fileSize",number(cursor,MediaStore.MediaColumns.SIZE)).put("lastModified",number(cursor,MediaStore.MediaColumns.DATE_MODIFIED)*1000).put("path",path).put("mime",mime).put("title",text(string(cursor,MediaStore.Audio.Media.TITLE))).put("artist",text(string(cursor,MediaStore.Audio.Media.ARTIST))).put("album",text(string(cursor,MediaStore.Audio.Media.ALBUM))).put("albumId",number(cursor,MediaStore.Audio.Media.ALBUM_ID)).put("duration",number(cursor,MediaStore.Audio.Media.DURATION)/1000.0).put("trackNumber",number(cursor,MediaStore.Audio.Media.TRACK)%1000);
        if(Build.VERSION.SDK_INT>=30){String genre=text(string(cursor,MediaStore.Audio.AudioColumns.GENRE));if(!genre.isEmpty())track.put("genre",genre);}
        work.accept(track);
      }
    }
  }
  private void scanTree(ScanWork work,Uri tree)throws Exception {
    if(!NativeMusicFiles.readableTrees(context).contains(tree))throw new SecurityException();
    String rootId=DocumentsContract.getTreeDocumentId(tree);
    if(MusicScanPolicy.documentPath(rootId)==null)throw new SecurityException();
    Deque<String> pending=new ArrayDeque<>();Set<String> visited=new HashSet<>();pending.add(rootId);
    String[] columns={DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME,DocumentsContract.Document.COLUMN_MIME_TYPE,DocumentsContract.Document.COLUMN_SIZE,DocumentsContract.Document.COLUMN_LAST_MODIFIED,DocumentsContract.Document.COLUMN_FLAGS};
    while(!pending.isEmpty()){
      check(work.cancelled);String parent=pending.removeFirst();if(!visited.add(parent))continue;
      Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,parent);
      try(Cursor cursor=context.getContentResolver().query(children,columns,null,null,null)){
        if(cursor==null)throw new IOException("Folder unavailable");
        while(cursor.moveToNext()){
          check(work.cancelled);String id=string(cursor,DocumentsContract.Document.COLUMN_DOCUMENT_ID),mime=string(cursor,DocumentsContract.Document.COLUMN_MIME_TYPE),path=MusicScanPolicy.documentPath(id),name=string(cursor,DocumentsContract.Document.COLUMN_DISPLAY_NAME);
          if(!MusicScanPolicy.withinTree(rootId,id)){work.excluded++;continue;}
          if(DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)){if(path!=null&&MusicScanPolicy.allowedPath(path+"/"))pending.addLast(id);continue;}
          work.examined++;
          if(path==null||!MusicScanPolicy.allowedPath(path)||!MusicScanPolicy.audio(name,mime,false)||(number(cursor,DocumentsContract.Document.COLUMN_FLAGS)&DocumentsContract.Document.FLAG_VIRTUAL_DOCUMENT)!=0){work.excluded++;continue;}
          Uri uri=DocumentsContract.buildDocumentUriUsingTree(tree,id);
          JSONObject source=new JSONObject().put("provider","document-tree").put("uri",uri.toString()).put("treeUri",tree.toString());
          JSONObject track=new JSONObject().put("nativeSource",source).put("storageLabel",rootId.startsWith("primary:")?"Armazenamento interno":"Cartão SD").put("fileName",name).put("fileSize",number(cursor,DocumentsContract.Document.COLUMN_SIZE)).put("lastModified",number(cursor,DocumentsContract.Document.COLUMN_LAST_MODIFIED)).put("path",path).put("mime",mime);
          work.accept(track);
        }
      }catch(InterruptedIOException e){throw e;}catch(Exception e){if(parent.equals(rootId))throw e;work.sourceErrors++;}
    }
  }
  void resolve(String request,String json){
    AtomicBoolean cancelled=new AtomicBoolean();jobs.put(request,cancelled);
    worker.execute(()->{
      JSONArray batch=new JSONArray();int failed=0;
      try{
        JSONArray tokens=new JSONArray(json);Set<String> used=new HashSet<>();
        for(int i=0;i<tokens.length();i++){
          check(cancelled);JSONObject link=tokens.optJSONObject(i);String token=link!=null?link.optString("token"):tokens.optString(i);JSONObject candidate=candidates.get(token);
          String target=link!=null?link.optString("id"):"";
          if(candidate==null||!used.add(token+":"+target)){failed++;continue;}
          try{
            JSONObject record=new JSONObject(candidate.toString());Uri uri=NativeMusicFiles.checkedUri(context,record);if(uri==null)throw new IOException();
            if(link!=null){
              String expected=link.optString("expectedHash");
              if(!MainActivity.validId(target)||!expected.matches("sha256:[a-f0-9]{64}")||!expected.equals(record.optString("contentHash")))throw new IOException("Original mismatch");
              if(!expected.equals(hash(uri,cancelled)))throw new IOException("Original changed during review");
              JSONObject previous=NativeMusicFiles.record(context,target);
              if(previous!=null&&previous.has("contentHash")&&!expected.equals(previous.optString("contentHash")))throw new IOException("Reference mismatch");
              File legacy=MainActivity.musicFile(context,target);
              if(legacy.isFile()){
                MessageDigest digest=MessageDigest.getInstance("SHA-256");byte[] bytes=new byte[64*1024];
                long size=legacy.length(),modified=legacy.lastModified();
                try(InputStream input=new FileInputStream(legacy)){int n;while((n=input.read(bytes))!=-1){check(cancelled);digest.update(bytes,0,n);}}
                if(!expected.equals("sha256:"+hex(digest.digest()))||legacy.length()!=size||legacy.lastModified()!=modified)throw new IOException("Legacy mismatch");
                record.put("legacyFileSize",size).put("legacyFileModified",modified);
              }
              record.put("id",target).put("legacyLink",true).put("legacyVerified",true).put("linkCommitted",false);
            }
            enrich(record,uri);if(!NativeMusicFiles.register(context,record))throw new IOException();batch.put(record);
          }catch(InterruptedIOException e){throw e;}catch(Exception e){failed++;}
          emit(request,"progress","stage","metadata","processed",i+1,"total",tokens.length());
          if(batch.length()>=50){emit(request,"batch","items",batch);batch=new JSONArray();}
        }
        if(batch.length()>0)emit(request,"batch","items",batch);emit(request,"done","failed",failed);
      }catch(InterruptedIOException e){error(request,"cancelled","Operação cancelada.");}catch(Exception e){error(request,"confirm_failed","Não foi possível preparar as músicas selecionadas. Tente identificar novamente.");}
      finally{jobs.remove(request);}
    });
  }
  /** 1.0.3: a lista de decodificadores do aparelho não muda; montá-la a cada música custava caro. */
  private static volatile android.media.MediaCodecList codecList;
  private static android.media.MediaCodecList codecs(){android.media.MediaCodecList list=codecList;if(list==null){list=new android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS);codecList=list;}return list;}
  boolean readLibraryMetadata(JSONObject record,Uri uri){
    android.media.MediaExtractor extractor=new android.media.MediaExtractor();
    try{
      probe(record,uri);extractor.setDataSource(context,uri,null);
      android.media.MediaFormat audio=null;
      for(int i=0;i<extractor.getTrackCount();i++){
        android.media.MediaFormat f=extractor.getTrackFormat(i);
        if(f.getString(android.media.MediaFormat.KEY_MIME).startsWith("audio/")){audio=f;break;}
      }
      if(audio==null)return false;
      String codec=audio.getString(android.media.MediaFormat.KEY_MIME);
      if(!"audio/raw".equals(codec)&&codecs().findDecoderForFormat(audio)==null)return false;
      if(audio.containsKey(android.media.MediaFormat.KEY_SAMPLE_RATE))record.put("sampleRate",audio.getInteger(android.media.MediaFormat.KEY_SAMPLE_RATE));
      if(audio.containsKey(android.media.MediaFormat.KEY_CHANNEL_COUNT))record.put("channels",audio.getInteger(android.media.MediaFormat.KEY_CHANNEL_COUNT));
      if(audio.containsKey(android.media.MediaFormat.KEY_DURATION))record.put("duration",audio.getLong(android.media.MediaFormat.KEY_DURATION)/1000000.0);
      if(!record.has("format")){
        String format=codec.contains("flac")?"FLAC":codec.contains("mpeg")?"MP3":codec.contains("mp4a")?record.optString("fileName").toLowerCase(Locale.ROOT).endsWith(".aac")?"AAC":"M4A":codec.contains("opus")?"OPUS":codec.contains("vorbis")?"OGG":codec.contains("raw")?"WAV":record.optString("fileName").replaceFirst("^.*\\.","").toUpperCase(Locale.ROOT);
        record.put("format",format).put("mime",codec);
      }
      record.put("formatVerified",true).put("nativeFormatVersion",1);
      enrich(record,uri);return true;
    }catch(Exception e){return false;}finally{extractor.release();}
  }
  void readCatalogMetadata(JSONObject record,Uri uri){enrich(record,uri,false);}
  private void enrich(JSONObject record,Uri uri){enrich(record,uri,true);}
  private static void applyProbe(JSONObject record,AudioFileProbe.Result info)throws JSONException {
    if(info==null)return;
    for(String key:new String[]{"sampleRate","channels","bitDepth"})record.remove(key);
    record.put("format",info.format).put("mime",info.mime).put("kind","audio").put("formatVerified",true).put("nativeFormatVersion",1);
    if(info.sampleRate>0)record.put("sampleRate",info.sampleRate);
    if(info.channels>0)record.put("channels",info.channels);
    if(info.bitDepth>0)record.put("bitDepth",info.bitDepth);
    if(info.duration>0)record.put("duration",info.duration);
  }
  private void probe(JSONObject record,Uri uri)throws Exception {
    try(InputStream input=context.getContentResolver().openInputStream(uri)){
      if(input==null)throw new FileNotFoundException();applyProbe(record,AudioFileProbe.inspect(input));
    }
  }
  /** Repairs labels of existing entries without changing their IDs, files or playback. */
  void inspectFormats(String request,String json){
    AtomicBoolean cancelled=new AtomicBoolean();jobs.put(request,cancelled);
    worker.execute(()->{
      JSONArray batch=new JSONArray();
      try{
        JSONArray ids=new JSONArray(json);
        for(int i=0;i<Math.min(ids.length(),10000);i++){
          check(cancelled);String id=ids.optString(i);if(!MainActivity.validId(id))continue;
          try{
            JSONObject record=NativeMusicFiles.record(context,id),result=new JSONObject().put("id",id);
            Uri uri=record==null?null:NativeMusicFiles.checkedUri(context,record);
            if(uri!=null)probe(result,uri);
            else if(MainActivity.musicFile(context,id).isFile())try(InputStream input=new FileInputStream(MainActivity.musicFile(context,id))){applyProbe(result,AudioFileProbe.inspect(input));}
            if(!result.optBoolean("formatVerified"))continue;
            if(record!=null){for(String key:new String[]{"sampleRate","channels","bitDepth"})record.remove(key);for(String key:new String[]{"format","mime","kind","sampleRate","channels","bitDepth","formatVerified","nativeFormatVersion"})if(result.has(key))record.put(key,result.get(key));NativeMusicFiles.register(context,record);}
            batch.put(result);if(batch.length()>=50){emit(request,"batch","items",batch);batch=new JSONArray();}
          }catch(Exception ignored){}
        }
        if(batch.length()>0)emit(request,"batch","items",batch);emit(request,"done");
      }catch(InterruptedIOException e){error(request,"cancelled","Conferência cancelada.");}catch(Exception e){error(request,"format_read","Não foi possível conferir os formatos agora.");}
      finally{jobs.remove(request);}
    });
  }
  private void enrich(JSONObject record,Uri uri,boolean includeArtwork){
    long started=LibraryDiagnostics.start();LibraryDiagnostics.Outcome outcome=LibraryDiagnostics.Outcome.OK;
    Bitmap art=null;
    MediaMetadataRetriever reader=new MediaMetadataRetriever();
    try{
      reader.setDataSource(context,uri);
      String[][] fields={{"title",String.valueOf(MediaMetadataRetriever.METADATA_KEY_TITLE)},{"artist",String.valueOf(MediaMetadataRetriever.METADATA_KEY_ARTIST)},{"album",String.valueOf(MediaMetadataRetriever.METADATA_KEY_ALBUM)},{"albumArtist",String.valueOf(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)},{"genre",String.valueOf(MediaMetadataRetriever.METADATA_KEY_GENRE)}};
      for(String[] field:fields){String value=text(reader.extractMetadata(Integer.parseInt(field[1])));if(!value.isEmpty())record.put(field[0],value);}
      String duration=reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);if(duration!=null)record.put("duration",Long.parseLong(duration)/1000.0);
      byte[] bytes=includeArtwork?reader.getEmbeddedPicture():null;
      if(bytes!=null){BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(bytes,0,bytes.length,bounds);BitmapFactory.Options options=new BitmapFactory.Options();options.inSampleSize=1;while(Math.max(bounds.outWidth,bounds.outHeight)/options.inSampleSize>768)options.inSampleSize*=2;art=BitmapFactory.decodeByteArray(bytes,0,bytes.length,options);}
    }catch(Exception|OutOfMemoryError error){outcome=LibraryDiagnostics.failure(error);}finally{try{reader.release();}catch(Exception ignored){}LibraryDiagnostics.finish(LibraryDiagnostics.Operation.METADATA,started,outcome);}
    if(includeArtwork&&art==null&&Build.VERSION.SDK_INT>=29)try{art=context.getContentResolver().loadThumbnail(uri,new Size(512,512),null);}catch(Exception ignored){}
    if(art!=null){
      try{Bitmap scaled=art;int max=Math.max(art.getWidth(),art.getHeight());if(max>512)scaled=Bitmap.createScaledBitmap(art,Math.max(1,art.getWidth()*512/max),Math.max(1,art.getHeight()*512/max),true);
        File target=MainActivity.artFile(context,record.optString("id"));target.getParentFile().mkdirs();try(FileOutputStream out=new FileOutputStream(target)){scaled.compress(Bitmap.CompressFormat.JPEG,86,out);}record.put("nativeArtwork",true);if(scaled!=art)scaled.recycle();
      }catch(Exception ignored){}finally{art.recycle();}
    }
  }
}
