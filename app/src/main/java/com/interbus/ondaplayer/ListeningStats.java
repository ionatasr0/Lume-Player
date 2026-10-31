package com.interbus.ondaplayer;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;

/**
 * Sua Onda — estatísticas pessoais de escuta, somente neste aparelho (SQLite local).
 * Nada é enviado para a internet. O PlaybackService informa o tempo ouvido e as reproduções válidas.
 */
final class ListeningStats {
  private static ListeningStats shared;
  private final Index index;
  private final ExecutorService writer=Executors.newSingleThreadExecutor();

  static synchronized ListeningStats get(Context c){if(shared==null)shared=new ListeningStats(c.getApplicationContext());return shared;}
  private ListeningStats(Context c){index=new Index(c);}

  private static final class Index extends SQLiteOpenHelper {
    Index(Context c){super(c,"onda-sua-onda.db",null,1);}
    @Override public void onCreate(SQLiteDatabase d){
      d.execSQL("CREATE TABLE plays(day INTEGER NOT NULL,track TEXT NOT NULL,ms INTEGER NOT NULL DEFAULT 0,plays INTEGER NOT NULL DEFAULT 0,PRIMARY KEY(day,track))");
      d.execSQL("CREATE TABLE tracks(track TEXT PRIMARY KEY,title TEXT NOT NULL DEFAULT '',artist TEXT NOT NULL DEFAULT '',album TEXT NOT NULL DEFAULT '',updated INTEGER NOT NULL DEFAULT 0)");
      d.execSQL("CREATE TABLE history(id INTEGER PRIMARY KEY AUTOINCREMENT,track TEXT NOT NULL,at INTEGER NOT NULL,ms INTEGER NOT NULL DEFAULT 0)");
      d.execSQL("CREATE INDEX history_at ON history(at)");
    }
    @Override public void onUpgrade(SQLiteDatabase d,int old,int current){}
  }

  static int today(){return day(Calendar.getInstance());}
  private static int day(Calendar c){return ListenPolicy.dayKey(c.get(Calendar.YEAR),c.get(Calendar.MONTH)+1,c.get(Calendar.DAY_OF_MONTH));}

  private static void rememberTrack(SQLiteDatabase db,JSONObject track){
    ContentValues v=new ContentValues();
    v.put("track",track.optString("id"));v.put("title",clip(track.optString("title"),200));v.put("artist",clip(track.optString("artist"),160));
    v.put("album",clip(track.optString("album"),200));v.put("updated",System.currentTimeMillis());
    db.insertWithOnConflict("tracks",null,v,SQLiteDatabase.CONFLICT_REPLACE);
  }
  private static String clip(String s,int max){return s==null?"":s.length()>max?s.substring(0,max):s;}

  /** Soma tempo ouvido (e, se for o caso, uma reprodução válida) no dia de hoje. */
  void add(JSONObject track,long ms,boolean countedPlay){
    if(track==null||track.optBoolean("demo")||!MainActivity.validId(track.optString("id")))return;
    if(ms<=0&&!countedPlay)return;
    final JSONObject snapshot;try{snapshot=new JSONObject(track.toString());}catch(JSONException e){return;}
    final int day=today();final long now=System.currentTimeMillis();
    writer.execute(()->{
      try{
        SQLiteDatabase db=index.getWritableDatabase();db.beginTransaction();
        try{
          rememberTrack(db,snapshot);String id=snapshot.optString("id");
          db.execSQL("INSERT OR IGNORE INTO plays(day,track,ms,plays) VALUES(?,?,0,0)",new Object[]{day,id}); // compatível com o SQLite do Android 8
          db.execSQL("UPDATE plays SET ms=ms+?,plays=plays+? WHERE day=? AND track=?",new Object[]{Math.max(0,ms),countedPlay?1:0,day,id});
          if(countedPlay){
            ContentValues h=new ContentValues();h.put("track",id);h.put("at",now);h.put("ms",Math.max(0,ms));db.insert("history",null,h);
            db.execSQL("DELETE FROM history WHERE id NOT IN (SELECT id FROM history ORDER BY at DESC LIMIT 5000)");
          }
          db.setTransactionSuccessful();
        }finally{db.endTransaction();}
      }catch(RuntimeException ignored){}
    });
  }

