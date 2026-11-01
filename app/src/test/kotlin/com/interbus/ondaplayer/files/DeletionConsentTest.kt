package com.interbus.ondaplayer.files

import android.content.*
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.MediaStore
import com.interbus.ondaplayer.data.*
import com.interbus.ondaplayer.playback.ResumeStore
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class DeletionConsentTest {
    private class Provider: ContentProvider() {
        var present=true;var deletes=0
        override fun onCreate()=true
        override fun getType(uri: Uri)="audio/flac"
        override fun query(uri:Uri,projection:Array<out String>?,selection:String?,selectionArgs:Array<out String>?,sortOrder:String?):Cursor =
            MatrixCursor(arrayOf(MediaStore.Audio.Media._ID)).apply { if(present) addRow(arrayOf(41L)) }
        override fun delete(uri:Uri,selection:String?,selectionArgs:Array<out String>?):Int { deletes++;present=false;return 1 }
        override fun insert(uri:Uri,values:ContentValues?):Uri?=null
        override fun update(uri:Uri,values:ContentValues?,selection:String?,selectionArgs:Array<out String>?)=0
    }
    private val context get()=RuntimeEnvironment.getApplication() as Context
    private lateinit var provider: Provider
    private val track=Track(41,"FLAC","Artista","Álbum",0,30000,1,0,"/Music","Music","audio/flac",0)
    @Before fun setup() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        provider=Provider();ShadowContentResolver.registerProviderInternal("media",provider)
        UserStore.init(context);if(41L !in UserStore.data.value.favorites) UserStore.toggleFavorite(41)
        ResumeStore.save(context,listOf(41,42),0,5000,false)
    }
    @After fun finish() { Dispatchers.resetMain() }
    @Test fun successCallbackCannotRemoveReferencesWhileTheFileStillExists() = runBlocking {
        val before=UserStore.data.value
        try { LibraryFileOperations.finishDeletion(context,track);fail() } catch(_:IllegalStateException) {}
        assertEquals(before,UserStore.data.value)
        assertEquals("41,42",context.getSharedPreferences("onda_resume",0).getString("ids",null))
        assertEquals(0,provider.deletes)
    }
    @Test fun cancellationAndProcessRecoveryNeverDeleteWithoutNewConsent() = runBlocking {
        LibraryFileOperations.recordDeletion(context,41)
        LibraryFileOperations.cancelDeletion(context,41)
        assertFalse(LibraryFileOperations.hasPending(context))
        LibraryFileOperations.recordDeletion(context,41)
        assertFalse(LibraryFileOperations.recover(context))
        assertEquals(0,provider.deletes);assertTrue(41L in UserStore.data.value.favorites)
        assertFalse(LibraryFileOperations.hasPending(context))
    }
    @Test fun recoveredDeletionCleansReferencesOnlyAfterActualRemoval() = runBlocking {
        LibraryFileOperations.recordDeletion(context,41);provider.present=false
        assertTrue(LibraryFileOperations.recover(context))
        assertFalse(41L in UserStore.data.value.favorites)
        assertEquals("42",context.getSharedPreferences("onda_resume",0).getString("ids",null))
        assertEquals(0,provider.deletes)
    }
}
