package com.interbus.ondaplayer;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;

/** Device presets are separate from live configuration/A/B. Import validates before any mutation. */
final class DspPresetStore {
  private static final int MAX=24;
  static synchronized String command(Context context,String operation,String payload){
    try{
      if(payload!=null&&payload.length()>20000)throw new IllegalArgumentException("Preset muito grande.");
      SharedPreferences prefs=context.getSharedPreferences("onda_audio_lab",0);
      JSONArray list=new JSONArray(prefs.getString("userPresets","[]"));
      JSONObject input=new JSONObject(payload==null?"{}":payload);
      if("save".equals(operation)){
        String name=input.optString("name","").trim();
        if(name.isEmpty()||name.length()>40)throw new IllegalArgumentException("Use um nome de 1 a 40 caracteres.");
        if(list.length()>=MAX)throw new IllegalArgumentException("Limite de 24 presets. Remova um antes de salvar.");
        JSONObject source=input.optJSONObject("settings");
        if(source==null)throw new IllegalArgumentException("Configuração ausente.");
        DspConfig config=DspConfigStore.clean(source);
        if(!config.pro)throw new IllegalArgumentException("Este gerenciador aceita presets do Pro.");
        list.put(new JSONObject().put("id",java.util.UUID.randomUUID().toString()).put("name",name).put("settings",DspConfigStore.json(config.withEnabled(false))));
        prefs.edit().putString("userPresets",list.toString()).apply();
      }else if("delete".equals(operation)){
        JSONArray next=new JSONArray();String id=input.optString("id");
        for(int i=0;i<list.length();i++)if(!id.equals(list.getJSONObject(i).getString("id")))next.put(list.get(i));
        list=next;prefs.edit().putString("userPresets",list.toString()).apply();
      }else if(!"list".equals(operation))throw new IllegalArgumentException("Operação de preset inválida.");
      return new JSONObject().put("presets",list).toString();
    }catch(Exception e){try{return new JSONObject().put("error",e instanceof IllegalArgumentException?e.getMessage():"Não foi possível ler os presets.").toString();}catch(Exception ignored){return "{}";}}
  }
}
