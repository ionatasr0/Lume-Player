package com.interbus.ondaplayer

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Native playlist authority. Legacy IndexedDB is retained as an import/rollback backup. */
internal class PlayerLibraryStore private constructor(context:Context):SQLiteOpenHelper(context,"onda_player_library.db",null,1) {
    companion object {
        @Volatile private var instance:PlayerLibraryStore?=null
        @JvmStatic fun get(context:Context)=instance?:synchronized(this){instance?:PlayerLibraryStore(context.applicationContext).also{instance=it}}
    }
    private val androidContext=context.applicationContext
    @Volatile var revision=0L;private set
    @Volatile private var cachedCatalog:List<JSONObject>?=null
    override fun onCreate(db:SQLiteDatabase){
        db.execSQL("CREATE TABLE meta (id TEXT PRIMARY KEY,value TEXT NOT NULL)")
        for(table in listOf("playlists","staging","catalog"))db.execSQL("CREATE TABLE $table (id TEXT PRIMARY KEY,value TEXT NOT NULL)")
    }
    override fun onUpgrade(db:SQLiteDatabase,old:Int,new:Int)=Unit
    private fun meta(key:String):String=readableDatabase.query("meta",arrayOf("value"),"id=?",arrayOf(key),null,null,null).use{if(it.moveToFirst())it.getString(0) else ""}
    private fun meta(key:String,value:String){writableDatabase.insertWithOnConflict("meta",null,ContentValues().apply{put("id",key);put("value",value)},SQLiteDatabase.CONFLICT_REPLACE)}
    private fun write(table:String,row:JSONObject){writableDatabase.insertOrThrow(table,null,ContentValues().apply{put("id",row.getString("id"));put("value",row.toString())})}
    private fun replace(table:String,row:JSONObject){check(writableDatabase.insertWithOnConflict(table,null,ContentValues().apply{put("id",row.getString("id"));put("value",row.toString())},SQLiteDatabase.CONFLICT_REPLACE)!=-1L){"Não foi possível guardar os dados."}}
    private fun row(table:String,id:String):JSONObject?=readableDatabase.query(table,arrayOf("value"),"id=?",arrayOf(id),null,null,null).use{if(it.moveToFirst())JSONObject(it.getString(0)) else null}
    private fun rows(table:String)=readableDatabase.query(table,arrayOf("value"),null,null,null,null,"rowid").use{c->buildList{while(c.moveToNext())add(JSONObject(c.getString(0)))}}
    @Synchronized fun ready()=meta("ready")=="1"
    @Synchronized fun catalog():List<JSONObject> = cachedCatalog?:rows("catalog").also{cachedCatalog=it}
    @Synchronized fun track(id:String):JSONObject? = catalog().firstOrNull{it.optString("id")==id}?.let{JSONObject(it.toString())}
    /** Temporary Explorer/open-with rows are presentation metadata, never durable playlist identities. */
    @Synchronized fun playlistCatalog():List<JSONObject> = catalog().filterNot{
        it.optBoolean("preview")||it.optBoolean("external")||it.optString("id").let{id->id.startsWith(ExternalOpen.PREFIX)&&!NativeMusicFiles.referenced(androidContext,id)}
    }
    @Synchronized fun playlists():List<JSONObject> = if(ready())rows("playlists") else emptyList()
    @Synchronized fun playlist(id:String):JSONObject? = if(ready())row("playlists",id) else null
    /** Editor writes are atomic with their imported track metadata. A deleted playlist is never recreated. */
    @Synchronized fun savePlaylist(record:JSONObject,original:JSONObject?,tracks:List<JSONObject>):JSONObject {
        check(ready()){"Aguarde a importação das playlists da biblioteca."}
        val input=clean(record)
        val saved=transaction {
            val old=row("playlists",input.getString("id"))
            checkVersion(old,original)
            input.put("nativeRevision",(old?.optLong("nativeRevision")?:0)+1)
            for(track in tracks){
                require(MainActivity.validId(track.optString("id")))
                replace("catalog",JSONObject(track.toString()).put("nativePlaylistImport",true))
            }
            replace("playlists",input)
            JSONObject(input.toString())
        }
        cachedCatalog=null;revision++;PlaybackSignal.bump()
        return saved
    }
    @Synchronized fun deletePlaylist(original:JSONObject) {
        check(ready())
        transaction {val id=original.getString("id");checkVersion(row("playlists",id),original);writableDatabase.delete("playlists","id=?",arrayOf(id))}
        revision++;PlaybackSignal.bump()
    }
    private fun checkVersion(current:JSONObject?,original:JSONObject?) {
        check(if(original==null)current==null else current!=null&&current.optString("id")==original.optString("id")&&current.optLong("nativeRevision")==original.optLong("nativeRevision")){
            "Esta playlist mudou ou foi excluída. Reabra antes de salvar."
        }
    }
    private fun clean(input:JSONObject):JSONObject {
        val id=input.optString("id");require(id.isNotBlank()&&id.length<=200&&!id.contains('\u0000'))
        val name=input.optString("name").trim().take(80);require(name.isNotBlank())
        val out=JSONObject(input.toString()).put("id",id).put("name",name)
        val ids=input.optJSONArray("trackIds")?:JSONArray();val seen=linkedSetOf<String>()
        for(i in 0 until ids.length())if(ids.opt(i) is String)seen.add(ids.getString(i))
        out.put("trackIds",JSONArray(seen.toList()))
        val cover=out.optString("coverData");require(cover.length<=10*1024*1024&&(cover.isEmpty()||cover.matches(Regex("data:image/(jpeg|png|webp|gif|avif);base64,[A-Za-z0-9+/=\\r\\n]+"))))
        out.remove("cover")
        return out
    }
    private inline fun <T> transaction(block:()->T):T {val db=writableDatabase;db.beginTransaction();try{val value=block();db.setTransactionSuccessful();return value}finally{db.endTransaction()}}
    @Synchronized fun command(operation:String,raw:String):String = try {
        require(raw.length<=12*1024*1024);val data=JSONObject(raw)
        val out=JSONObject().put("ok",true)
        when(operation){
            "status"->out.put("ready",ready())
            "begin"->{if(!ready()){require(data.optInt("count") in 0..20000);transaction{writableDatabase.delete("staging",null,null);meta("expected",data.optInt("count").toString());meta("migration",data.getString("token"))}};out.put("ready",ready())}
            "import"->{if(!ready()){require(data.getString("token")==meta("migration"));write("staging",clean(data.getJSONObject("record")))}}
            "commit"->{if(!ready()){require(data.getString("token")==meta("migration"));transaction{
                val expected=meta("expected").toInt();val count=android.database.DatabaseUtils.queryNumEntries(readableDatabase,"staging").toInt();require(count==expected)
                writableDatabase.execSQL("INSERT OR REPLACE INTO playlists SELECT id,value FROM staging")
                meta("ready","1");writableDatabase.delete("staging",null,null)
            };revision++;PlaybackSignal.bump()};out.put("ready",ready())}
            "list"->{require(ready());val list=playlists();val offset=data.optInt("offset").coerceAtLeast(0);val limit=data.optInt("limit",20).coerceIn(1,100);out.put("records",JSONArray(list.drop(offset).take(limit))).put("more",offset+limit<list.size).put("revision",revision)}
            "native-tracks"->{val list=catalog().filter{it.optBoolean("nativePlaylistImport")};val offset=data.optInt("offset").coerceAtLeast(0);val limit=data.optInt("limit",100).coerceIn(1,100);out.put("records",JSONArray(list.drop(offset).take(limit))).put("more",offset+limit<list.size)}
            "put"->{require(ready());val input=clean(data.getJSONObject("record"));val old=row("playlists",input.getString("id"));if(old!=null)require(input.optLong("nativeRevision",0)==old.optLong("nativeRevision",0)){"Esta playlist mudou. Reabra antes de salvar."};input.put("nativeRevision",(old?.optLong("nativeRevision")?:0)+1);replace("playlists",input);revision++;PlaybackSignal.bump();out.put("record",input)}
            "delete"->{require(ready());writableDatabase.delete("playlists","id=?",arrayOf(data.getString("id")));revision++;PlaybackSignal.bump()}
            "add"->{require(ready());transaction{
                val id=data.optString("id");val existing=if(id.isNotBlank())row("playlists",id) else null
                require(id.isBlank()||existing!=null){"Playlist não encontrada."}
                val record=existing?:JSONObject().put("id",UUID.randomUUID().toString()).put("name",data.getString("name")).put("trackIds",JSONArray()).put("createdAt",System.currentTimeMillis())
                val ids=record.optJSONArray("trackIds")?:JSONArray();var trackId=data.getString("trackId")
                if(trackId.startsWith(ExternalOpen.PREFIX)&&!NativeMusicFiles.referenced(androidContext,trackId)){
                    val uri=ExternalOpen.uri(trackId)?.toString()?:track(trackId)?.optJSONObject("nativeSource")?.optString("uri")
                    val permanent=uri?.takeIf{it.isNotBlank()}?.let{source->playlistCatalog().firstOrNull{it.optJSONObject("nativeSource")?.optString("uri")==source}}
                    check(permanent!=null){"Adicione esta faixa à Biblioteca em Pastas antes de guardá-la na playlist."}
                    trackId=permanent.getString("id")
                }
                if((0 until ids.length()).none{ids.optString(it)==trackId})ids.put(trackId)
                record.put("trackIds",ids).put("updatedAt",System.currentTimeMillis()).put("nativeRevision",record.optLong("nativeRevision",0)+1)
                replace("playlists",clean(record));out.put("record",record)
            };revision++;PlaybackSignal.bump()}
            "remove-track"->{require(ready());val id=data.getString("id");transaction{for(p in playlists()){
                val ids=p.optJSONArray("trackIds")?:JSONArray();val keep=(0 until ids.length()).map{ids.getString(it)}.filter{it!=id}
                if(keep.size!=ids.length()){p.put("trackIds",JSONArray(keep)).put("nativeRevision",p.optLong("nativeRevision",0)+1);replace("playlists",p)}
            }};revision++;PlaybackSignal.bump()}
            "lyrics-import"->{val prefs=androidContext.getSharedPreferences("onda_native_lyrics_ui",0);if(!prefs.getBoolean("imported",false)){val editor=prefs.edit();val shifts=data.optJSONObject("shifts")?:JSONObject();for(id in shifts.keys().asSequence().take(500)){val shift=shifts.optDouble(id,0.0);if(MainActivity.validId(id)&&shift.isFinite())editor.putFloat("shift:"+id,(kotlin.math.round(shift.coerceIn(-10.0,10.0)*10)/10).toFloat())};editor.putBoolean("imported",true).commit()}}
            "track-patch"->{val id=data.getString("id");val existing=row("catalog",id)?:JSONObject().put("id",id);for(field in listOf("track","file")){val patch=data.optJSONObject(field);if(patch!=null)for(k in patch.keys())existing.put(k,patch.opt(k))};if(data.optBoolean("deleted")){writableDatabase.delete("catalog","id=?",arrayOf(id));command("remove-track",JSONObject().put("id",id).toString())}else replace("catalog",existing);cachedCatalog=null;revision++;PlaybackSignal.bump()}
            "catalog"->{val records=data.getJSONArray("records");require(records.length()<=50000);val owned=rows("catalog").filter{it.optBoolean("nativePlaylistImport")}.associateBy{it.getString("id")};transaction{
                writableDatabase.delete("catalog",null,null)
                for(r in owned.values)replace("catalog",r)
                for(i in 0 until records.length()){val r=JSONObject(records.getJSONObject(i).toString());if(MainActivity.validId(r.optString("id"))&&!r.optBoolean("video")){if(r.optString("id") in owned)r.put("nativePlaylistImport",true);replace("catalog",r)}}
            };cachedCatalog=null;revision++;PlaybackSignal.bump()}
            else->error("Operação inválida")
        };out.toString()
    }catch(e:Exception){JSONObject().put("ok",false).put("message",e.message?:"Não foi possível atualizar as playlists. Os dados anteriores foram preservados.").toString()}
}


