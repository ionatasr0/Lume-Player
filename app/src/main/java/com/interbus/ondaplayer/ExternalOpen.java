package com.interbus.ondaplayer;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;
import java.io.File;
import java.io.FileOutputStream;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.json.JSONObject;

/**
 * 0.14.15.2 — "Abrir com Onda": áudio ou vídeo vindo de outro app (WhatsApp, Arquivos, Drive…).
 * O arquivo não entra na biblioteca nem é copiado: o Onda toca direto da autorização que o Android deu.
 * O registro vive só enquanto o processo vive (a autorização do outro app também é temporária).
 */
final class ExternalOpen {
  static final String PREFIX="ext-";
  static final class Entry {
    final Uri uri;final String mime,name;final long size;final boolean video;final JSONObject record;
    Entry(Uri uri,String mime,String name,long size,boolean video){this(uri,mime,name,size,video,null);}
    Entry(Uri uri,String mime,String name,long size,boolean video,JSONObject record){this.uri=uri;this.mime=mime;this.name=name;this.size=size;this.video=video;this.record=record;}
  }
  private static final Map<String,Entry> entries=new ConcurrentHashMap<>();

  private ExternalOpen(){}

  static boolean viewable(Intent intent){
    if(intent==null||!Intent.ACTION_VIEW.equals(intent.getAction())||intent.getData()==null)return false;
    String scheme=intent.getData().getScheme();
    return ContentResolver.SCHEME_CONTENT.equals(scheme)||ContentResolver.SCHEME_FILE.equals(scheme);
  }

  /** Vídeo pelo tipo informado ou, se o outro app não disser, pela extensão. */
  static boolean isVideo(String mime,String name){
    String m=mime==null?"":mime.toLowerCase(Locale.ROOT);
    if(m.startsWith("video/"))return true;
    if(m.startsWith("audio/")||m.equals("application/ogg")||m.contains("flac"))return false;
    return (name==null?"":name.toLowerCase(Locale.ROOT)).matches(".*\\.(mp4|m4v|webm|mkv|mov|3gp|avi|ogv)$");
  }
  static boolean isMedia(String mime,String name){
    String m=mime==null?"":mime.toLowerCase(Locale.ROOT);
    if(m.startsWith("audio/")||m.startsWith("video/")||m.equals("application/ogg")||m.contains("flac"))return true;
    return (name==null?"":name.toLowerCase(Locale.ROOT)).matches(".*\\.(mp3|m4a|aac|flac|wav|ogg|oga|opus|wma|aif|aiff|amr|mp4|m4v|webm|mkv|mov|3gp|ogv)$");
  }

  static String idFor(Uri uri){
    try{
      byte[] hash=MessageDigest.getInstance("SHA-256").digest(uri.toString().getBytes("UTF-8"));
      StringBuilder out=new StringBuilder(PREFIX);for(int i=0;i<10;i++)out.append(String.format(Locale.ROOT,"%02x",hash[i]));return out.toString();
    }catch(Exception e){return PREFIX+Integer.toHexString(uri.toString().hashCode());}
  }

  /** Registra um áudio do aparelho já validado (Pastas › No aparelho) para tocar sem entrar na biblioteca. */
  static String register(Uri uri,String mime,String name,long size){return register(uri,mime,name,size,null);}
  static String register(Uri uri,String mime,String name,long size,JSONObject record){
    if(uri==null||!isMedia(mime,name)||isVideo(mime,name))return null;
    JSONObject copy=null;try{if(record!=null)copy=new JSONObject(record.toString());}catch(Exception ignored){}
    String id=idFor(uri);entries.put(id,new Entry(uri,mime==null||mime.isEmpty()?"audio/*":mime,name,size,false,copy));return id;
  }
  /** 1.0 beta: vídeo da Biblioteca › Vídeos (MediaStore, já validado em DeviceVideos) para tocar nesta sessão. */
  static String registerVideo(Uri uri,String mime,String name,long size){
    if(uri==null)return null;
    String id=idFor(uri);entries.put(id,new Entry(uri,mime==null||mime.isEmpty()?"video/mp4":mime,name,size,true));return id;
  }
  static void release(String id){if(id!=null&&id.startsWith(PREFIX))entries.remove(id);}
  static boolean has(String id){return id!=null&&entries.containsKey(id);}
  static Uri uri(String id){Entry e=id==null?null:entries.get(id);return e==null?null:e.uri;}
  static JSONObject record(String id){Entry e=entry(id);try{return e==null||e.record==null?null:new JSONObject(e.record.toString());}catch(Exception ignored){return null;}}
  static Entry entry(String id){return id==null?null:entries.get(id);}
  /** What it takes to register the same audio again after the app restarts (Pastas › No aparelho sessions). */
  static JSONObject describe(String id){
    Entry e=entry(id);if(e==null||e.video)return null;
    try{JSONObject out=new JSONObject().put("uri",e.uri.toString()).put("mime",e.mime).put("name",e.name==null?"":e.name).put("size",e.size);if(e.record!=null)out.put("record",e.record);return out;}catch(Exception ignored){return null;}
  }
  /** Registers a described audio again if the file is still readable (the folder grant survived). */
  static boolean restore(Context context,String id,JSONObject description){
    if(has(id))return true;if(description==null)return false;
    try{
      Uri uri=Uri.parse(description.optString("uri"));if(!idFor(uri).equals(id))return false;
      try(Cursor c=context.getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(c==null||!c.moveToFirst())return false;}
      return id.equals(register(uri,description.optString("mime"),description.optString("name"),description.optLong("size",-1),description.optJSONObject("record")));
    }catch(Exception e){return false;}
  }

