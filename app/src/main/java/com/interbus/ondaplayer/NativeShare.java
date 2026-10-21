package com.interbus.ondaplayer;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.util.Base64;
import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;
import java.util.Comparator;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONObject;

/** Only prepares an image and invokes Android's chooser. Never sends to a recipient. */
final class NativeShare {
  interface Events{void emit(JSONObject event);}
  private final Activity activity;private final Events events;
  private final ExecutorService io=Executors.newSingleThreadExecutor();
  private final AtomicBoolean busy=new AtomicBoolean();private volatile boolean closed;
  NativeShare(Activity activity,Events events){this.activity=activity;this.events=events;}
  private void emit(String id,String type,String message){
    if(closed)return;
    try{JSONObject event=new JSONObject();event.put("requestId",id);event.put("type",type);event.put("message",message);events.emit(event);}catch(Exception ignored){}
  }
  void share(String id,String data){
    if(closed)return;
    if(data==null||!data.startsWith("data:image/png;base64,")||data.length()>ShareImagePolicy.MAX_BASE64+22){emit(id,"error","Imagem inválida ou muito grande.");return;}
    if(!busy.compareAndSet(false,true)){emit(id,"error","Aguarde a imagem anterior.");return;}
    io.execute(()->{
      File temporary=null;Bitmap bitmap=null;
      try{
        byte[] bytes=Base64.decode(data.substring(22),Base64.DEFAULT);
        if(bytes.length>ShareImagePolicy.MAX_BYTES)throw new Exception();
        BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(bytes,0,bytes.length,bounds);
        if(bounds.outWidth!=1080||bounds.outHeight!=1080||!"image/png".equals(bounds.outMimeType))throw new Exception();
        bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.length);if(bitmap==null)throw new Exception();
        File directory=OndaShareFileProvider.directory(activity);if(!directory.isDirectory()&&!directory.mkdirs())throw new Exception();
        clean(directory);
        File file=ShareImagePolicy.resolve(directory,UUID.randomUUID()+".png");temporary=new File(directory,file.getName()+".tmp");
        try(FileOutputStream out=new FileOutputStream(temporary)){if(!bitmap.compress(Bitmap.CompressFormat.PNG,100,out))throw new Exception();}
        if(!temporary.renameTo(file))throw new Exception();temporary=null;
        Uri uri=OndaShareFileProvider.uriFor(file);
        activity.runOnUiThread(()->{
          try{
            if(closed||activity.isFinishing()||activity.isDestroyed())return;
            Intent send=new Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            send.setClipData(ClipData.newUri(activity.getContentResolver(),"Onda Share",uri));
            Intent chooser=Intent.createChooser(send,"Compartilhar trecho").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(chooser);emit(id,"ready","");
          }catch(Exception error){emit(id,"error","Nenhum aplicativo disponível para compartilhar a imagem.");}
          finally{busy.set(false);}
        });
      }catch(Exception error){busy.set(false);emit(id,"error","Não foi possível preparar a imagem. Tente um trecho menor.");}
      finally{if(bitmap!=null)bitmap.recycle();if(temporary!=null)temporary.delete();}
    });
  }
  /** 0.14.2.4: cartão story (JPEG 1080×1920) do que está tocando — compartilhar ou salvar em Imagens/Onda. */
  void story(String id,String data,boolean save,String title){
    if(closed)return;
    if(data==null||!data.startsWith("data:image/jpeg;base64,")||data.length()>ShareImagePolicy.MAX_BASE64+23){emit(id,"error","Imagem inválida ou muito grande.");return;}
    if(save&&MediaSaver.needsLegacyPermission(activity)){
      activity.requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE},43);
      emit(id,"error","Permita salvar imagens e toque em Salvar de novo.");return;
    }
    if(!busy.compareAndSet(false,true)){emit(id,"error","Aguarde a imagem anterior.");return;}
    io.execute(()->{
      File temporary=null;
      try{
        byte[] bytes=Base64.decode(data.substring(23),Base64.DEFAULT);
        if(bytes.length>ShareImagePolicy.MAX_BYTES)throw new Exception();
        BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(bytes,0,bytes.length,bounds);
        if(bounds.outWidth!=ShareImagePolicy.STORY_WIDTH||bounds.outHeight!=ShareImagePolicy.STORY_HEIGHT||!"image/jpeg".equals(bounds.outMimeType))throw new Exception();
        if(save){
          MediaSaver.saveImage(activity,bytes,"Onda - "+MediaSaver.safeName(title,"tocando agora")+".jpg");
          busy.set(false);emit(id,"saved","");return;
        }
        File directory=OndaShareFileProvider.directory(activity);if(!directory.isDirectory()&&!directory.mkdirs())throw new Exception();
        clean(directory);
        File file=ShareImagePolicy.resolve(directory,UUID.randomUUID()+".jpg");temporary=new File(directory,file.getName()+".tmp");
        try(FileOutputStream out=new FileOutputStream(temporary)){out.write(bytes);}
        if(!temporary.renameTo(file))throw new Exception();temporary=null;
        Uri uri=OndaShareFileProvider.uriFor(file);
        activity.runOnUiThread(()->{
          try{
            if(closed||activity.isFinishing()||activity.isDestroyed())return;
            Intent send=new Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            send.setClipData(ClipData.newUri(activity.getContentResolver(),"Onda",uri));
            activity.startActivity(Intent.createChooser(send,"Compartilhar o que está tocando").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));emit(id,"ready","");
          }catch(Exception error){emit(id,"error","Nenhum aplicativo disponível para compartilhar a imagem.");}
          finally{busy.set(false);}
        });
      }catch(Exception error){busy.set(false);emit(id,"error",save?"Não foi possível salvar a imagem na galeria.":"Não foi possível preparar a imagem.");}
      finally{if(temporary!=null)temporary.delete();}
    });
  }
  private void clean(File directory){
    File[] files=directory.listFiles();if(files==null)return;
    Arrays.sort(files,Comparator.comparingLong(File::lastModified));long limit=System.currentTimeMillis()-24*60*60*1000L;
    for(int i=0;i<files.length;i++)if(files[i].lastModified()<limit||i<files.length-23){
      activity.revokeUriPermission(OndaShareFileProvider.uriFor(files[i]),Intent.FLAG_GRANT_READ_URI_PERMISSION);files[i].delete();
    }
  }
  void close(){closed=true;io.shutdownNow();}
}
