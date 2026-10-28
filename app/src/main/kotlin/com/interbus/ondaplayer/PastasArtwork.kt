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

/** Decoded thumbnails only. AudioArt retains ownership of file access, source quality and misses. */
internal class PastasArtwork(context:Context,private val scope:CoroutineScope,
    private val read:(PastasNode)->ByteArray?={node->AudioArt.thumb(context,Uri.parse(node.uri),512,"${node.size}|${node.modified}")}){
    private val cache=object:LruCache<String,ImageBitmap>(8*1024*1024){override fun sizeOf(k:String,v:ImageBitmap)=v.width*v.height*4}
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
