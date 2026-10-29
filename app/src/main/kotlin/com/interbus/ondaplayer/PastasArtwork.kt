package com.interbus.ondaplayer

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Decoded thumbnails only. AudioArt retains ownership of file access, source quality and misses.
 * Rows and mosaics are at most 104 dp: 256 px keeps them sharp and lets AudioArt use the system
 * thumbnail first (fast, cached by Android) instead of opening every file for its embedded picture,
 * which made large folders slow to open and to scroll.
 */
internal class PastasArtwork(context:Context,private val scope:CoroutineScope,
    private val read:(PastasNode)->ByteArray?={node->AudioArt.thumb(context,Uri.parse(node.uri),THUMB,"${node.size}|${node.modified}")}){
    companion object{
        const val THUMB=256
        /** ~1/8 of the app heap, between 8 and 32 MiB (≈120 thumbnails of 256 px). */
        internal fun budget(max:Long=Runtime.getRuntime().maxMemory())=(max/8).coerceIn(8L*1024*1024,32L*1024*1024).toInt()
    }
    private val cache=object:LruCache<String,ImageBitmap>(budget()){override fun sizeOf(k:String,v:ImageBitmap)=v.width*v.height*4}
    private val gate=Semaphore(4);private val pending=mutableMapOf<String,Deferred<ImageBitmap?>>()
    private val waiters=mutableMapOf<String,Int>()
    suspend fun load(node:PastasNode):ImageBitmap?{
        val key=node.uri+"|"+node.modified+"|"+node.size
        cache.get(key)?.let{return it}
        val task=pending[key]?:scope.async{
            gate.withPermit{withContext(Dispatchers.IO){read(node)?.let{BitmapFactory.decodeByteArray(it,0,it.size)}?.asImageBitmap()?.also{cache.put(key,it)}}}
        }.also{pending[key]=it;it.invokeOnCompletion{scope.launch{if(pending[key]===it)pending.remove(key)}}}
        waiters[key]=(waiters[key]?:0)+1
        try{return task.await()}finally{val remaining=(waiters[key]?:1)-1;if(remaining==0){waiters.remove(key);if(!task.isCompleted)task.cancel()}else waiters[key]=remaining}
    }
    fun clear(){pending.values.forEach{it.cancel()};pending.clear();waiters.clear();cache.evictAll()}
}
