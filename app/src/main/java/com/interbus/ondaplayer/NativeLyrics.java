package com.interbus.ondaplayer;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

/** Read-only lyric discovery plus private user text. No transport, service or clock. */
final class NativeLyrics {
  interface Listener {void event(JSONObject event);}
  private final Context context;
  private final Listener listener;
  private final ExecutorService worker=Executors.newSingleThreadExecutor();
  private static final String[] CHILDREN={DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME,DocumentsContract.Document.COLUMN_MIME_TYPE};
  NativeLyrics(Context context,Listener listener){this.context=context.getApplicationContext();this.listener=listener;}
  private static JSONObject object(){return new JSONObject();}
  private void emit(String request,String id,String type,JSONObject data){
    try{data.put("requestId",request).put("id",id).put("type",type);listener.event(data);}catch(JSONException ignored){}
  }
  private void error(String request,String id,String message){try{emit(request,id,"error",object().put("message",message));}catch(JSONException ignored){}}
  void read(String request,String id){worker.execute(()->{
    JSONObject out=object();JSONArray warnings=new JSONArray();String sidecar="";
    try{
      JSONObject record=NativeMusicFiles.record(context,id),source=record==null?null:record.optJSONObject("nativeSource");
      boolean folder=source!=null&&"document-tree".equals(source.optString("provider"));out.put("canReadSibling",folder);
      if(folder)try{sidecar=sibling(source);}catch(Exception e){warnings.put("Não foi possível ler a letra na pasta. Confira a permissão ou escolha um arquivo .lrc.");}
      out.put("sidecar",sidecar);
      try(InputStream in=openMusic(id)){
        LyricsMetadata.Result metadata=LyricsMetadata.read(in);out.put("synced",metadata.synced).put("plain",metadata.plain);
      }catch(Exception e){if(record!=null&&record.has("nativeSource"))warnings.put("Não foi possível ler as letras embutidas deste arquivo.");}
      out.put("user",readUser(id)).put("warnings",warnings);emit(request,id,"done",out);
    }catch(Exception e){error(request,id,"Não foi possível carregar a letra. A reprodução continua normalmente.");}
  });}
  private InputStream openMusic(String id)throws IOException{
    Uri uri=NativeMusicFiles.uri(context,id);
    if(uri!=null){InputStream in=context.getContentResolver().openInputStream(uri);if(in!=null)return in;}
    // Reuse existing verified fallbacks; never create a copy of the audio.
    File vault=OndaVault.file(context,id);if(vault!=null)return new FileInputStream(vault);
    File legacy=MainActivity.musicFile(context,id);
    if(legacy.isFile()&&(!NativeMusicFiles.referenced(context,id)||NativeMusicFiles.legacyFallback(context,id)))return new FileInputStream(legacy);
    throw new FileNotFoundException();
  }
  private JSONObject readUser(String id){
    File file=userFile(id);if(!file.isFile())return object();
    try(InputStream in=new FileInputStream(file)){return new JSONObject(new String(LyricsMetadata.limitedText(in),StandardCharsets.UTF_8));}
    catch(Exception e){return object();}
  }
  private File userFile(String id){return new File(new File(context.getFilesDir(),"lyrics"),id+".json");}
  void save(String request,String id,String text,String name){worker.execute(()->{
    try{saveNow(id,text,name);emit(request,id,"saved",object().put("user",readUser(id)));}
    catch(Exception e){error(request,id,"Não foi possível guardar a letra. Use um texto de até 128 mil caracteres e tente novamente.");}
  });}
  private void saveNow(String id,String text,String name)throws IOException,JSONException{
    if(text==null||text.length()>128000||text.indexOf('\0')>=0)throw new IOException();
    JSONObject user=object().put("text",LyricsMetadata.clean(text)).put("name",name==null?"Letra adicionada":name.substring(0,Math.min(name.length(),160)));
    byte[] bytes=user.toString().getBytes(StandardCharsets.UTF_8);if(bytes.length>LyricsMetadata.MAX_TEXT)throw new IOException();
    File file=userFile(id),dir=file.getParentFile();if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException();
    File temp=new File(dir,id+".tmp");
    try{try(FileOutputStream out=new FileOutputStream(temp)){out.write(bytes);out.getFD().sync();}if(!temp.renameTo(file))throw new IOException();}
    finally{if(temp.isFile())temp.delete();}
  }
  void selected(String request,String id,Uri uri){worker.execute(()->{
    try{
      if(uri==null||!"content".equals(uri.getScheme()))throw new IOException();
      String name="Letra adicionada";
      try(Cursor cursor=context.getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE},null,null,null)){
        if(cursor!=null&&cursor.moveToFirst()){
          name=cursor.getString(0);if(name==null||!name.toLowerCase(Locale.ROOT).matches(".*\\.(lrc|txt)$"))throw new IOException();
          if(!cursor.isNull(1)&&cursor.getLong(1)>LyricsMetadata.MAX_TEXT)throw new IOException();
        }
      }
      try(InputStream in=context.getContentResolver().openInputStream(uri)){
        if(in==null)throw new IOException();saveNow(id,LyricsMetadata.utf8OrLatin1(LyricsMetadata.limitedText(in)),name);
      }
      emit(request,id,"saved",object().put("user",readUser(id)));
    }catch(Exception e){error(request,id,"Não foi possível ler a letra. Escolha um arquivo .lrc ou .txt de até 512 KB, com até 128 mil caracteres.");}
  });}
  void cancelled(String request,String id){emit(request,id,"cancelled",object());}
  private String sibling(JSONObject source)throws Exception{
    Uri tree=Uri.parse(source.optString("treeUri")),music=Uri.parse(source.optString("uri"));
    if(!NativeMusicFiles.validTree(tree)||!NativeMusicFiles.hasTreePermission(context,tree)||!NativeMusicFiles.belongsToTree(context,tree,music))throw new SecurityException();
    String musicId=DocumentsContract.getDocumentId(music),parent=parent(tree,music,musicId);if(parent==null)return "";
    if(!NativeMusicFiles.belongsToTree(context,tree,DocumentsContract.buildDocumentUriUsingTree(tree,parent)))throw new SecurityException();
    String name=null;
    try(Cursor c=context.getContentResolver().query(music,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst())name=c.getString(0);}
    if(name==null||name.lastIndexOf('.')<1)return "";String wanted=name.substring(0,name.lastIndexOf('.'))+".lrc";
    try(Cursor c=children(tree,parent)){
      int visited=0;
      while(c!=null&&c.moveToNext()&&visited++<20000){
        if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
        if(DocumentsContract.Document.MIME_TYPE_DIR.equals(c.getString(2))||!wanted.equalsIgnoreCase(c.getString(1)))continue;
        Uri lrc=DocumentsContract.buildDocumentUriUsingTree(tree,c.getString(0));
        if(!NativeMusicFiles.belongsToTree(context,tree,lrc))throw new SecurityException();
        try(InputStream in=context.getContentResolver().openInputStream(lrc)){if(in!=null)return LyricsMetadata.clean(LyricsMetadata.utf8OrLatin1(LyricsMetadata.limitedText(in)));}
      }
      if(visited>=20000)throw new IOException("Limite de consulta ao provedor");
    }return "";
  }
  private Cursor children(Uri tree,String parent){return context.getContentResolver().query(DocumentsContract.buildChildDocumentsUriUsingTree(tree,parent),CHILDREN,null,null,null);}
  private String parent(Uri tree,Uri music,String musicId)throws Exception{
    String root=DocumentsContract.getTreeDocumentId(tree);
    if("com.android.externalstorage.documents".equals(tree.getAuthority())){
      int slash=musicId.lastIndexOf('/'),colon=musicId.indexOf(':');return slash<0?(colon<0?null:musicId.substring(0,colon+1)):musicId.substring(0,slash);
    }
    // Document IDs may be opaque. Ask the provider, then fall back to a bounded
    // traversal of this grant only. Never derive arbitrary storage paths.
    try{
      DocumentsContract.Path path=DocumentsContract.findDocumentPath(context.getContentResolver(),music);
      List<String> ids=path==null?Collections.emptyList():path.getPath();if(ids.size()>1)return ids.get(ids.size()-2);
    }catch(Exception ignored){}
    Deque<String> todo=new ArrayDeque<>();Set<String> seen=new HashSet<>();todo.add(root);int entries=0;
    while(!todo.isEmpty()&&seen.size()<256&&entries<20000){
      String dir=todo.remove();if(!seen.add(dir))continue;
      try(Cursor c=children(tree,dir)){
        while(c!=null&&c.moveToNext()&&entries++<20000){
          if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
          String id=c.getString(0);if(musicId.equals(id))return dir;
          if(DocumentsContract.Document.MIME_TYPE_DIR.equals(c.getString(2))&&todo.size()<256)todo.add(id);
        }
      }
    }
    if(!todo.isEmpty()||entries>=20000)throw new IOException("Limite de consulta ao provedor");return null;
  }
  void close(){worker.shutdownNow();}
}
