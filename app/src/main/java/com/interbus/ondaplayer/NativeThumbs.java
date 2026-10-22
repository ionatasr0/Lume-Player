package com.interbus.ondaplayer;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.webkit.WebResourceResponse;
import java.io.*;
import java.util.Collections;

/** 0.14.15.2 — miniatura dos vídeos (um quadro perto do começo), gerada quando a tela pede e guardada no cache. */
final class NativeThumbs {
  private NativeThumbs(){}
  static Uri source(Context c,String id){Uri external=ExternalOpen.uri(id);return external!=null?external:NativeMusicFiles.uri(c,id);}
  static File file(Context c,String id){return new File(new File(c.getCacheDir(),"thumbs"),id+".jpg");}

  static WebResourceResponse open(Context c,String id)throws IOException{
    File target=file(c,id);
    if(!target.isFile()||target.length()==0)synchronized(NativeThumbs.class){if(!target.isFile()||target.length()==0)create(c,id,target);}
    return new WebResourceResponse("image/jpeg",null,200,"OK",Collections.singletonMap("Cache-Control","no-store"),new FileInputStream(target));
  }

  private static void create(Context c,String id,File target)throws IOException{
    Uri uri=source(c,id);if(uri==null)throw new FileNotFoundException();
    MediaMetadataRetriever meta=new MediaMetadataRetriever();Bitmap frame=null;
    try{
      meta.setDataSource(c,uri);
      long duration=0;try{duration=Long.parseLong(meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));}catch(Exception ignored){}
      long at=Math.min(1500L,Math.max(0,duration/10))*1000L; // microssegundos
      frame=android.os.Build.VERSION.SDK_INT>=27?meta.getScaledFrameAtTime(at,MediaMetadataRetriever.OPTION_CLOSEST_SYNC,640,640):meta.getFrameAtTime(at,MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
      if(frame==null)throw new FileNotFoundException();
      File dir=target.getParentFile();if(dir!=null&&!dir.isDirectory()&&!dir.mkdirs())throw new IOException();
      File temp=new File(target.getPath()+".tmp");
      try(FileOutputStream out=new FileOutputStream(temp)){if(!frame.compress(Bitmap.CompressFormat.JPEG,82,out))throw new IOException();}
      if(!temp.renameTo(target))throw new IOException();
    }catch(IOException e){throw e;}catch(Exception e){throw new IOException(e);}
    finally{if(frame!=null)frame.recycle();try{meta.release();}catch(Exception ignored){}}
  }
}
