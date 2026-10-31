package com.interbus.ondaplayer

import android.animation.ValueAnimator
import android.view.View
import android.view.animation.DecelerateInterpolator
import org.json.JSONObject

/** Animate the content child, keeping the viewport and navigation cutout stationary. */
internal class NativeTabMotion {
    private var visible=false
    private var last=""
    fun update(content:View,active:Boolean,data:JSONObject?){
        val id=data?.optString("id").orEmpty()
        if(!active){content.animate().cancel();content.translationX=0f;content.alpha=1f;visible=false;return}
        if(!visible&&id.isNotBlank()&&id!=last&&data?.optBoolean("motion")==true&&ValueAnimator.areAnimatorsEnabled()){
            content.animate().cancel();last=id
            content.translationX=24*content.resources.displayMetrics.density*data.optInt("direction",1).coerceIn(-1,1)
            content.alpha=.88f
            content.animate().translationX(0f).alpha(1f).setDuration(data.optLong("duration",220).coerceIn(120,350)).setInterpolator(DecelerateInterpolator()).start()
        }
        visible=true
    }
}


/** Snapshot updates often change only labels or progress; unchanged bounds must not force a new layout pass. */
internal fun applyNativeViewport(view:View,width:Int,height:Int,left:Int,top:Int){
    val current=view.layoutParams as? android.widget.FrameLayout.LayoutParams
    if(current!=null&&current.width==width&&current.height==height&&current.leftMargin==left&&current.topMargin==top)return
    view.layoutParams=android.widget.FrameLayout.LayoutParams(width,height).apply{leftMargin=left;topMargin=top}
}
