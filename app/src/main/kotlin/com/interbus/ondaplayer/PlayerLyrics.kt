package com.interbus.ondaplayer

/** Offline LRC parsing; multiple timestamps and the standard global offset are supported. */
internal object PlayerLyrics {
    data class Line(val time:Long?,val text:String)
    private val stamp=Regex("\\[(\\d+):(\\d{2})(?:[.:](\\d{1,3}))?]")
    fun parse(text:String):List<Line> {
        val offset=Regex("\\[offset:([+-]?\\d+)]",RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0
        val timed=text.lineSequence().flatMap { raw ->
            val words=raw.replace(stamp,"").trim()
            stamp.findAll(raw).map { m ->
                val fraction=m.groupValues[3].padEnd(3,'0').take(3).toLongOrNull() ?: 0
                Line(((m.groupValues[1].toLongOrNull() ?: 0)*60000+(m.groupValues[2].toLongOrNull() ?: 0)*1000+fraction+offset).coerceAtLeast(0),words)
            }
        }.toList().sortedBy{it.time}
        return timed.ifEmpty{text.lines().filter{it.isNotBlank()&&!it.matches(Regex("\\[[a-zA-Z]+:.*]"))}.map{Line(null,it)}}
    }
    fun active(lines:List<Line>,position:Long):Int=lines.indexOfLast{it.time!=null&&it.time<=position}
}
