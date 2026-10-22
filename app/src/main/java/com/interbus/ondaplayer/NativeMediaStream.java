package com.interbus.ondaplayer;
import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.net.Uri;
import android.webkit.WebResourceResponse;
import java.io.*;
import java.util.*;
import org.json.JSONObject;

/** Same-origin streaming for video; only original read descriptors, never a disk cache. */
final class NativeMediaStream {
  static WebResourceResponse open(Context c,String id,Map<String,String> request)throws IOException {
    // 0.14.15.2: vídeo/áudio aberto de outro app ("Abrir com Onda") usa a autorização recebida.
    ExternalOpen.Entry external=ExternalOpen.entry(id);
    Uri uri=external!=null?external.uri:NativeMusicFiles.uri(c,id);if(uri==null)throw new FileNotFoundException();
    JSONObject record;
    try{record=external!=null?new JSONObject().put("mime",external.mime).put("fileSize",external.size):NativeMusicFiles.record(c,id);}catch(org.json.JSONException e){throw new IOException(e);}
    if(record==null)throw new FileNotFoundException();
    AssetFileDescriptor descriptor=c.getContentResolver().openAssetFileDescriptor(uri,"r");if(descriptor==null)throw new FileNotFoundException();
    InputStream stream=null;
    try{
      long length=descriptor.getLength();if(length<0&&record.optLong("fileSize")>0)length=record.optLong("fileSize");
      String range=null;for(Map.Entry<String,String> entry:request.entrySet())if(entry.getKey().equalsIgnoreCase("Range"))range=entry.getValue();
      long[] selected=NativeMediaRange.parse(range,length);
      Map<String,String> headers=new HashMap<>();headers.put("Cache-Control","no-store");headers.put("X-Content-Type-Options","nosniff");headers.put("Accept-Ranges","bytes");
      if(selected!=null&&selected[0]<0){descriptor.close();headers.put("Content-Range","bytes */"+length);return new WebResourceResponse("text/plain",null,416,"Range Not Satisfiable",headers,new ByteArrayInputStream(new byte[0]));}
      stream=descriptor.createInputStream();int status=200;String reason="OK";
      if(selected!=null){
        long skip=selected[0];while(skip>0){long moved=stream.skip(skip);if(moved>0)skip-=moved;else if(stream.read()<0)throw new EOFException();else skip--;}
        long count=selected[1]-selected[0]+1;stream=new LimitedStream(stream,count);headers.put("Content-Range","bytes "+selected[0]+"-"+selected[1]+"/"+length);headers.put("Content-Length",String.valueOf(count));status=206;reason="Partial Content";
      }else if(length>=0)headers.put("Content-Length",String.valueOf(length));
      String mime=record.optString("mime","application/octet-stream");if(mime.isEmpty())mime="application/octet-stream";
      return new WebResourceResponse(mime,null,status,reason,headers,stream);
    }catch(IOException|RuntimeException e){if(stream!=null)stream.close();else descriptor.close();throw e;}
  }
  private static final class LimitedStream extends FilterInputStream {
    private long left;LimitedStream(InputStream input,long length){super(input);left=length;}
    @Override public int read()throws IOException{if(left<=0)return -1;int result=super.read();if(result>=0)left--;return result;}
    @Override public int read(byte[] buffer,int offset,int count)throws IOException{if(left<=0)return -1;int n=in.read(buffer,offset,(int)Math.min(left,count));if(n>0)left-=n;return n;}
    @Override public long skip(long count)throws IOException{long n=in.skip(Math.min(left,count));left-=n;return n;}
  }
}
