package com.interbus.ondaplayer

import android.content.Context
import org.json.JSONObject

/** Inclusion is separate from refreshing metadata of selected/existing tracks. */
internal class LibraryModeStore(private val context: Context) {
    private val prefs=context.getSharedPreferences("onda_library_mode",Context.MODE_PRIVATE)
    fun snapshot(): JSONObject=JSONObject().put("configured",prefs.contains("mode")).put("mode",prefs.getString("mode",""))
    fun mode(): String=prefs.getString("mode","") ?: ""
    fun choose(mode: String) {
        require(mode=="automatic"||mode=="manual")
        check(prefs.edit().putString("mode",mode).commit())
        if(mode=="automatic") check(NativeMusicFiles.setScope(context,"device"))
        check(context.getSharedPreferences("onda_library_engine",Context.MODE_PRIVATE).edit().putBoolean("deviceAutomatic",mode=="automatic").putBoolean("automatic",true).commit())
    }
    fun deviceAllowed(): Boolean=mode()!="manual"
}

internal object MiniGesturePolicy {
    @JvmStatic fun decide(dx: Double,dy: Double,elapsed: Double,width: Double): String {
        if(!dx.isFinite()||!dy.isFinite()||!elapsed.isFinite()||!width.isFinite())return ""
        val x=kotlin.math.abs(dx);val y=kotlin.math.abs(dy);val time=elapsed.coerceAtLeast(1.0)
        if(x>y*1.3 && (x>=maxOf(48.0,minOf(64.0,width*.22)) || x>=24 && x/time>=.45)) return if(dx<0)"next" else "previous"
        if(y>x*1.35 && y>=28 && (y>=72 || y/time>=.5))return if(dy>0)"hide" else "expand"
        return ""
    }
}
