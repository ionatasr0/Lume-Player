package com.interbus.ondaplayer

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.net.Uri
import android.provider.MediaStore
import kotlinx.coroutines.*
import java.util.concurrent.atomic.AtomicBoolean

/** Observer does no queries. Debounced requests join the same serial worker as SAF/manual sync. */
internal class LibrarySyncCoordinator(context: Context, private val request: Runnable) {
    private val resolver=context.contentResolver
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Default)
    private var pending: Job?=null
    @Volatile private var active=true
    @Volatile private var closed=false
    private val dirty=AtomicBoolean(false)
    private val safDirty=AtomicBoolean(false)
    private val trees=mutableSetOf<Uri>()
    private val treeObserver=object: ContentObserver(Handler(Looper.getMainLooper())) { override fun onChange(selfChange: Boolean) { safDirty.set(true); schedule() } }
    private val observer=object: ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) { invalidate() }
    }
    init {
        resolver.registerContentObserver(Uri.parse("content://media"),true,observer)
        refreshTrees(context)
        scope.launch { while(isActive) { delay(LibraryScanPolicy.RESUME_INTERVAL); if(active)request.run() } }
    }
    @Synchronized fun refreshTrees(context: Context) {
        for(tree in NativeMusicFiles.knownTrees(context)) if(trees.add(tree)) try { resolver.registerContentObserver(tree,true,treeObserver) } catch(_: SecurityException) { trees.remove(tree) }
    }
    @Synchronized fun invalidate() {
        dirty.set(true); schedule()
    }
    @Synchronized private fun schedule() {
        pending?.cancel()
        if(!active||closed)return
        pending=scope.launch { delay(650); request.run() }
    }
    @Synchronized fun setActive(value: Boolean) { active=value;if(!value)pending?.cancel() else if(dirty.get()||safDirty.get())schedule() }
    fun takeSafDirty(): Boolean=safDirty.getAndSet(false)
    fun takeDirty(): Boolean=dirty.getAndSet(false)
    @Synchronized fun close() { closed=true;resolver.unregisterContentObserver(observer); resolver.unregisterContentObserver(treeObserver); scope.cancel() }
}
