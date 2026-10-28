package com.interbus.ondaplayer

/** Kotlin port of the approved local LRC/display rules, including pauses and enhanced timestamps. */
internal object PlayerLyrics {
    data class Line(val time:Long?,val text:String,val rest:Long?=null,val gap:Boolean=false)
    private val stamp=Regex("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?]")
    private fun clean(value:String)=value.replace(Regex("<\\d{1,3}:\\d{2}(?:[.:]\\d{1,3})?>")," ")
        .replace(Regex("\\s*(?:\\.\\s*){2,}|\\s*…+\\s*")," ").replace(Regex("^[\\s.·•\\-–—~_]+|[\\s.·•\\-–—~_]+$"),"").replace(Regex("\\s{2,}")," ").trim()
    private fun pause(value:String)=!Regex("[\\p{L}\\p{N}]").containsMatchIn(value)
    fun parse(input:String):List<Line>{
        if(input.isBlank()||input.length>128000)return emptyList()
        val text=input.removePrefix("\uFEFF").replace("\r\n","\n").replace('\r','\n')
        val offset=Regex("(?im)^\\s*\\[offset:\\s*([+-]?\\d+)\\s*]\\s*$").findAll(text).lastOrNull()?.groupValues?.get(1)?.toLongOrNull()?.coerceIn(-3600000,3600000)?:0L
        val timed=mutableListOf<Line>();val plain=mutableListOf<Line>()
        for(raw in text.lineSequence().take(5000)){
            if(raw.matches(Regex("(?i)\\s*\\[(?:ar|al|ti|au|by|re|ve|length|offset):.*]\\s*")))continue
            val times=mutableListOf<Long>();var end=0
            for(m in stamp.findAll(raw)){
                if(raw.substring(end,m.range.first).isNotBlank()||m.groupValues[2].toInt()>=60)break
                val fraction=m.groupValues[3].padEnd(3,'0').take(3).toLongOrNull()?:0L
                times.add((m.groupValues[1].toLong()*60000+m.groupValues[2].toLong()*1000+fraction-offset).coerceAtLeast(0));end=m.range.last+1
            }
            val words=clean(if(times.isNotEmpty())raw.substring(end) else raw)
            val value=if(pause(words))"" else words
            if(times.isEmpty())plain.add(Line(null,value,gap=value.isEmpty())) else for(at in times)if(timed.size<5000)timed.add(Line(at,value))
        }
        val out=mutableListOf<Line>()
        if(timed.isNotEmpty())for(line in timed.sortedBy{it.time}){
            if(line.text.isEmpty()){val last=out.lastOrNull();if(last!=null&&last.rest==null&&line.time!!>last.time!!)out[out.lastIndex]=last.copy(rest=line.time)}else out.add(line)
        }else for(line in plain){if(!line.gap)out.add(line) else if(out.isNotEmpty()&&!out.last().gap)out.add(line)}
        while(out.lastOrNull()?.gap==true)out.removeAt(out.lastIndex)
        return out
    }
    fun active(lines:List<Line>,position:Long):Int{if(lines.firstOrNull()?.time==null)return -1;var low=0;var high=lines.size;while(low<high){val mid=(low+high)/2;if(lines[mid].time!!<=position)low=mid+1 else high=mid};return low-1}
}
