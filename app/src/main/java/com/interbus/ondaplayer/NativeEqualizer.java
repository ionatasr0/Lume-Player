package com.interbus.ondaplayer;

import android.content.Context;
import android.media.audiofx.AudioEffect;
import android.media.audiofx.DynamicsProcessing;
import android.media.audiofx.Equalizer;
import android.os.Build;
import org.json.*;

/** A session effect on the Media3 AudioTrack session. Never creates a player or starts audio. */
final class NativeEqualizer {
  private static final String PREFS="onda_equalizer",KEY="settings";
  private static volatile String live="";
  private final Context context;
  private JSONObject settings;
  private final float[] gains=new float[10];
  private boolean enabled,video,suspended;
  private int sessionId,bands;
  private Processor processor;
  private String status="waiting";

  NativeEqualizer(Context context){this.context=context;configure(read(context));}
  static JSONObject clean(JSONObject source){
    JSONObject result=new JSONObject();JSONArray values=new JSONArray(),input=source!=null?source.optJSONArray("gains"):null;
    try{
      for(int i=0;i<10;i++)values.put(EqualizerCurve.clean(input!=null?input.optDouble(i,0):0));
      result.put("version",1).put("enabled",source!=null&&source.optBoolean("enabled",false)).put("gains",values);
    }catch(JSONException ignored){}
    return result;
  }
  static JSONObject read(Context context){
    try{return clean(new JSONObject(context.getSharedPreferences(PREFS,0).getString(KEY,"{}")));}catch(Exception e){return clean(null);}
  }
  static void save(Context context,JSONObject value){context.getSharedPreferences(PREFS,0).edit().putString(KEY,clean(value).toString()).apply();}
  static String snapshot(Context context){
    if(PlaybackService.instance!=null&&!live.isEmpty())return live;
    JSONObject result=read(context);
    try{result.put("saved",context.getSharedPreferences(PREFS,0).contains(KEY)).put("status",result.optBoolean("enabled")?"waiting":"off").put("bands",0);}catch(JSONException ignored){}
    return result.toString();
  }
  void configure(JSONObject value){
    settings=clean(value);enabled=settings.optBoolean("enabled");
    for(int i=0;i<10;i++)gains[i]=(float)settings.optJSONArray("gains").optDouble(i,0);
    apply();
  }
  void attach(int id){if(id<=0||id==sessionId&&!video)return;detach();sessionId=id;video=false;apply();}
  void selectVideo(){detach();video=true;publish();}
  void detach(){if(processor!=null){processor.release();processor=null;}sessionId=0;bands=0;status="waiting";publish();}
  float volumeScale(){return enabled&&processor!=null&&processor.compatibility()?EqualizerCurve.linear(EqualizerCurve.headroom(gains)):1f;}
  void suspend(boolean value){if(suspended==value)return;suspended=value;apply();}
  private void apply(){
    if(suspended){if(processor!=null){processor.release();processor=null;}bands=0;status="audiolab";publish();return;}
    if(!enabled){if(processor!=null){processor.release();processor=null;}bands=0;status="off";publish();return;}
    if(sessionId<=0){status="waiting";publish();return;}
    try{
      if(processor==null){
        if(Build.VERSION.SDK_INT>=28)try{processor=new TenBand(sessionId);}catch(RuntimeException|LinkageError ignored){}
        if(processor==null)processor=new Compatible(sessionId);
      }
      processor.apply(gains);bands=processor.bands();status=processor.compatibility()?"compatibility":"active";
    }catch(RuntimeException|LinkageError error){
      boolean fallback=processor!=null&&!processor.compatibility();
      if(processor!=null)processor.release();processor=null;bands=0;status="unavailable";
      if(fallback)try{
        processor=new Compatible(sessionId);processor.apply(gains);bands=processor.bands();status="compatibility";
      }catch(RuntimeException|LinkageError ignored){if(processor!=null)processor.release();processor=null;bands=0;}
    }
    publish();
  }
  private void publish(){
    try{
      JSONObject result=new JSONObject(settings.toString()).put("saved",context.getSharedPreferences(PREFS,0).contains(KEY))
        .put("status",video?"video":suspended?"audiolab":enabled?status:"off").put("bands",bands).put("headroom",enabled?EqualizerCurve.headroom(gains):0);
      live=result.toString();MainActivity.publishEqualizer(live);
    }catch(JSONException ignored){}
  }
  private interface Processor {void apply(float[] values);void release();int bands();boolean compatibility();}
  // Isolated so Android 8 can load NativeEqualizer without resolving API 28 classes.
  @androidx.annotation.RequiresApi(28)
  private static final class TenBand implements Processor {
    private final DynamicsProcessing effect;
    TenBand(int session){
      DynamicsProcessing.Config config=new DynamicsProcessing.Config.Builder(DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,2,true,10,false,0,false,0,false)
        .setPreferredFrameDuration(46.4f).setPreEqAllChannelsTo(new DynamicsProcessing.Eq(true,true,10)).build();
      effect=new DynamicsProcessing(0,session,config);
    }
    public void apply(float[] values){
      effect.setInputGainAllChannelsTo(EqualizerCurve.headroom(values));
      for(int i=0;i<10;i++)effect.setPreEqBandAllChannelsTo(i,new DynamicsProcessing.EqBand(true,EqualizerCurve.cutoff(i),values[i]));
      if(effect.setEnabled(true)!=AudioEffect.SUCCESS)throw new IllegalStateException("Equalizer unavailable");
    }
    public void release(){try{effect.release();}catch(RuntimeException ignored){}}
    public int bands(){return 10;}
    public boolean compatibility(){return false;}
  }
  /** Older/vendor engines expose their real band count; the UI labels this mode. */
  private static final class Compatible implements Processor {
    private final Equalizer effect;
    Compatible(int session){effect=new Equalizer(0,session);}
    public void apply(float[] values){
      if(effect.getNumberOfBands()<1)throw new IllegalStateException("Equalizer unavailable");
      short[] range=effect.getBandLevelRange();
      for(short i=0;i<effect.getNumberOfBands();i++){
        int level=Math.round(EqualizerCurve.at(values,effect.getCenterFreq(i)/1000f)*100);
        effect.setBandLevel(i,(short)Math.max(range[0],Math.min(range[1],level)));
      }
      if(effect.setEnabled(true)!=AudioEffect.SUCCESS)throw new IllegalStateException("Equalizer unavailable");
    }
    public void release(){try{effect.release();}catch(RuntimeException ignored){}}
    public int bands(){return effect.getNumberOfBands();}
    public boolean compatibility(){return true;}
  }
}
