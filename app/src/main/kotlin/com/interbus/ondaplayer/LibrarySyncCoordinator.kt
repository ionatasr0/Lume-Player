package com.interbus.ondaplayer

import android.content.Context
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.net.Uri
import android.provider.MediaStore
import kotlinx.coroutines.*
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Observer does no queries. Debounced requests join the same serial worker as SAF/manual sync.
 *
 * Discovery 2X:
 * - observes only the audio collections (all volumes, including SD), not the whole media provider: a photo, video or
 *   screenshot no longer wakes a library sync;
 * - no permanent polling: the app's resume sync (MainActivity.onResume → JS) already applies the 5-minute rule.
 */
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
        for(uri in audioCollections(context)) try { resolver.registerContentObserver(uri,true,observer) } catch(_: SecurityException) {}
        refreshTrees(context)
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
        pending=scope.launch { delay(DEBOUNCE_MS); request.run() }
    }
    @Synchronized fun setActive(value: Boolean) { active=value;if(!value)pending?.cancel() else if(dirty.get()||safDirty.get())schedule() }
    fun takeSafDirty(): Boolean=safDirty.getAndSet(false)
    fun takeDirty(): Boolean=dirty.getAndSet(false)
    @Synchronized fun close() { closed=true;pending?.cancel();resolver.unregisterContentObserver(observer); resolver.unregisterContentObserver(treeObserver); scope.cancel() }

    companion object {
        const val DEBOUNCE_MS=650L
        /** content://media/external/audio/media receives every volume's audio changes (MediaProvider expands to "external"); volumes are added for older providers. */
        @JvmStatic fun audioCollections(context: Context): List<Uri> {
            val out=linkedSetOf(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI)
            if(Build.VERSION.SDK_INT>=29) runCatching { for(volume in MediaStore.getExternalVolumeNames(context)) out.add(MediaStore.Audio.Media.getContentUri(volume)) }
            return out.toList()
        }
    }
}
