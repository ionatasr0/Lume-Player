package com.interbus.ondaplayer

import android.graphics.*
import android.util.Base64
import android.util.LruCache
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.security.MessageDigest

internal enum class BackdropIntensity(val saturation: Float,val brightness: Float) { SOFT(1.12f,.92f),BALANCED(1.48f,1.04f),INTENSE(1.88f,1.13f) }
internal data class BackdropRaster(val bytes: ByteArray,val accent: IntArray)

/** Finite-size CPU raster, prepared once per artwork revision, never during a playback tick/frame. */
internal object BackdropProcessor {
    fun render(input: Bitmap,intensity: BackdropIntensity): BackdropRaster {
        val size=128
        val bitmap=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(bitmap);canvas.drawColor(Color.BLACK)
        val scale=maxOf(size.toFloat()/input.width,size.toFloat()/input.height)*1.28f
        val width=input.width*scale;val height=input.height*scale
        val saturation=ColorMatrix().apply { setSaturation(intensity.saturation) }
        val light=intensity.brightness;val brightness=ColorMatrix(floatArrayOf(light,0f,0f,0f,4f,0f,light,0f,0f,4f,0f,0f,light,0f,4f,0f,0f,0f,1f,0f))
        saturation.postConcat(brightness)
        val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { colorFilter=ColorMatrixColorFilter(saturation) }
        canvas.drawBitmap(input,null,RectF((size-width)/2,(size-height)/2,(size+width)/2,(size+height)/2),paint)
        var pixels=IntArray(size*size);bitmap.getPixels(pixels,0,size,0,0,size,size)
        val accent=accent(pixels)
        repeat(3){pixels=blur(pixels,size,9)}
        bitmap.setPixels(pixels,0,size,0,0,size,size)
        return try { val bytes=ByteArrayOutputStream();bitmap.compress(Bitmap.CompressFormat.JPEG,86,bytes);BackdropRaster(bytes.toByteArray(),accent) }finally{bitmap.recycle()}
    }
    internal fun accent(pixels: IntArray): IntArray {
        var red=0.0;var green=0.0;var blue=0.0;var total=0.0
        for(p in pixels){val r=Color.red(p);val g=Color.green(p);val b=Color.blue(p);val chroma=maxOf(r,g,b)-minOf(r,g,b);val weight=(.3+chroma/48.0)*(Color.alpha(p)/255.0);red+=r*weight;green+=g*weight;blue+=b*weight;total+=weight}
        return if(total==0.0)intArrayOf(24,24,24) else intArrayOf((red/total).toInt(),(green/total).toInt(),(blue/total).toInt())
    }
    /** Separable sliding-window blur, O(width*height), clamped edges avoid black fringes. */
    private fun blur(input: IntArray,size: Int,radius: Int): IntArray {
        val temp=IntArray(input.size);val output=IntArray(input.size);val window=radius*2+1
        fun pass(source: IntArray,target: IntArray,vertical: Boolean){
            for(line in 0 until size){
                fun index(pos: Int)=if(vertical)pos.coerceIn(0,size-1)*size+line else line*size+pos.coerceIn(0,size-1)
                var r=0;var g=0;var b=0
                for(k in -radius..radius){val p=source[index(k)];r+=Color.red(p);g+=Color.green(p);b+=Color.blue(p)}
                for(pos in 0 until size){target[index(pos)]=Color.rgb(r/window,g/window,b/window);val add=source[index(pos+radius+1)];val remove=source[index(pos-radius)];r+=Color.red(add)-Color.red(remove);g+=Color.green(add)-Color.green(remove);b+=Color.blue(add)-Color.blue(remove)}
            }
        }
        pass(input,temp,false);pass(temp,output,true);return output
    }
}

internal class AdaptiveBackdrop(private val events: Events) {
    fun interface Events { fun send(event: JSONObject) }
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private var pending: Job?=null
    private val cache=object: LruCache<String,BackdropRaster>(2*1024*1024){override fun sizeOf(key: String,value: BackdropRaster)=value.bytes.size}
    fun prepare(request: String,data: String,level: String) {
        pending?.cancel()
        pending=scope.launch {
            try {
                val result=withContext(Dispatchers.Default){
                    require(data.startsWith("data:image/")&&data.length<=400000)
                    val bytes=Base64.decode(data.substringAfter(','),Base64.DEFAULT)
                    val intensity=BackdropIntensity.entries.firstOrNull { it.name.equals(level,true) } ?: BackdropIntensity.INTENSE
                    val key=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it.toInt() and 255)}+intensity.name
                    cache.get(key) ?: run {
                        val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true };BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
                        require(bounds.outWidth in 1..512 && bounds.outHeight in 1..512)
                        val input=BitmapFactory.decodeByteArray(bytes,0,bytes.size) ?: error("Invalid cover")
                        val raster=try{BackdropProcessor.render(input,intensity)}finally{input.recycle()}
                        ensureActive();cache.put(key,raster);raster
                    }
                }
                ensureActive();events.send(JSONObject().put("requestId",request).put("url","data:image/jpeg;base64,"+Base64.encodeToString(result.bytes,Base64.NO_WRAP)).put("rgb",org.json.JSONArray(result.accent.toList())))
            }catch(_: CancellationException){}catch(_: Exception){events.send(JSONObject().put("requestId",request).put("missing",true))}
        }
    }
    fun cancel(){pending?.cancel()}
    fun close(){scope.cancel();cache.evictAll()}
}

internal object BackdropEnvironment {
    @JvmStatic fun motionAllowed(context: android.content.Context): Boolean =
        !(context.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager).isPowerSaveMode && android.animation.ValueAnimator.areAnimatorsEnabled()
}