  /** Aguarda as gravações pendentes (usado ao encerrar o serviço). */
  void drain(){
    Future<?> done=writer.submit(()->{});
    try{done.get(2,TimeUnit.SECONDS);}catch(Exception ignored){}
  }

  /** Read behind pending writes on the I/O caller, never on the Android UI thread. */
  JSONObject snapshot(String period){
    Future<JSONObject> done=writer.submit(()->report(period));
    try{return done.get(5,TimeUnit.SECONDS);}
    catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException("Leitura interrompida",e);}
    catch(Exception e){throw new IllegalStateException("Não foi possível ler suas estatísticas",e);}
  }

  void clear(Context c){clearChecked(c);}
  boolean clearChecked(Context c){
    Future<?> done=writer.submit(()->{
      SQLiteDatabase db=index.getWritableDatabase();db.beginTransaction();
      try{db.execSQL("DELETE FROM plays");db.execSQL("DELETE FROM tracks");db.execSQL("DELETE FROM history");db.setTransactionSuccessful();}
      finally{db.endTransaction();}
    });
    try{done.get(5,TimeUnit.SECONDS);NativeSessionStore.clearListeningHistory(c);return true;}
    catch(InterruptedException e){Thread.currentThread().interrupt();return false;}
    catch(Exception e){return false;}
  }

  private static int[] range(String period){
    Calendar c=Calendar.getInstance();int end=day(c);
    switch(period){
      case "today":return new int[]{end,end};
      case "week":{Calendar s=(Calendar)c.clone();while(s.get(Calendar.DAY_OF_WEEK)!=s.getFirstDayOfWeek())s.add(Calendar.DAY_OF_MONTH,-1);return new int[]{day(s),end};}
      case "month":return new int[]{ListenPolicy.dayKey(c.get(Calendar.YEAR),c.get(Calendar.MONTH)+1,1),end};
      case "year":return new int[]{ListenPolicy.dayKey(c.get(Calendar.YEAR),1,1),end};
      default:return new int[]{0,99991231};
    }
  }
  private static long startMillis(int day){
    if(day<=0)return 0;Calendar c=Calendar.getInstance();c.clear();c.set(day/10000,(day/100)%100-1,day%100,0,0,0);return c.getTimeInMillis();
  }
  private static long sum(SQLiteDatabase db,int[] r){
    try(Cursor c=db.rawQuery("SELECT COALESCE(SUM(ms),0) FROM plays WHERE day BETWEEN ? AND ?",new String[]{String.valueOf(r[0]),String.valueOf(r[1])})){return c.moveToFirst()?c.getLong(0):0;}
  }

  /** Tudo o que a tela Sua Onda mostra para um período: totais, rankings, histórico e série. */
  JSONObject report(String requested){
    String period=Arrays.asList("today","week","month","year","all").contains(requested)?requested:"month";
    JSONObject out=new JSONObject();
    try{
      SQLiteDatabase db=index.getReadableDatabase();int[] r=range(period);String[] args={String.valueOf(r[0]),String.valueOf(r[1])};
      JSONObject totals=new JSONObject();for(String p:new String[]{"today","week","month","year","all"})totals.put(p,sum(db,range(p)));
      long totalMs=0,plays=0;
      List<JSONObject> tracks=new ArrayList<>();Map<String,JSONObject> artists=new LinkedHashMap<>(),albums=new LinkedHashMap<>();
      try(Cursor c=db.rawQuery("SELECT p.track,SUM(p.ms),SUM(p.plays),COALESCE(t.title,''),COALESCE(t.artist,''),COALESCE(t.album,'') FROM plays p LEFT JOIN tracks t ON t.track=p.track WHERE p.day BETWEEN ? AND ? GROUP BY p.track",args)){
        while(c.moveToNext()){
          String id=c.getString(0),artist=c.getString(4),album=c.getString(5);long ms=c.getLong(1),n=c.getLong(2);totalMs+=ms;plays+=n;
          JSONObject t=new JSONObject().put("id",id).put("ms",ms).put("plays",n).put("title",c.getString(3)).put("artist",artist).put("album",album);tracks.add(t);
          if(!artist.isEmpty()&&!"Artista desconhecido".equals(artist))accumulate(artists,artist,new JSONObject().put("name",artist),id,ms,n);
          if(!album.isEmpty()&&!"Seus arquivos".equals(album))accumulate(albums,album+"\u0000"+artist,new JSONObject().put("name",album).put("artist",artist),id,ms,n);
        }
      }
      Collections.sort(tracks,(a,b)->a.optLong("plays")!=b.optLong("plays")?Long.compare(b.optLong("plays"),a.optLong("plays")):Long.compare(b.optLong("ms"),a.optLong("ms")));
      out.put("period",period).put("from",r[0]).put("to",r[1]).put("totalMs",totalMs).put("plays",plays).put("totals",totals)
        .put("distinctTracks",tracks.size()).put("tracks",top(tracks,50)).put("artists",top(byTime(artists.values()),20)).put("albums",top(byTime(albums.values()),20));
      JSONArray history=new JSONArray();
      try(Cursor c=db.rawQuery("SELECT h.track,h.at,h.ms,COALESCE(t.title,''),COALESCE(t.artist,'') FROM history h LEFT JOIN tracks t ON t.track=h.track WHERE h.at>=? ORDER BY h.at DESC LIMIT 60",new String[]{String.valueOf(startMillis(r[0]))})){
        while(c.moveToNext())history.put(new JSONObject().put("id",c.getString(0)).put("at",c.getLong(1)).put("ms",c.getLong(2)).put("title",c.getString(3)).put("artist",c.getString(4)));
      }
      out.put("history",history);
      JSONArray series=new JSONArray();
      String grouping="all".equals(period)?"day/100":"day";
      try(Cursor c=db.rawQuery("SELECT "+grouping+" AS bucket,SUM(ms) FROM plays WHERE day BETWEEN ? AND ? GROUP BY bucket ORDER BY bucket DESC LIMIT 400",args)){
        while(c.moveToNext())series.put(new JSONObject().put("key",c.getLong(0)).put("ms",c.getLong(1)));
      }
      out.put("series",series).put("seriesUnit","all".equals(period)?"month":"day");
    }catch(JSONException|RuntimeException e){try{out.put("error","unavailable");}catch(JSONException ignored){}}
    return out;
  }
  private static void accumulate(Map<String,JSONObject> map,String key,JSONObject fresh,String track,long ms,long n)throws JSONException{
    JSONObject item=map.get(key);
    if(item==null){item=fresh.put("ms",0).put("plays",0).put("track",track).put("trackMs",-1);map.put(key,item);}
    item.put("ms",item.optLong("ms")+ms).put("plays",item.optLong("plays")+n);
    if(ms>item.optLong("trackMs"))item.put("track",track).put("trackMs",ms);
  }
  private static List<JSONObject> byTime(Collection<JSONObject> values){
    List<JSONObject> list=new ArrayList<>(values);
    Collections.sort(list,(a,b)->a.optLong("ms")!=b.optLong("ms")?Long.compare(b.optLong("ms"),a.optLong("ms")):Long.compare(b.optLong("plays"),a.optLong("plays")));
    return list;
  }
  private static JSONArray top(List<JSONObject> list,int limit){JSONArray out=new JSONArray();for(int i=0;i<list.size()&&i<limit;i++)out.put(list.get(i));return out;}
}

