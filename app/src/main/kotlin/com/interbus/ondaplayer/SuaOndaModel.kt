package com.interbus.ondaplayer

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.NumberFormat
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class SuaSong(val id:String,val title:String,val artist:String,val ms:Long,val plays:Long,val at:Long=0)
internal data class SuaRank(val name:String,val track:String,val ms:Long,val plays:Long,val artist:String="")
internal data class SuaBar(val label:String,val ms:Long,val current:Boolean,val height:Float)
internal data class SuaOndaReport(val period:String="month",val from:Int=0,val totalMs:Long=0,val plays:Long=0,val distinctTracks:Int=0,
    val allMs:Long=0,val tracks:List<SuaSong> = emptyList(),val artists:List<SuaRank> = emptyList(),val albums:List<SuaRank> = emptyList(),
    val history:List<SuaSong> = emptyList(),val series:Map<Int,Long> = emptyMap()) {
    companion object {
        fun read(raw:JSONObject):SuaOndaReport {
            check(raw.optString("error").isBlank()){"Não foi possível ler suas estatísticas."}
            fun songs(a:JSONArray?)=(0 until (a?.length()?:0)).mapNotNull{a?.optJSONObject(it)}.map{
                SuaSong(it.optString("id"),it.optString("title").ifBlank{"Música"},it.optString("artist"),it.optLong("ms").coerceAtLeast(0),it.optLong("plays").coerceAtLeast(0),it.optLong("at"))}
            fun ranks(a:JSONArray?)=(0 until (a?.length()?:0)).mapNotNull{a?.optJSONObject(it)}.map{
                SuaRank(it.optString("name"),it.optString("track"),it.optLong("ms").coerceAtLeast(0),it.optLong("plays").coerceAtLeast(0),it.optString("artist"))}
            val a=raw.optJSONArray("series")
            return SuaOndaReport(SuaOndaFormat.period(raw.optString("period")),raw.optInt("from"),raw.optLong("totalMs").coerceAtLeast(0),raw.optLong("plays").coerceAtLeast(0),raw.optInt("distinctTracks").coerceAtLeast(0),
                raw.optJSONObject("totals")?.optLong("all")?.coerceAtLeast(0)?:0,songs(raw.optJSONArray("tracks")),ranks(raw.optJSONArray("artists")),ranks(raw.optJSONArray("albums")),songs(raw.optJSONArray("history")),
                (0 until (a?.length()?:0)).mapNotNull{a?.optJSONObject(it)}.associate{it.optInt("key") to it.optLong("ms").coerceAtLeast(0)})
        }
    }
}

/** Same labels and local calendar buckets as android-sua-onda.js; no counting is performed here. */
internal object SuaOndaFormat {
    val periods=listOf("today" to "Hoje","week" to "Semana","month" to "Mês","year" to "Ano","all" to "Tudo")
    private val locale=Locale("pt","BR")
    fun period(value:String)=value.takeIf{p->periods.any{it.first==p}}?:"month"
    fun phrase(p:String)=when(p){"today"->"hoje";"week"->"nesta semana";"year"->"neste ano";"all"->"desde o começo";else->"neste mês"}
    fun number(n:Long)=NumberFormat.getIntegerInstance(locale).format(n)
    fun listening(ms:Long):String {
        val minutes=ms.coerceAtLeast(0)/60000
        if(minutes==0L)return if(ms>0)"menos de 1 minuto" else "0 minutos"
        val h=minutes/60;val m=minutes%60
        val hours=if(h>0)"${number(h)} ${if(h==1L)"hora" else "horas"}" else ""
        val mins=if(m>0)"$m ${if(m==1L)"minuto" else "minutos"}" else ""
        return listOf(hours,mins).filter{it.isNotEmpty()}.joinToString(" e ")
    }
    fun short(ms:Long):String {val m=ms.coerceAtLeast(0)/60000;return when{m<1->"< 1 min";m>=60->"${m/60} h ${(m%60).toString().padStart(2,'0')} min";else->"$m min"}}
    fun plays(n:Long)="${number(n)} ${if(n==1L)"reprodução" else "reproduções"}"
    fun ago(at:Long,now:Long=System.currentTimeMillis()):String {
        val minutes=kotlin.math.floor((now-at)/60000.0+.5).toLong()
        if(minutes<1)return "agora";if(minutes<60)return "há $minutes min"
        val hours=kotlin.math.floor(minutes/60.0+.5).toLong();if(hours<24)return "há $hours h"
        val days=kotlin.math.floor(hours/24.0+.5).toLong()
        return when{days==1L->"ontem";days<7->"há $days dias";else->Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d 'de' MMM",locale))}
    }
    fun bars(r:SuaOndaReport,now:LocalDate=LocalDate.now()):List<SuaBar> {
        fun key(d:LocalDate)=d.year*10000+d.monthValue*100+d.dayOfMonth
        fun day(d:LocalDate,label:String)=SuaBar(label,r.series[key(d)]?:0,d==now,0f)
        val months="JFMAMJJASOND"
        val raw=when(r.period){
            "week"->{val start=runCatching{LocalDate.of(r.from/10000,r.from/100%100,r.from%100)}.getOrElse{now.minusDays((now.dayOfWeek.value%7).toLong())};(0..6).map{val d=start.plusDays(it.toLong());day(d,"DSTQQSS"[d.dayOfWeek.value%7].toString())}}
            "month"->(1..now.dayOfMonth).map{day(now.withDayOfMonth(it),if(it==1||it%5==0)"$it" else "")}
            "year"->(1..now.monthValue).map{m->SuaBar(months[m-1].toString(),r.series.filterKeys{it/10000==now.year&&it/100%100==m}.values.sum(),m==now.monthValue,0f)}
            "all"->(11 downTo 0).map{val d=now.withDayOfMonth(1).minusMonths(it.toLong());SuaBar(months[d.monthValue-1].toString(),r.series[d.year*100+d.monthValue]?:0,it==0,0f)}
            else->emptyList()
        }
        val max=raw.maxOfOrNull{it.ms}?.coerceAtLeast(1)?:1
        return raw.map{it.copy(height=if(it.ms==0L)0f else (it.ms.toFloat()/max).coerceAtLeast(.04f))}
    }
}

internal data class SuaOndaData(val report:SuaOndaReport,val catalog:Map<String,JSONObject>,val playable:Set<String>)
/** Uses the original database and serialized writer. Opening a page never changes listening data. */
internal class SuaOndaRepository(private val context:Context) {
    fun read(period:String):SuaOndaData {
        val report=SuaOndaReport.read(ListeningStats.get(context).snapshot(SuaOndaFormat.period(period)))
        val catalog=PlayerLibraryStore.get(context).catalog().associateBy{it.optString("id")}.toMutableMap()
        val ids=(report.tracks.map{it.id}+report.history.map{it.id}+report.artists.map{it.track}+report.albums.map{it.track}).distinct()
        for(id in ids)if(MainActivity.validId(id)&&catalog[id]==null)NativeMusicFiles.record(context,id)?.let{catalog[id]=it}
        val playable=report.tracks.map{it.id}.filter{catalog[it]!=null&&MainActivity.hasPlayableTrack(context,it)}.toSet()
        return SuaOndaData(report,catalog.toMap(),playable)
    }
    fun clear(){check(ListeningStats.get(context).clearChecked(context)){"Não foi possível apagar o histórico. Tente novamente."}}
}
