package com.interbus.ondaplayer

import kotlin.math.roundToInt
/** Same alpha/saturation-weighted average as android-ambient.js; caller samples once on IO. */
internal object PlayerArtworkPalette {
    fun average(pixels:IntArray):Int {
        var r=0.0;var g=0.0;var b=0.0;var weight=0.0
        for(pixel in pixels){
            val red=(pixel ushr 16) and 255;val green=(pixel ushr 8) and 255;val blue=pixel and 255
            val w=((pixel ushr 24) and 255)/255.0*(1+(maxOf(red,green,blue)-minOf(red,green,blue))/96.0)
            r+=red*w;g+=green*w;b+=blue*w;weight+=w
        }
        return if(weight==0.0)0xff000000.toInt() else 0xff000000.toInt() or ((r/weight).roundToInt() shl 16) or ((g/weight).roundToInt() shl 8) or (b/weight).roundToInt()
    }
}
