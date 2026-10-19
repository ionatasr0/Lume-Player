package com.interbus.ondaplayer;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import org.json.*;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Onda Vault: cópias privadas e byte a byte de músicas que o usuário escolheu guardar.
 *
 * - Fica em files/vault, separado de files/music (cópias antigas que a limpeza de versões
 *   anteriores apaga). Nada aqui é tocado por essa limpeza.
 * - O arquivo é guardado pelo SHA-256 dos bytes; faixas idênticas dividem a mesma cópia.
 * - O original nunca é alterado nem apagado. Nenhuma conversão ou recompressão.
 * - Os arquivos somem se o app for desinstalado: não é um backup independente.
 *   manifest() já descreve tudo o que uma futura exportação/restauração precisa.
 */
final class OndaVault {
  interface Listener {void send(JSONObject message);}
  private static final String PREFS="onda_vault";
  private final Context context;
  private final Listener listener;
  private final ExecutorService worker=Executors.newSingleThreadExecutor();
  private final AtomicBoolean cancelled=new AtomicBoolean();

  OndaVault(Context c,Listener l){context=c.getApplicationContext();listener=l;}

  static File directory(Context c){return new File(c.getFilesDir(),"vault");}
  private static SharedPreferences prefs(Context c){return c.getSharedPreferences(PREFS,Context.MODE_PRIVATE);}
  static JSONObject entry(Context c,String id){
    if(!MainActivity.validId(id))return null;
    String raw=prefs(c).getString(id,null);if(raw==null)return null;
    try{return new JSONObject(raw);}catch(JSONException e){return null;}
  }
  /** The private copy for a library entry, only if it is complete on disk. */
  static File file(Context c,String id){
    JSONObject entry=entry(c,id);if(entry==null)return null;
    String blob=entry.optString("blob");if(!VaultPolicy.validBlobName(blob))return null;
    File f=new File(directory(c),blob);
    return f.isFile()&&f.length()==entry.optLong("size",-1)?f:null;
  }
  static boolean has(Context c,String id){return file(c,id)!=null;}

  static JSONObject report(Context c){
    JSONObject out=new JSONObject();
    try{
      JSONArray ids=new JSONArray();Set<String> blobs=new HashSet<>();long bytes=0;
      for(Map.Entry<String,?> e:prefs(c).getAll().entrySet()){
        if(file(c,e.getKey())==null)continue;ids.put(e.getKey());
        JSONObject entry=entry(c,e.getKey());if(entry!=null&&blobs.add(entry.optString("blob")))bytes+=entry.optLong("size");
      }
      out.put("count",ids.length()).put("bytes",bytes).put("files",blobs.size()).put("ids",ids).put("usable",directoryUsable(c));
    }catch(JSONException ignored){}
    return out;
  }
  private static long directoryUsable(Context c){File d=directory(c);return (d.isDirectory()?d:c.getFilesDir()).getUsableSpace();}

  /** Everything a future export/restore needs: id, hash, size, original name and format. */
  static JSONArray manifest(Context c){
    JSONArray out=new JSONArray();
    for(String id:prefs(c).getAll().keySet()){JSONObject entry=entry(c,id);if(entry!=null&&file(c,id)!=null)try{out.put(new JSONObject(entry.toString()).put("id",id));}catch(JSONException ignored){}}
    return out;
  }

  void cancel(){cancelled.set(true);}
  void close(){cancelled.set(true);worker.shutdownNow();}

  private void emit(String request,String type,Object... pairs){
    try{JSONObject o=new JSONObject().put("requestId",request).put("type",type);for(int i=0;i<pairs.length;i+=2)o.put((String)pairs[i],pairs[i+1]);listener.send(o);}catch(JSONException ignored){}
  }

  /** Copies each chosen library entry. Started only by the user. */
  void save(String request,JSONArray tracks){
    cancelled.set(false);
    worker.execute(()->{
      int saved=0,already=0,failed=0;JSONArray errors=new JSONArray();
      for(int i=0;i<tracks.length();i++){
        JSONObject track=tracks.optJSONObject(i);String id=track==null?"":track.optString("id");
        if(cancelled.get()){emit(request,"done","saved",saved,"already",already,"failed",failed,"cancelled",true,"errors",errors,"report",report(context));return;}
        emit(request,"progress","done",i,"total",tracks.length(),"title",track==null?"":track.optString("title"));
        if(!MainActivity.validId(id)){failed++;continue;}
        if(has(context,id)){already++;continue;}
        try{copy(id,track);saved++;}
        catch(IOException|JSONException|RuntimeException e){failed++;errors.put(failure(id,e));}
      }
      emit(request,"done","saved",saved,"already",already,"failed",failed,"cancelled",false,"errors",errors,"report",report(context));
    });
  }

