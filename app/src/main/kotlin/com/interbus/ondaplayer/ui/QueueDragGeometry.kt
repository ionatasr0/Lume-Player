package com.interbus.ondaplayer.ui

import kotlin.math.roundToInt

internal object QueueDragGeometry {
    fun target(from:Int,delta:Float,rowHeight:Float,count:Int):Int =
        if(count==0)-1 else (from+(delta/rowHeight).roundToInt()).coerceIn(0,count-1)
    fun edgeVelocity(y:Float,height:Float,edge:Float,maxSpeed:Float):Float {
        val zone=edge.coerceAtMost(height/2)
        if(zone<=0)return 0f
        return when {
            y<zone -> -maxSpeed*((zone-y)/zone).coerceIn(0f,1f)
            y>height-zone -> maxSpeed*((y-height+zone)/zone).coerceIn(0f,1f)
            else -> 0f
        }
    }
}
