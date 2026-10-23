package com.interbus.ondaplayer;

import android.Manifest;
import android.content.ContentUris;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.util.Size;
import android.webkit.WebResourceResponse;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Collections;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * 1.0 beta — Biblioteca › Vídeos: os vídeos da memória do aparelho, lidos pela MediaStore.
 * Só leitura: nada é copiado, movido, apagado ou cadastrado na biblioteca.
 */
final class DeviceVideos {
  static final int LIMIT=2000;
  private DeviceVideos(){}

  static String permission(){return Build.VERSION.SDK_INT>=33?Manifest.permission.READ_MEDIA_VIDEO:Manifest.permission.READ_EXTERNAL_STORAGE;}
  static boolean permitted(Context c){return c.checkSelfPermission(permission())==PackageManager.PERMISSION_GRANTED;}
  static Uri collection(){return Build.VERSION.SDK_INT>=29?MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL):MediaStore.Video.Media.EXTERNAL_CONTENT_URI;}
  static boolean validId(String id){return id!=null&&id.matches("\\d{1,18}");}
  static Uri uri(String id){return validId(id)?ContentUris.withAppendedId(collection(),Long.parseLong(id)):null;}

  static JSONObject list(Context c){
    JSONObject result=new JSONObject();JSONArray items=new JSONArray();
    try{
      boolean allowed=permitted(c);result.put("permission",allowed);
      if(allowed){
        String[] columns={MediaStore.Video.Media._ID,MediaStore.Video.Media.DISPLAY_NAME,MediaStore.Video.Media.TITLE,MediaStore.Video.Media.DURATION,MediaStore.Video.Media.SIZE,MediaStore.Video.Media.WIDTH,MediaStore.Video.Media.HEIGHT,MediaStore.Video.Media.MIME_TYPE,MediaStore.Video.Media.DATE_ADDED,MediaStore.Video.Media.BUCKET_DISPLAY_NAME};
        String selection=MediaStore.MediaColumns.SIZE+">0";
        if(Build.VERSION.SDK_INT>=29)selection+=" AND "+MediaStore.MediaColumns.IS_PENDING+"=0";
        if(Build.VERSION.SDK_INT>=30)selection+=" AND "+MediaStore.MediaColumns.IS_TRASHED+"=0";
        try(Cursor cursor=c.getContentResolver().query(collection(),columns,selection,null,MediaStore.Video.Media.DATE_ADDED+" DESC")){
          if(cursor!=null)while(cursor.moveToNext()&&items.length()<LIMIT){
            String name=cursor.getString(1),title=cursor.getString(2),mime=cursor.getString(7),folder=cursor.getString(9);
            if(name==null)name="";
            items.put(new JSONObject()
              .put("mediaId",String.valueOf(cursor.getLong(0)))
              .put("fileName",name)
              .put("title",title==null||title.isEmpty()?(name.isEmpty()?"Vídeo":name):title)
              .put("duration",cursor.getLong(3)/1000.0)
              .put("fileSize",cursor.getLong(4))
              .put("width",cursor.getInt(5)).put("height",cursor.getInt(6))
              .put("mime",mime==null?"":mime)
              .put("addedAt",cursor.getLong(8)*1000)
              .put("folder",folder==null?"":folder));
          }
        }
      }
      result.put("items",items);
    }catch(JSONException|RuntimeException e){
      try{result.put("items",items).put("error",true);}catch(JSONException ignored){}
    }
    return result;
  }

  /** Registra o vídeo para tocar nesta sessão, pelo mesmo caminho do "Abrir com Onda". */
  static String register(Context c,String mediaId){
    Uri uri=uri(mediaId);if(uri==null||!permitted(c))return null;
    try(Cursor cursor=c.getContentResolver().query(uri,new String[]{MediaStore.Video.Media.DISPLAY_NAME,MediaStore.Video.Media.SIZE,MediaStore.Video.Media.MIME_TYPE},null,null,null)){
      if(cursor==null||!cursor.moveToFirst())return null;
      return ExternalOpen.registerVideo(uri,cursor.getString(2),cursor.getString(0),cursor.getLong(1));
    }catch(RuntimeException e){return null;}
  }

  static WebResourceResponse thumb(Context c,String mediaId)throws IOException{
    Uri uri=uri(mediaId);if(uri==null||!permitted(c))throw new FileNotFoundException();
    File target=new File(new File(c.getCacheDir(),"video-thumbs"),mediaId+".jpg");
    if(!target.isFile()||target.length()==0)synchronized(DeviceVideos.class){if(!target.isFile()||target.length()==0)create(c,uri,mediaId,target);}
    return new WebResourceResponse("image/jpeg",null,200,"OK",Collections.singletonMap("Cache-Control","no-store"),new FileInputStream(target));
  }

  @SuppressWarnings("deprecation")
  private static void create(Context c,Uri uri,String mediaId,File target)throws IOException{
    Bitmap frame=null;
    try{
      if(Build.VERSION.SDK_INT>=29)frame=c.getContentResolver().loadThumbnail(uri,new Size(480,270),null);
      else frame=MediaStore.Video.Thumbnails.getThumbnail(c.getContentResolver(),Long.parseLong(mediaId),MediaStore.Video.Thumbnails.MINI_KIND,null);
      if(frame==null)throw new FileNotFoundException();
      File dir=target.getParentFile();if(dir!=null&&!dir.isDirectory()&&!dir.mkdirs())throw new IOException();
      File temp=new File(target.getPath()+".tmp");
      try(FileOutputStream out=new FileOutputStream(temp)){if(!frame.compress(Bitmap.CompressFormat.JPEG,82,out))throw new IOException();}
      if(!temp.renameTo(target))throw new IOException();
    }catch(IOException e){throw e;}catch(RuntimeException e){throw new IOException(e);}
    finally{if(frame!=null)frame.recycle();}
  }
}