  /** Lê nome, tamanho e etiquetas (título, artista, álbum, duração, capa) e devolve o registro para o app. */
  static JSONObject open(Context c,Uri uri,String typeHint)throws Exception{
    ContentResolver resolver=c.getContentResolver();
    String name=null;long size=-1;
    try(Cursor cursor=resolver.query(uri,new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE},null,null,null)){
      if(cursor!=null&&cursor.moveToFirst()){
        int n=cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME),s=cursor.getColumnIndex(OpenableColumns.SIZE);
        if(n>=0&&!cursor.isNull(n))name=cursor.getString(n);if(s>=0&&!cursor.isNull(s))size=cursor.getLong(s);
      }
    }catch(Exception ignored){}
    if(name==null||name.isEmpty())name=uri.getLastPathSegment();if(name==null)name="Arquivo";
    String mime=null;try{mime=resolver.getType(uri);}catch(Exception ignored){}
    if(mime==null||mime.isEmpty()||"application/octet-stream".equals(mime))mime=typeHint;
    if(mime==null||mime.isEmpty()||"application/octet-stream".equals(mime)){
      int dot=name.lastIndexOf('.');String ext=dot>=0?name.substring(dot+1).toLowerCase(Locale.ROOT):"";
      String guess=MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);mime=guess!=null?guess:"application/octet-stream";
    }
    if(!isMedia(mime,name))throw new IllegalArgumentException("not media");
    boolean video=isVideo(mime,name);
    // Quando o outro app deixa (Arquivos, Drive), a leitura continua valendo depois; senão vale enquanto o Onda está aberto.
    try{resolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}
    String id=idFor(uri);
    entries.put(id,new Entry(uri,mime,name,size,video));
    String base=name.replaceFirst("\\.[A-Za-z0-9]{1,5}$","");
    String title=base,artist="",album="";double duration=0;boolean art=false;
    MediaMetadataRetriever meta=new MediaMetadataRetriever();
    try{
      meta.setDataSource(c,uri);
      String t=meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE);if(t!=null&&!t.trim().isEmpty())title=t.trim();
      String a=meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST);if(a!=null)artist=a.trim();
      String al=meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM);if(al!=null)album=al.trim();
      String d=meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);if(d!=null)duration=Long.parseLong(d)/1000.0;
      if(!video){byte[] picture=meta.getEmbeddedPicture();if(picture!=null)art=writeArt(MainActivity.artFile(c,id),picture);}
    }catch(Exception ignored){}finally{try{meta.release();}catch(Exception ignored){}}
    int dot=name.lastIndexOf('.');String format=dot>=0?name.substring(dot+1).toUpperCase(Locale.ROOT):"";
    return new JSONObject().put("id",id).put("title",title).put("artist",artist).put("album",album).put("duration",duration)
      .put("fileName",name).put("fileSize",size).put("mime",mime).put("kind",video?"video":"audio").put("format",format)
      .put("external",true).put("hasArt",art).put("storageLabel","Aberto de outro app");
  }

  private static boolean writeArt(File target,byte[] picture){
    try{
      BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(picture,0,picture.length,bounds);
      int sample=1;while(bounds.outWidth/sample>1024||bounds.outHeight/sample>1024)sample*=2;
      BitmapFactory.Options opts=new BitmapFactory.Options();opts.inSampleSize=sample;Bitmap bitmap=BitmapFactory.decodeByteArray(picture,0,picture.length,opts);
      if(bitmap==null)return false;File dir=target.getParentFile();if(dir!=null&&!dir.isDirectory()&&!dir.mkdirs())return false;
      try(FileOutputStream out=new FileOutputStream(target)){bitmap.compress(Bitmap.CompressFormat.JPEG,88,out);}finally{bitmap.recycle();}
      return true;
    }catch(Exception e){return false;}
  }

  /** Capas de arquivos abertos de fora são temporárias: apaga as de ontem para trás. */
  static void cleanOldArt(Context c){
    File[] files=new File(c.getFilesDir(),"art").listFiles((dir,name)->name.startsWith(PREFIX));if(files==null)return;
    long limit=System.currentTimeMillis()-24L*3600*1000;for(File f:files)if(f.lastModified()<limit)f.delete();
  }
}

