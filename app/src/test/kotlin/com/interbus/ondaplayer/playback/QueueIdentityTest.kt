package com.interbus.ondaplayer.playback

import android.content.ContentProvider
import android.content.ContentValues
import android.database.MatrixCursor
import android.net.Uri
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class QueueIdentityTest {
    @Test fun repeatedMediaItemsAlwaysReceiveDifferentStableOccurrences() {
        val item=MediaItem.Builder().setMediaId("7").build()
        val first=QueueIdentity.ensure(listOf(item,item,item))
        val keys=first.map{QueueIdentity.key(it)}
        assertEquals(3,keys.toSet().size);assertEquals(keys,QueueIdentity.ensure(first).map{QueueIdentity.key(it)})
        val reused=QueueIdentity.ensure(listOf(first[0]),keys.filterNotNull().toSet())
        assertFalse(QueueIdentity.key(reused.single()) in keys)
        val appended=QueueIdentity.ensure(first+first[0]);assertEquals(keys,appended.take(3).map{QueueIdentity.key(it)});assertEquals(4,appended.map{QueueIdentity.key(it)}.toSet().size)
    }
    @Test fun resumeRestoresTheCorrectDuplicateAndItsShuffleOrder() {
        val context=RuntimeEnvironment.getApplication()
        val provider=object:ContentProvider() {
            override fun onCreate()=true
            override fun query(uri:Uri,projection:Array<out String>?,selection:String?,args:Array<out String>?,sort:String?):MatrixCursor {
                return MatrixCursor(arrayOf(MediaStore.Audio.Media._ID,MediaStore.Audio.Media.TITLE,MediaStore.Audio.Media.ARTIST,MediaStore.Audio.Media.ALBUM,MediaStore.Audio.Media.ALBUM_ID)).apply{
                    addRow(arrayOf<Any>(7L,"Song","Artist","Album",1L));addRow(arrayOf<Any>(8L,"Other","Artist","Album",1L))
                }
            }
            override fun getType(uri:Uri)="audio/flac"
            override fun insert(uri:Uri,values:ContentValues?):Uri?=null
            override fun delete(uri:Uri,selection:String?,args:Array<out String>?)=0
            override fun update(uri:Uri,values:ContentValues?,selection:String?,args:Array<out String>?)=0
        }
        ShadowContentResolver.registerProviderInternal("media",provider)
        ResumeStore.save(context,listOf(7L,8L,7L),2,4321,true,listOf("first-7","only-8","second-7"),listOf("only-8","second-7","first-7"))
        val saved=ResumeStore.load(context)!!
        assertEquals(2,saved.index);assertEquals(4321L,saved.positionMs)
        assertEquals(listOf("first-7","only-8","second-7"),saved.items.map{QueueIdentity.key(it)})
        assertEquals(listOf("only-8","second-7","first-7"),saved.shuffleKeys)
        ResumeStore.save(context,listOf(7L,8L,7L),2,1234,false)
        val legacy=ResumeStore.load(context)!!
        assertEquals(2,legacy.index);assertEquals(1234L,legacy.positionMs);assertEquals(3,legacy.items.map{QueueIdentity.key(it)}.toSet().size)
    }
}
