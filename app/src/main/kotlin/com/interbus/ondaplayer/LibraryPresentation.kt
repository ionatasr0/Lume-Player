package com.interbus.ondaplayer

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** Immutable UI projections. No database, scan, playlist persistence or playback authority. */
internal data class LibraryTile(
    val key:String,val kind:String,val title:String,val subtitle:String,val art:List<String>,
    val id:String="",val open:String="",val menu:String="",val play:String="",val star:String="",
    val count:String="",val label:String="",val favorite:Boolean=false,val empty:Boolean=false,
    val playing:Boolean=false,val disabled:Boolean=false,val duration:Int=0
)
internal data class LibraryControl(val label:String,val action:String,val key:String="",val count:String="")
internal data class LibrarySelect(val label:String,val action:String,val value:String,val options:List<Pair<String,String>>)
internal data class LibraryDetail(val title:String,val subtitle:String,val art:List<String>)
internal data class LibraryPresentation(
    val generation:Int,val hub:Boolean,val title:String,val summary:String,val filter:String,val query:String,
    val sort:String,val flac:Boolean,val colors:List<String>,val categories:List<LibraryControl>,val filters:List<LibraryControl>,
    val controls:List<LibraryControl>,val total:Int,val items:Map<Int,LibraryTile>,val bottomInset:Float,
    val search:String,val back:String,val create:String,val folders:String,val playlists:String,val empty:String,val swipe:Boolean,
    val selects:List<LibrarySelect> = emptyList(),val detail:LibraryDetail?=null,val session:String="",val searching:Boolean=false,
    val contentInset:Float=20f,val motion:Boolean=false
)
internal class LibraryPresentationModel:ViewModel(){
    companion object {const val PAGE_SIZE=80;const val MAX_TOTAL=200000}
    private val mutable=MutableStateFlow<LibraryPresentation?>(null)
    val state=mutable.asStateFlow()
    private var revision=-1
    private var session:String?=null
    private var anchorPage=0
    private val requested=mutableSetOf<Int>()
    fun submit(value:JSONObject):Boolean {
        val incoming=value.optString("session")
        if(session!=incoming){session=incoming;revision=-1;requested.clear();mutable.value=null}
        val next=value.getInt("revision");if(next<revision)return false
        require(value.getInt("version")==1);revision=next
        if(!value.getBoolean("active"))return true
        val generation=value.getInt("generation");val total=value.getInt("total")
        require(total in 0..MAX_TOTAL)
        val colors=value.getJSONArray("colors").strings();require(colors.size==9)
        val first=tiles(value.getJSONArray("items"));require(first.size<=PAGE_SIZE&&first.size<=total)
        val previous=mutable.value?.takeIf{it.generation==generation&&it.total==total}
        if(previous==null){requested.clear();anchorPage=0}
        mutable.value=LibraryPresentation(generation,value.getBoolean("hub"),value.getString("title"),value.getString("summary"),value.getString("filter"),value.optString("query"),value.optString("sort","recent"),value.optBoolean("flac"),colors,
            controls(value.getJSONArray("categories")),controls(value.getJSONArray("filters")),controls(value.getJSONArray("controls")),total,
            (previous?.items?:emptyMap())+first.mapIndexed{i,t->i to t},value.optDouble("bottomInset",24.0).toFloat().coerceIn(24f,2000f),
            value.optString("search"),value.optString("back"),value.optString("create"),value.optString("folders"),value.optString("playlists"),value.optString("empty"),value.optBoolean("swipe"),
            value.optJSONArray("selects")?.let{a->(0 until a.length()).map{i->a.getJSONObject(i).let{s->val opts=s.getJSONArray("options");LibrarySelect(s.getString("label"),s.getString("action"),s.getString("value"),(0 until opts.length()).map{j->opts.getJSONObject(j).let{o->o.getString("value") to o.getString("label")}})}}}?:emptyList(),
            value.optJSONObject("detail")?.let{LibraryDetail(it.getString("title"),it.getString("subtitle"),it.getJSONArray("art").strings())},incoming,value.optBoolean("searching"),
            value.optDouble("contentInset",20.0).toFloat().coerceIn(0f,40f),value.optBoolean("motion"))
        return true
    }
    fun page(value:JSONObject){
        val current=mutable.value?:return
        if(value.optString("session")!=current.session||value.getInt("generation")!=current.generation||value.getInt("total")!=current.total)return
        val offset=value.getInt("offset");require(offset>=0&&offset%PAGE_SIZE==0&&offset<current.total)
        val items=tiles(value.getJSONArray("items"));require(items.size==minOf(PAGE_SIZE,current.total-offset))
        // Keep the overview page and five pages around the viewport, even after a long scroll.
        val near=(anchorPage-2*PAGE_SIZE).coerceAtLeast(0) until anchorPage+3*PAGE_SIZE
        val merged=(current.items+items.mapIndexed{i,t->offset+i to t}).filterKeys{it<PAGE_SIZE||it in near}
        mutable.value=current.copy(items=merged)
        requested.remove(offset)
    }
    fun request(index:Int):Int? {
        val current=mutable.value?:return null
        if(index !in 0 until current.total)return null
        val offset=index/PAGE_SIZE*PAGE_SIZE
        anchorPage=offset
        if(current.items.containsKey(index))return null
        return offset.takeIf{requested.add(it)}
    }
    fun retryPage(offset:Int){requested.remove(offset)}
    private fun controls(a:JSONArray)=(0 until a.length()).map{a.getJSONObject(it).let{o->LibraryControl(o.getString("label"),o.getString("action"),o.optString("key"),o.optString("count"))}}
    private fun tiles(a:JSONArray):List<LibraryTile>{
        val result=(0 until a.length()).map{a.getJSONObject(it).let{o->
            val key=o.getString("key");require(key.isNotEmpty()&&key.length<=1024)
            val arts=o.getJSONArray("art").strings();require(arts.size<=4)
            LibraryTile(key,o.getString("kind"),o.getString("title"),o.getString("subtitle"),arts,o.optString("id"),o.optString("open"),o.optString("menu"),o.optString("play"),o.optString("star"),o.optString("count"),o.optString("label"),o.optBoolean("favorite"),o.optBoolean("empty"),o.optBoolean("playing"),o.optBoolean("disabled"),o.optDouble("duration").takeIf{it.isFinite()}?.toInt()?:0)
        }}
        require(result.map{it.key}.distinct().size==result.size)
        return result
    }
}
private fun JSONArray.strings()=(0 until length()).map{getString(it)}
