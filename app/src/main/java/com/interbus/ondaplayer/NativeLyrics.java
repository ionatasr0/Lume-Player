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
  private final LyricsRepository repository;
  NativeLyrics(Context context,Listener listener){this.context=context.getApplicationContext();this.listener=listener;this.repository=new LyricsRepository(this.context);}
  private static JSONObject object(){return new JSONObject();}
  private void emit(String request,String id,String type,JSONObject data){
    try{data.put("requestId",request).put("id",id).put("type",type);listener.event(data);}catch(JSONException ignored){}
  }
  private void error(String request,String id,String message){try{emit(request,id,"error",object().put("message",message));}catch(JSONException ignored){}}
  void read(String request,String id){read(request,id,false);}
  void read(String request,String id,boolean force){repository.read(id,force,out->{
    try{out.put("user",readUser(id));emit(request,id,"done",out);}
    catch(Exception e){error(request,id,"Não foi possível carregar a letra. A reprodução continua normalmente.");}
  });}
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
        if(in==null)throw new IOException();saveNow(id,LocalLyricsText.decode(LyricsMetadata.limitedText(in)),name);
      }
      emit(request,id,"saved",object().put("user",readUser(id)));
    }catch(Exception e){error(request,id,"Não foi possível ler a letra. Escolha um arquivo .lrc ou .txt de até 512 KB, com até 128 mil caracteres.");}
  });}
  void cancelled(String request,String id){emit(request,id,"cancelled",object());}
  void close(){repository.close();worker.shutdownNow();}
}
