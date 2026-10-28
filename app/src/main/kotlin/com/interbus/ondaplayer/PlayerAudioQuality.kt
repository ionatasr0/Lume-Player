package com.interbus.ondaplayer

import java.util.Locale
import org.json.JSONObject

/** File metadata only. The device output rate and a codec name cannot prove PCM bit depth. */
internal object PlayerAudioQuality {
    fun label(track:JSONObject):String=buildList{
        track.optString("format").uppercase(Locale.ROOT).takeIf{it.isNotBlank()}?.let{add(it)}
        val rate=track.optInt("sampleRate");if(rate in 8000..768000){
            val khz=rate/1000.0
            add((if(rate%1000==0)"${rate/1000}" else String.format(Locale.ROOT,"%.3f",khz).trimEnd('0').trimEnd('.'))+" kHz")
        }
        val bits=track.optInt("bitDepth");if(bits in 1..64)add("$bits bits")
    }.joinToString(" • ")
}

internal object PlayerLyricClock {
    fun position(start:Long,sampledAt:Long,now:Long,speed:Float,advancing:Boolean,duration:Long=0):Long {
        val elapsed=if(advancing&&sampledAt>0)(now-sampledAt).coerceIn(0,1500) else 0L
        val rate=speed.takeIf{it.isFinite()&&it>0}?.coerceIn(.25f,4f)?:1f
        val value=(start+(elapsed*rate).toLong()).coerceAtLeast(0)
        return if(duration>0)value.coerceAtMost(duration)else value
    }
}
