package com.interbus.ondaplayer;

import android.content.*;
import android.database.Cursor;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.database.sqlite.*;
import android.os.SystemClock;
import org.json.*;
import java.util.*;

/** Explorer-only data. Never writes the music library or audio files. All calls run on workers. */
final class ExplorerRepository extends SQLiteOpenHelper {
  private final Map<String,Long> fresh=new HashMap<>();
  private final Context context;
  private final ContentObserver observer=new ContentObserver(new Handler(Looper.getMainLooper())){@Override public void onChange(boolean self){invalidate();}};
  ExplorerRepository(Context context){super(context,"onda-explorer.db",null,1);this.context=context.getApplicationContext();this.context.getContentResolver().registerContentObserver(Uri.parse("content://media"),true,observer);}
  synchronized void invalidate(){fresh.clear();}
  @Override public synchronized void close(){context.getContentResolver().unregisterContentObserver(observer);super.close();}

  @Override public void onCreate(SQLiteDatabase db){
    db.execSQL("CREATE TABLE listings(folder TEXT PRIMARY KEY,payload TEXT NOT NULL,stamp INTEGER NOT NULL)");
    db.execSQL("CREATE TABLE saved(folder TEXT PRIMARY KEY,payload TEXT NOT NULL)");
  }
  @Override public void onUpgrade(SQLiteDatabase db,int from,int to){}
  static String key(JSONObject location)throws JSONException{
    JSONObject canonical=new JSONObject();List<String> keys=new ArrayList<>();Iterator<String> it=location.keys();while(it.hasNext()){String k=it.next();if(!k.startsWith("_"))keys.add(k);}Collections.sort(keys);for(String k:keys)canonical.put(k,location.get(k));return canonical.toString();
  }
  synchronized JSONArray cached(JSONObject location)throws JSONException{
    String key=key(location);Long stamp=fresh.get(key);
    // Disk snapshots survive for diagnostics/rebuilds, but a new process must revalidate the provider.
    if(stamp==null||SystemClock.elapsedRealtime()-stamp>15000)return null;
    try(Cursor c=getReadableDatabase().rawQuery("SELECT payload FROM listings WHERE folder=?",new String[]{key})){return c.moveToFirst()?new JSONArray(c.getString(0)):null;}
  }
  synchronized void cache(JSONObject location,JSONArray items)throws JSONException{
    String key=key(location);fresh.remove(key);if(items.length()>5000||items.toString().length()>2_000_000)return;
    SQLiteDatabase db=getWritableDatabase();ContentValues v=new ContentValues();v.put("folder",key);v.put("payload",items.toString());v.put("stamp",System.currentTimeMillis());db.insertWithOnConflict("listings",null,v,SQLiteDatabase.CONFLICT_REPLACE);fresh.put(key,SystemClock.elapsedRealtime());
    db.execSQL("DELETE FROM listings WHERE folder NOT IN (SELECT folder FROM listings ORDER BY stamp DESC LIMIT 8)");
    if(fresh.size()>8){fresh.clear();fresh.put(key,SystemClock.elapsedRealtime());}
  }
  synchronized JSONArray saved()throws JSONException{
    JSONArray result=new JSONArray();try(Cursor c=getReadableDatabase().rawQuery("SELECT payload FROM saved ORDER BY rowid",null)){while(c.moveToNext())result.put(new JSONObject(c.getString(0)));}return result;
  }
  synchronized JSONArray change(String action,JSONObject item)throws JSONException{
    SQLiteDatabase db=getWritableDatabase();String key=key(item.getJSONObject("location"));
    if("remove".equals(action))db.delete("saved","folder=?",new String[]{key});
    else if("save".equals(action)||"pin".equals(action)){
      boolean included="save".equals(action);
      if(!included)try(Cursor existing=db.rawQuery("SELECT payload FROM saved WHERE folder=?",new String[]{key})){if(existing.moveToFirst())included=new JSONObject(existing.getString(0)).optBoolean("included",true);}
      JSONObject record=new JSONObject().put("name",item.optString("name","Pasta")).put("location",new JSONObject(key)).put("pinned",item.optBoolean("pinned")).put("included",included);
      if(item.has("trail"))record.put("trail",item.getJSONArray("trail"));
      ContentValues v=new ContentValues();v.put("folder",key);v.put("payload",record.toString());db.insertWithOnConflict("saved",null,v,SQLiteDatabase.CONFLICT_REPLACE);
    }else throw new IllegalArgumentException("Unknown folder action");
    return saved();
  }
}
