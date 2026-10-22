package com.interbus.ondaplayer;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Local preferences are authoritative even without an Activity or a running service. */
final class DspConfigStore {
  private static final String PREFS="onda_audio_lab",KEY="config";
  static DspConfig clean(JSONObject value){
    if(value==null)return DspConfig.preset("flat",false);
    boolean enabled=value.optBoolean("enabled",false);
    String preset=value.optString("preset","custom");
    // A named preset is applied only when gains are absent; edited gains always win.
    JSONArray input=value.optJSONArray("gains");
    if(input==null&&DspConfig.knownPreset(preset))return DspConfig.preset(preset,enabled);
    double[] gains=new double[10];for(int i=0;i<10;i++)gains[i]=input!=null?input.optDouble(i,0):0;
    return new DspConfig(enabled,gains,value.optDouble("bassDb",0),preset);
  }
  static DspConfig read(Context context){
    String saved=context.getSharedPreferences(PREFS,0).getString(KEY,null);
    if(saved!=null)try{return clean(new JSONObject(saved));}catch(JSONException ignored){}
    // Offer the old curve as the initial values, without enabling the experimental backend.
    JSONObject legacy=NativeEqualizer.read(context);double[] gains=new double[10];
    JSONArray old=legacy.optJSONArray("gains");for(int i=0;i<10;i++)gains[i]=old!=null?old.optDouble(i,0):0;
    return new DspConfig(false,gains,0,"custom");
  }
  static void save(Context context,DspConfig config){context.getSharedPreferences(PREFS,0).edit().putString(KEY,json(config).toString()).apply();}
  static JSONObject json(DspConfig config){
    JSONObject out=new JSONObject();JSONArray gains=new JSONArray();
    try{for(double gain:config.gains())gains.put(gain);out.put("version",1).put("enabled",config.enabled).put("gains",gains).put("bassDb",config.bassDb).put("preset",config.preset);}catch(JSONException ignored){}
    return out;
  }
  static String snapshot(Context context,AudioLabBackend backend){
    DspConfig config=backend!=null?backend.config():read(context);JSONObject out=json(config);
    try{
      out.put("backend","onda-pcm").put("status",backend!=null?backend.status:config.enabled?"PENDING":"OFF")
        .put("processing",backend!=null&&backend.processing).put("bands",backend!=null?backend.appliedBands:0)
        .put("activeFilters",backend!=null?backend.appliedFilters:0).put("headroomDb",backend!=null?backend.headroomDb:0)
        .put("sampleRate",backend!=null?backend.sampleRate:0).put("revision",backend!=null?backend.appliedRevision:0)
        .put("processedFrames",backend!=null?backend.processedFrames:0).put("pcmBits",16);
    }catch(JSONException ignored){}
    return out.toString();
  }
}
