package com.interbus.ondaplayer;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Version 3 adds optional room/crossfeed; v1/v2 default to dry. Retains the version-1 Lab curve and independently persists two complete Pro snapshots. */
final class DspConfigStore {
  private static final String PREFS="onda_audio_lab",KEY="config";
  static DspConfig clean(JSONObject value){
    if(value==null)return DspConfig.preset("flat",false);
    if(value.optInt("version",1)>3)throw new IllegalArgumentException("Configuração de uma versão futura.");
    boolean enabled=value.optBoolean("enabled",false),pro=value.optBoolean("pro",false),experimental=value.optBoolean("experimental64",false);
    String preset=value.optString("preset","custom");JSONArray input=value.optJSONArray("gains");
    double bass=value.optDouble("bassDb",0),preamp=value.optDouble("preampDb",0);
    if(pro&&"parametric".equals(value.optString("mode"))){
      JSONArray list=value.optJSONArray("filters");int count=list!=null?list.length():0;
      if(count>DspConfig.MAX_FILTERS)throw new IllegalArgumentException("Máximo de 64 filtros.");
      DspConfig.Band[] filters=new DspConfig.Band[count];
      for(int i=0;i<count;i++){
        JSONObject band=list.optJSONObject(i);if(band==null)throw new IllegalArgumentException("Filtro inválido.");
        String type=band.optString("type","peak");if(!"peak".equals(type)&&!"lowShelf".equals(type)&&!"highShelf".equals(type))throw new IllegalArgumentException("Tipo de filtro não suportado.");
        filters[i]=new DspConfig.Band(type,band.optDouble("frequency",1000),band.optDouble("gain",0),band.optDouble("q",1),band.optBoolean("enabled",true));
      }
      return effects(DspConfig.parametric(enabled,filters,bass,preamp,experimental),value);
    }
    int count=pro?value.optInt("bandCount",16):10;
    if(count!=10&&count!=16&&count!=31&&count!=64)throw new IllegalArgumentException("Resolução de EQ não suportada.");
    double[] gains=new double[count];for(int i=0;i<count;i++)gains[i]=input!=null?input.optDouble(i,0):0;
    if(pro)return effects(DspConfig.graphic(enabled,count,gains,bass,preamp,experimental),value);
    if(input==null&&DspConfig.knownPreset(preset))return DspConfig.preset(preset,enabled);
    return new DspConfig(enabled,gains,bass,preset);
  }
  private static DspConfig effects(DspConfig config,JSONObject value){
    JSONObject fx=value.optJSONObject("effects");return config.withEffects(fx!=null?fx.optDouble("reverb",0):0,fx!=null?fx.optDouble("crossfeed",0):0);
  }
  static DspConfig read(Context context){
    String saved=context.getSharedPreferences(PREFS,0).getString(KEY,null);
    if(saved!=null)try{return clean(new JSONObject(saved));}catch(JSONException|IllegalArgumentException ignored){return DspConfig.preset("flat",false);}
    JSONObject legacy=NativeEqualizer.read(context);double[] gains=new double[10];JSONArray old=legacy.optJSONArray("gains");
    for(int i=0;i<10;i++)gains[i]=old!=null?old.optDouble(i,0):0;
    return new DspConfig(false,gains,0,"custom");
  }
  static void save(Context context,DspConfig config){context.getSharedPreferences(PREFS,0).edit().putString(KEY,json(config).toString()).apply();}
  private static String slot(String value){if(!"A".equals(value)&&!"B".equals(value))throw new IllegalArgumentException("Memória A/B inválida.");return value;}
  static DspConfig readSlot(Context context,String slot){
    String raw=context.getSharedPreferences(PREFS,0).getString("pro"+slot(slot),null);
    if(raw!=null)try{return clean(new JSONObject(raw));}catch(JSONException|IllegalArgumentException ignored){}
    return DspConfig.graphic(false,16,null,0,0,false);
  }
  /** Validate before mutation; all related preferences are committed by one editor transaction. */
  static DspConfig command(Context context,JSONObject command){
    SharedPreferences preferences=context.getSharedPreferences(PREFS,0);
    String active=preferences.getString("activeSlot","A"),op=command.optString("operation","configure");DspConfig current=read(context),next;
    SharedPreferences.Editor edit=preferences.edit();
    switch(op){
      case "basic":{
        String raw=preferences.getString("lab",null);
        try{next=raw!=null?clean(new JSONObject(raw)):DspConfig.preset("flat",false);}catch(JSONException|IllegalArgumentException e){next=DspConfig.preset("flat",false);}
        next=next.withEnabled(false);break;
      }
      case "select":active=slot(command.optString("slot"));next=readSlot(context,active).withEnabled(current.enabled);if(!current.pro)edit.putString("lab",json(current).toString());edit.putString("activeSlot",active);break;
      case "copy":{
        String target=slot(command.optString("slot"));if(!current.pro)throw new IllegalArgumentException("Abra o Pro antes de copiar A/B.");
        edit.putString("pro"+target,json(current).toString());edit.apply();return current;
      }
      case "configure":next=clean(command.optJSONObject("settings"));
        if(!current.pro&&next.pro)edit.putString("lab",json(current).toString());
        if(!next.pro)edit.putString("lab",json(next).toString());break;
      default:throw new IllegalArgumentException("Comando Audio Lab não suportado.");
    }
    edit.putString(KEY,json(next).toString());if(next.pro)edit.putString("pro"+active,json(next).toString());edit.apply();return next;
  }
  static JSONObject json(DspConfig config){
    JSONObject out=new JSONObject();JSONArray gains=new JSONArray(),filters=new JSONArray();
    try{
      for(int i=0;i<config.size();i++){
        DspConfig.Band b=config.band(i);gains.put(b.gain);
        filters.put(new JSONObject().put("type",b.type).put("frequency",b.frequency).put("gain",b.gain).put("q",b.q).put("enabled",b.enabled));
      }
      out.put("effects",new JSONObject().put("reverb",config.reverb).put("crossfeed",config.crossfeed));
      out.put("version",3).put("pro",config.pro).put("mode",config.mode).put("bandCount",config.size()).put("enabled",config.enabled).put("gains",gains)
        .put("filters",filters).put("bassDb",config.bassDb).put("preampDb",config.preampDb).put("experimental64",config.experimental64).put("preset",config.preset);
    }catch(JSONException ignored){}
    return out;
  }
  static String snapshot(Context context,AudioLabBackend backend){
    DspConfig config=backend!=null?backend.config():read(context);JSONObject out=json(config);
    try{
      out.put("backend","onda-pcm").put("status",backend!=null?backend.status:config.enabled?"PENDING":"OFF")
        .put("processing",backend!=null&&backend.processing).put("bands",backend!=null?backend.appliedBands:0)
        .put("activeFilters",backend!=null?backend.appliedFilters:0).put("headroomDb",backend!=null?backend.headroomDb:0)
        .put("sampleRate",backend!=null?backend.sampleRate:0).put("revision",backend!=null?backend.appliedRevision:0)
        .put("processedFrames",backend!=null?backend.processedFrames:0).put("pcmBits",16)
        .put("activeSlot",context.getSharedPreferences(PREFS,0).getString("activeSlot","A"))
        .put("slots",new JSONObject().put("A",json(readSlot(context,"A"))).put("B",json(readSlot(context,"B"))));
    }catch(JSONException ignored){}
    return out.toString();
  }
  static String errorSnapshot(Context context,AudioLabBackend backend,String error){
    try{return new JSONObject(snapshot(context,backend)).put("requestError",error).toString();}catch(JSONException ignored){return snapshot(context,backend);}
  }
}
