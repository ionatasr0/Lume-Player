package com.interbus.ondaplayer;

import android.net.Uri;
import android.os.SystemClock;
import android.webkit.WebResourceResponse;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.JSONObject;

/** A bounded, read-only MusicBrainz client for the trusted bundled WebView.
 * It accepts semantic operations, never arbitrary URLs. No account or cookies. */
final class OnlineCatalog {
  interface Connections { HttpURLConnection open(String url) throws IOException; }
  private final Connections connections;
  OnlineCatalog(){this(url->(HttpURLConnection)new URL(url).openConnection());}
  OnlineCatalog(Connections connections){this.connections=connections;}
  private static final String ROOT="https://musicbrainz.org/ws/2/";
  private static final int MAX_BYTES=2*1024*1024;
  private static final long TTL=5*60*1000L;
  private long nextRequest,backoff;
  private static final class CachedResponse { final byte[] data; final long at; CachedResponse(byte[] data){this.data=data;at=SystemClock.elapsedRealtime();} }
  private final LinkedHashMap<String,CachedResponse> cache=new LinkedHashMap<String,CachedResponse>(32,.75f,true){
    @Override protected boolean removeEldestEntry(Map.Entry<String,CachedResponse> entry){return size()>24;}
  };
  static String endpoint(Uri uri) throws IOException {
    String op=uri.getQueryParameter("op"),kind=uri.getQueryParameter("kind"),id=uri.getQueryParameter("id");
    int offset=0;
    try{String raw=uri.getQueryParameter("offset");if(raw!=null)offset=Integer.parseInt(raw);}catch(NumberFormatException e){throw new IOException("Consulta inválida.");}
    if(offset<0||offset>1000||offset%20!=0)throw new IOException("Página inválida.");
    String page="&limit=20&offset="+offset+"&fmt=json";
    if("search".equals(op)){
      if(!Arrays.asList("recording","artist","release-group").contains(kind))throw new IOException("Tipo inválido.");
      String query=uri.getQueryParameter("q");if(query==null||query.trim().length()<2||query.length()>120)throw new IOException("Digite de 2 a 120 caracteres.");
      // Treat input as a literal phrase, not Lucene query syntax.
      query="\""+query.trim().replace("\\","\\\\").replace("\"","\\\"")+"\"";
      return ROOT+kind+"?query="+URLEncoder.encode(query,"UTF-8")+page;
    }
    if(id==null||!id.matches("[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}"))throw new IOException("Identificador inválido.");
    if("artist".equals(op))return ROOT+"release-group?artist="+id+"&type=album&inc=artist-credits"+page;
    if("album".equals(op))return ROOT+"release?release-group="+id+"&inc=artist-credits"+page;
    if("release".equals(op))return ROOT+"release/"+id+"?inc=recordings+artist-credits&fmt=json";
    if("recording".equals(op))return ROOT+"recording/"+id+"?inc=artists+releases&fmt=json";
    throw new IOException("Operação inválida.");
  }
  WebResourceResponse handle(Uri uri){
    try{return response(200,read(endpoint(uri)));}
    catch(Exception e){return response(503,error(e.getMessage()));}
  }
  private static byte[] error(String message){
    try{return new JSONObject().put("error",message==null?"Catálogo indisponível. Tente novamente.":message).toString().getBytes(StandardCharsets.UTF_8);}
    catch(Exception ignored){return "{}".getBytes(StandardCharsets.UTF_8);}
  }
  private static WebResourceResponse response(int status,byte[] data){
    Map<String,String> headers=new HashMap<>();headers.put("Cache-Control","no-store");headers.put("X-Content-Type-Options","nosniff");
    return new WebResourceResponse("application/json","UTF-8",status,status==200?"OK":"Service Unavailable",headers,new ByteArrayInputStream(data));
  }
  private synchronized byte[] read(String url) throws IOException {
    long now=SystemClock.elapsedRealtime();CachedResponse hit=cache.get(url);
    if(hit!=null&&now-hit.at<TTL)return hit.data;
    if(now<backoff)throw new IOException("Catálogo ocupado. Aguarde um minuto e tente novamente.");
    long wait=nextRequest-now;
    if(wait>0)try{Thread.sleep(wait);}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IOException("Consulta cancelada.");}
    nextRequest=SystemClock.elapsedRealtime()+1100;
    HttpURLConnection connection=connections.open(url);
    connection.setConnectTimeout(8000);connection.setReadTimeout(10000);connection.setInstanceFollowRedirects(false);
    connection.setRequestProperty("User-Agent","OndaAPI/0.1.0-alpha (https://github.com/ionatasr0/Onda-Player)");
    connection.setRequestProperty("Accept","application/json");
    try{
      int status=connection.getResponseCode();
      if(status==429||status==503){backoff=SystemClock.elapsedRealtime()+60000;throw new IOException("Catálogo ocupado. Aguarde um minuto e tente novamente.");}
      if(status!=200)throw new IOException("Catálogo indisponível ("+status+"). Tente novamente.");
      try(InputStream input=connection.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
        byte[] buffer=new byte[8192];int size;
        while((size=input.read(buffer))!=-1){if(out.size()+size>MAX_BYTES)throw new IOException("Resposta muito grande.");out.write(buffer,0,size);}
        byte[] data=out.toByteArray();cache.put(url,new CachedResponse(data));return data;
      }
    }catch(SocketTimeoutException e){throw new IOException("A conexão demorou demais. Tente novamente.");}
    catch(UnknownHostException e){throw new IOException("Sem conexão com o catálogo. Confira a internet.");}
    finally{connection.disconnect();}
  }
}
