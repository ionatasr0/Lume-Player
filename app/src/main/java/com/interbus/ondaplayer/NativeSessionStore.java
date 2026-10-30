package com.interbus.ondaplayer;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.*;

/** A bookmark for the same native service. Reading never creates a service or plays audio. */
final class NativeSessionStore {
  private static SharedPreferences prefs(Context context){return context.getSharedPreferences("onda_native_session",Context.MODE_PRIVATE);}
  static final class State {
    JSONObject track;
    JSONArray queue=new JSONArray();
    String repeat="off",error="";
    long position,duration;
    float volume=.75f;
    boolean muted,playing,buffering,light,amoled,temporary;
  }
  static State read(Context context){
    SharedPreferences p=prefs(context);State state=new State();
    try{String json=p.getString("track","");if(!json.isEmpty())state.track=new JSONObject(json);state.queue=new JSONArray(p.getString("queue","[]"));}catch(JSONException ignored){}
    state.temporary=p.getBoolean("temporary",false);
    state.position=p.getLong("position",0);state.duration=p.getLong("duration",0);state.repeat=p.getString("repeat","off");
    state.volume=p.getFloat("volume",.75f);state.muted=p.getBoolean("muted",false);state.light="light".equals(theme(context));state.amoled="amoled".equals(theme(context));
    if(PlaybackService.instance!=null)try{
      JSONObject live=new JSONObject(PlaybackService.snapshot);
      if(live.optBoolean("temporary")||live.optString("id").startsWith(ExternalOpen.PREFIX)){
        JSONArray currentQueue=new JSONArray(PlaybackService.queueSnapshot);for(int i=0;i<currentQueue.length();i++){JSONObject item=currentQueue.optJSONObject(i);if(item!=null&&item.optString("id").equals(live.optString("id"))){state.track=item;state.queue=currentQueue;state.repeat=live.optString("repeat",state.repeat);break;}}
      }
      if(state.track==null)return state;
      if(state.track.optString("id").equals(live.optString("id"))){
        state.playing=live.optBoolean("playing");state.buffering=live.optBoolean("buffering");state.error=live.optString("error");
        state.position=(long)(live.optDouble("position")*1000);state.duration=(long)(live.optDouble("duration")*1000);
        state.volume=(float)live.optDouble("volume",state.volume);state.muted=live.optBoolean("muted",state.muted);
      }
    }catch(JSONException ignored){}
    return state;
  }
  static boolean available(Context context,JSONObject track){
    if(track==null||track.optBoolean("video")||!MainActivity.validId(track.optString("id")))return false;
    if(ExternalOpen.has(track.optString("id"))||restoreExternal(context,track.optString("id")))return true;
    return track.optBoolean("demo")?track.optString("asset").matches("audio/(orbita|horizonte|mare)\\.mp3"):(MainActivity.musicFile(context,track.optString("id")).isFile()||NativeMusicFiles.uri(context,track.optString("id"))!=null||OndaVault.has(context,track.optString("id")));
  }
  static void save(Context context,JSONObject track,JSONArray queue,String repeat,long position,long duration,float volume,boolean muted){save(context,track,queue,repeat,position,duration,volume,muted,false);}
  /**
   * Songs played from Pastas › No aparelho (ext- ids) are saved too, with what it takes to register them again,
   * so reopening the app comes back to the last song even when it never entered the library.
   */
  static void save(Context context,JSONObject track,JSONArray queue,String repeat,long position,long duration,float volume,boolean muted,boolean temporary){
    if(track==null)return;
    String trackId=track.optString("id");
    if(trackId.startsWith(ExternalOpen.PREFIX)&&ExternalOpen.describe(trackId)==null)return;
    SharedPreferences p=prefs(context);SharedPreferences.Editor edit=p.edit();
    JSONObject externals=new JSONObject();
    JSONArray durable=new JSONArray();for(int i=0;i<queue.length()&&i<2000;i++){JSONObject item=queue.optJSONObject(i);if(item==null)continue;String id=item.optString("id");
      if(id.startsWith(ExternalOpen.PREFIX)){JSONObject d=ExternalOpen.describe(id);if(d==null)continue;try{externals.put(id,d);}catch(JSONException ignored){}}
      durable.put(item);}
    if(trackId.startsWith(ExternalOpen.PREFIX))try{externals.put(trackId,ExternalOpen.describe(trackId));}catch(JSONException ignored){}
    String externalJson=externals.toString();
    if(!externalJson.equals(p.getString("externals","{}")))edit.putString("externals",externalJson);
    edit.putBoolean("temporary",temporary||trackId.startsWith(ExternalOpen.PREFIX));
    String trackJson=track.toString(),queueJson=durable.toString();
    if(!trackJson.equals(p.getString("track","")))edit.putString("track",trackJson);
    if(!queueJson.equals(p.getString("queue","[]")))edit.putString("queue",queueJson);
    edit.putString("repeat",repeat).putLong("position",Math.max(0,position)).putLong("duration",Math.max(0,duration)).putFloat("volume",volume).putBoolean("muted",muted).apply();
  }
  /** Registers a saved ext- song again (after a restart) if its file is still readable. */
  static boolean restoreExternal(Context context,String id){
    if(id==null||!id.startsWith(ExternalOpen.PREFIX))return false;
    try{return ExternalOpen.restore(context,id,new JSONObject(prefs(context).getString("externals","{}")).optJSONObject(id));}catch(JSONException e){return false;}
  }
  /** The saved queue with only the songs that can still play (ext- songs are registered again on the way). */
  static JSONArray restoredQueue(Context context,JSONArray queue){
    JSONArray out=new JSONArray();
    for(int i=0;i<queue.length();i++){JSONObject item=queue.optJSONObject(i);if(item==null)continue;String id=item.optString("id");
      if(!id.startsWith(ExternalOpen.PREFIX)||ExternalOpen.has(id)||restoreExternal(context,id))out.put(item);}
    return out;
  }
  static void selectVideo(Context context,JSONObject data){
    JSONObject track=data.optJSONObject("track");if(track==null||!track.optBoolean("video"))return;
    State old=read(context);JSONArray queue=data.optJSONArray("queue");
    save(context,track,queue!=null?queue:old.queue,data.optString("repeat",old.repeat),0,(long)(track.optDouble("duration")*1000),(float)data.optDouble("volume",old.volume),data.optBoolean("muted",old.muted));
  }
  static void saveVolume(Context context,float volume,boolean muted){prefs(context).edit().putFloat("volume",volume).putBoolean("muted",muted).apply();}
  static boolean setTheme(Context context,String theme){
    String next=OndaTheme.clean(theme);SharedPreferences p=prefs(context);
    if(next.equals(p.getString("theme","dark")))return false;p.edit().putString("theme",next).apply();return true;
  }
  static String theme(Context context){return prefs(context).getString("theme","dark");}
  static JSONObject listeningHistory(Context context){
    try{return new JSONObject(prefs(context).getString("listening_history","{\"version\":1,\"entries\":{}}"));}catch(JSONException e){return new JSONObject();}
  }
  /** Apagar histórico (Sua Onda): também esquece as "Últimas tocadas" deste aparelho. */
  static void clearListeningHistory(Context context){prefs(context).edit().remove("listening_history").commit();}
  static void recordListening(Context context,String id){
    if(!MainActivity.validId(id))return;
    try{
      JSONObject history=listeningHistory(context),entries=history.optJSONObject("entries");if(entries==null)entries=new JSONObject();
      JSONObject old=entries.optJSONObject(id);int count=old==null?0:old.optInt("count");
      entries.put(id,new JSONObject().put("count",Math.min(1000000,count+1)).put("lastPlayed",System.currentTimeMillis()));
      if(entries.length()>5000){String oldest=null;long at=Long.MAX_VALUE;java.util.Iterator<String> keys=entries.keys();while(keys.hasNext()){String key=keys.next();long time=entries.getJSONObject(key).optLong("lastPlayed");if(time<at){oldest=key;at=time;}}if(oldest!=null)entries.remove(oldest);}
      history.put("version",1).put("entries",entries);prefs(context).edit().putString("listening_history",history.toString()).apply();
    }catch(JSONException ignored){}
  }
  static String snapshot(Context context){
    State s=read(context);if(!available(context,s.track))return "{}";
    try{return new JSONObject().put("id",s.track.optString("id")).put("playing",false).put("buffering",false)
      .put("position",s.position/1000.0).put("duration",s.duration/1000.0).put("volume",s.volume).put("muted",s.muted)
      .put("video",false).put("repeat",s.repeat).put("error","").put("queue",restoredQueue(context,s.queue)).put("temporary",s.temporary).toString();}catch(JSONException e){return "{}";}
  }
}