  private static JSONObject failure(String id,Exception e){
    JSONObject o=new JSONObject();
    try{o.put("id",id).put("message",e.getMessage()==null?"Não foi possível copiar.":e.getMessage());}catch(JSONException ignored){}
    return o;
  }

  private InputStream open(String id,long[] size)throws IOException{
    Uri original=NativeMusicFiles.uri(context,id);
    if(original!=null){
      size[0]=-1;
      try(android.content.res.AssetFileDescriptor fd=context.getContentResolver().openAssetFileDescriptor(original,"r")){if(fd!=null)size[0]=fd.getLength();}catch(Exception ignored){}
      InputStream in=context.getContentResolver().openInputStream(original);
      if(in==null)throw new FileNotFoundException("O arquivo original está sem acesso.");
      return in;
    }
    File legacy=MainActivity.musicFile(context,id);
    if(legacy.isFile()){size[0]=legacy.length();return new FileInputStream(legacy);}
    throw new FileNotFoundException("O arquivo original está sem acesso. Reconecte o cartão ou localize a música.");
  }

  private void copy(String id,JSONObject track)throws IOException,JSONException{
    File dir=directory(context);
    if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Não foi possível criar o Onda Vault.");
    long[] size={-1};
    File temporary=new File(dir,".tmp-"+id);
    try(InputStream in=open(id,size)){
      if(!VaultPolicy.hasRoom(dir.getUsableSpace(),size[0]))throw new IOException("Espaço insuficiente no aparelho.");
      MessageDigest sha;try{sha=MessageDigest.getInstance("SHA-256");}catch(Exception e){throw new IOException("SHA-256 indisponível.");}
      long written=0;byte[] buffer=new byte[64*1024];
      try(FileOutputStream raw=new FileOutputStream(temporary);OutputStream out=new BufferedOutputStream(raw,256*1024)){
        for(int n;(n=in.read(buffer))!=-1;){
          if(cancelled.get())throw new InterruptedIOException("Cancelado.");
          out.write(buffer,0,n);sha.update(buffer,0,n);written+=n;
          if((written&(32L*1024*1024-1))<n&&!VaultPolicy.hasRoom(dir.getUsableSpace(),0))throw new IOException("Espaço insuficiente no aparelho.");
        }
        out.flush();raw.getFD().sync();
      }
      if(!VaultPolicy.completeCopy(size[0],written))throw new IOException("A cópia ficou incompleta. O original foi preservado.");
      String hash=VaultPolicy.hex(sha.digest()),blob=VaultPolicy.blobName(hash);
      File target=new File(dir,blob);
      if(target.isFile()&&target.length()==written){if(!temporary.delete())temporary.deleteOnExit();}
      else if(!temporary.renameTo(target))throw new IOException("Não foi possível concluir a cópia.");
      JSONObject entry=new JSONObject().put("blob",blob).put("sha256",hash).put("size",written).put("savedAt",System.currentTimeMillis())
        .put("fileName",track.optString("fileName")).put("format",track.optString("format")).put("title",track.optString("title")).put("artist",track.optString("artist"));
      if(!prefs(context).edit().putString(id,entry.toString()).commit())throw new IOException("Não foi possível registrar a cópia.");
    }finally{if(temporary.exists()&&!temporary.delete())temporary.deleteOnExit();}
  }

  /** Removes only the private copies. Originals and library entries are untouched. */
  static JSONObject remove(Context c,JSONArray ids){
    SharedPreferences.Editor edit=prefs(c).edit();Set<String> touched=new HashSet<>();Set<String> removing=new HashSet<>();
    for(int i=0;i<ids.length();i++){String id=ids.optString(i);JSONObject entry=entry(c,id);if(entry==null)continue;removing.add(id);touched.add(entry.optString("blob"));edit.remove(id);}
    edit.commit();
    for(String blob:touched){
      int references=0;
      for(String id:prefs(c).getAll().keySet()){JSONObject entry=entry(c,id);if(entry!=null&&blob.equals(entry.optString("blob")))references++;}
      if(VaultPolicy.validBlobName(blob)&&VaultPolicy.deleteBlob(references))new File(directory(c),blob).delete();
    }
    return report(c);
  }
  static void forget(Context c,String id){if(MainActivity.validId(id))remove(c,new JSONArray().put(id));}

  /** Leftovers from an interrupted copy are cleaned at startup. */
  static void cleanTemporary(Context c){File[] files=directory(c).listFiles();if(files!=null)for(File f:files)if(f.getName().startsWith(".tmp-"))f.delete();}
}
