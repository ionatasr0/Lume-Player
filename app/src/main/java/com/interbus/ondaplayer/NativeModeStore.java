package com.interbus.ondaplayer;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.List;
import org.json.*;

/**
 * 0.14.2.1 — mudanças feitas pela notificação (Aleatório e Favoritar) enquanto o app pode estar fechado.
 * O app é a fonte das favoritas e da ordem da fila; aqui fica só o que a notificação mudou, até o app ler.
 */
final class NativeModeStore {
  private NativeModeStore(){}
  private static SharedPreferences prefs(Context context){return context.getSharedPreferences("onda_native_modes",Context.MODE_PRIVATE);}

  static void shuffle(Context context,boolean on,List<String> order){
    JSONArray ids=new JSONArray();for(String id:order)ids.put(id);
    prefs(context).edit().putBoolean("pending",true).putBoolean("shuffle_changed",true).putBoolean("shuffle",on).putString("order",ids.toString()).apply();
  }
  static void favorite(Context context,String id,boolean favorite){
    if(!MainActivity.validId(id))return;
    SharedPreferences p=prefs(context);
    try{
      JSONObject changes=new JSONObject(p.getString("favorites","{}"));
      changes.put(id,favorite);
      p.edit().putBoolean("pending",true).putString("favorites",changes.toString()).apply();
    }catch(JSONException ignored){}
  }
  static boolean pending(Context context){return prefs(context).getBoolean("pending",false);}

  /**
   * Entrega ao app o que mudou pela notificação e limpa a pendência.
   * {shuffle, order:[ids originais], queue:[ids na ordem atual], favorites:{id:true|false}}
   */
  static String consume(Context context,String queueJson){
    SharedPreferences p=prefs(context);
    if(!p.getBoolean("pending",false))return "{}";
    try{
      JSONObject out=new JSONObject();
      if(p.getBoolean("shuffle_changed",false)){
        out.put("shuffle",p.getBoolean("shuffle",false)).put("order",new JSONArray(p.getString("order","[]")));
        JSONArray queue=new JSONArray(queueJson==null?"[]":queueJson),ids=new JSONArray();
        for(int i=0;i<queue.length();i++){JSONObject item=queue.optJSONObject(i);if(item!=null)ids.put(item.optString("id"));}
        out.put("queue",ids);
      }
      out.put("favorites",new JSONObject(p.getString("favorites","{}")));
      p.edit().putBoolean("pending",false).putBoolean("shuffle_changed",false).remove("favorites").apply();
      return out.toString();
    }catch(JSONException e){p.edit().putBoolean("pending",false).remove("favorites").apply();return "{}";}
  }
}
