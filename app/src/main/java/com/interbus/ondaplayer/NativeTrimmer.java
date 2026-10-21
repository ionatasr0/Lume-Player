package com.interbus.ondaplayer;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.transformer.*;
import java.io.File;
import org.json.JSONObject;

/**
 * 0.14.2.4 — Cortar áudio. Recorta [início, fim] da música com o Media3 Transformer (AAC em .m4a)
 * e salva como música nova em Música/Onda. O arquivo original nunca é alterado.
 * Opcional: marca como toque e, com a permissão do sistema, define como toque do celular.
 */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class NativeTrimmer {
  interface Events{void emit(JSONObject event);}
  static final long MIN_MS=1000,MAX_MS=30*60*1000L;
  private final Activity activity;private final Events events;private final Handler main=new Handler(Looper.getMainLooper());
  private Transformer transformer;private String requestId;private File output;private Uri lastRingtone;
  NativeTrimmer(Activity activity,Events events){this.activity=activity;this.events=events;}

  /** Trecho válido: começa em 0 ou depois, fim depois do início, entre 1 s e 30 min. */
  static boolean validRange(long start,long end,long duration){
    if(start<0||end<=start)return false;long length=end-start;
    if(length<MIN_MS||length>MAX_MS)return false;
    return duration<=0||end<=duration+500;
  }

  void start(String id,JSONObject track,long start,long end,boolean ringtone,String name){
    if(transformer!=null){emit(id,"error","Aguarde o corte anterior terminar.",null);return;}
    if(!validRange(start,end,(long)(track.optDouble("duration",0)*1000))){emit(id,"error","Escolha um trecho entre 1 segundo e 30 minutos.",null);return;}
    if(MediaSaver.needsLegacyPermission(activity)){
      activity.requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE},44);
      emit(id,"error","Permita salvar músicas e toque em Salvar de novo.",null);return;
    }
    try{
      Uri source=OndaAudioController.sourceUri(activity,track);
      MediaItem item=new MediaItem.Builder().setUri(source).setClippingConfiguration(new MediaItem.ClippingConfiguration.Builder()
        .setStartPositionMs(start).setEndPositionMs(end).build()).build();
      EditedMediaItem edited=new EditedMediaItem.Builder(item).setRemoveVideo(true).build();
      File folder=new File(activity.getCacheDir(),"trim");if(!folder.isDirectory()&&!folder.mkdirs())throw new Exception();
      File[] old=folder.listFiles();if(old!=null)for(File file:old)file.delete();
      output=new File(folder,"corte.m4a");requestId=id;
      final String display=MediaSaver.safeName(name,"Trecho do Onda")+".m4a";
      transformer=new Transformer.Builder(activity).setAudioMimeType(MimeTypes.AUDIO_AAC).addListener(new Transformer.Listener(){
        @Override public void onCompleted(Composition composition,ExportResult result){finish(id,display,ringtone);}
        @Override public void onError(Composition composition,ExportResult result,ExportException error){
          transformer=null;emit(id,"error","O Android não conseguiu cortar esta música ("+error.getErrorCodeName()+").",null);
        }
      }).build();
      transformer.start(edited,output.getAbsolutePath());
      main.postDelayed(progress,300);emit(id,"progress","",new JSONObject().put("progress",0));
    }catch(Exception error){transformer=null;emit(id,"error","Esta música está sem acesso para cortar. Confira a permissão do arquivo.",null);}
  }
  private final Runnable progress=new Runnable(){@Override public void run(){
    if(transformer==null)return;
    ProgressHolder holder=new ProgressHolder();
    if(transformer.getProgress(holder)==Transformer.PROGRESS_STATE_AVAILABLE)try{emit(requestId,"progress","",new JSONObject().put("progress",holder.progress));}catch(Exception ignored){}
    main.postDelayed(this,300);
  }};
  private void finish(String id,String display,boolean ringtone){
    transformer=null;main.removeCallbacks(progress);
    new Thread(()->{
      try{
        Uri saved=MediaSaver.saveAudio(activity,output,display,"audio/mp4",ringtone);output.delete();
        boolean set=ringtone&&MediaSaver.setRingtone(activity,saved);if(ringtone&&!set)lastRingtone=saved;
        emit(id,"done",ringtone?(set?"ringtone-set":"ringtone-permission"):"",new JSONObject().put("name",display));
      }catch(Exception error){emit(id,"error","O trecho foi cortado, mas não deu para salvar em Música/Onda.",null);}
    },"onda-trim-save").start();
  }
  /** Depois de o usuário permitir "Alterar configurações do sistema": define o último trecho como toque. */
  void applyPendingRingtone(String id){
    if(lastRingtone==null){emit(id,"error","Corte um trecho com \"Também usar como toque\" primeiro.",null);return;}
    if(!Settings.System.canWrite(activity)){
      try{activity.startActivity(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,Uri.parse("package:"+activity.getPackageName())));}catch(Exception ignored){}
      emit(id,"ringtone-permission","",null);return;
    }
    if(MediaSaver.setRingtone(activity,lastRingtone)){lastRingtone=null;emit(id,"ringtone-set","",null);}
  }
  void cancel(){if(transformer!=null){transformer.cancel();transformer=null;}main.removeCallbacks(progress);if(output!=null)output.delete();}
  private void emit(String id,String type,String message,JSONObject extra){
    try{JSONObject event=extra!=null?extra:new JSONObject();event.put("requestId",id).put("type",type).put("message",message==null?"":message);events.emit(event);}catch(Exception ignored){}
  }
}
