package com.interbus.ondaplayer.files

import android.content.*
import android.database.Cursor
import android.database.MatrixCursor
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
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
import org.robolectric.annotation.Implements
import org.robolectric.annotation.Implementation
import org.robolectric.shadows.ShadowContentResolver

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],shadows=[FolderMutationTest.Scanner::class])
class FolderMutationTest {
    class MemoryStorage {
        val documents=linkedMapOf("primary:Music" to byteArrayOf(),"primary:Music/a" to byteArrayOf(),"primary:Music/b" to byteArrayOf(),
            "primary:Music/a/one.flac" to byteArrayOf(1,2,3),"primary:Music/a/sub" to byteArrayOf(),
            "primary:Music/a/sub/two.flac" to byteArrayOf(4,5,6),"primary:Music/a/cover.jpg" to byteArrayOf(7,8,9))
        val media=linkedMapOf(1L to "/storage/emulated/0/Music/a/one.flac",2L to "/storage/emulated/0/Music/a/sub/two.flac")
        var nextId=100L;var calls=0;var fail=false;var scannerFails=false
        fun scan(path:String):Uri? {
            val id="primary:"+path.removePrefix("/storage/emulated/0/")
            if(id !in documents) {media.entries.removeAll{it.value==path};return null}
            if(scannerFails) return null
            val key=media.entries.firstOrNull{it.value==path}?.key ?: nextId++.also{media[it]=path}
            return ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,key)
        }
    }
    @Implements(MediaScannerConnection::class)
    class Scanner {
        companion object {
            lateinit var storage:MemoryStorage
            @JvmStatic @Implementation
            fun scanFile(context:Context,paths:Array<String>,mimeTypes:Array<String>?,callback:MediaScannerConnection.OnScanCompletedListener?) {
                val memory=storage
                paths.forEach { path ->
                    val complete={val result=memory.scan(path);callback?.onScanCompleted(path,result);Unit}
                    val id="primary:"+path.removePrefix("/storage/emulated/0/")
                    if(id !in memory.documents) Thread {Thread.sleep(20);complete()}.start() else complete()
                }
            }
        }
    }
    private abstract class Provider:ContentProvider() {
        override fun onCreate()=true
        override fun getType(uri:Uri)="audio/flac"
        override fun delete(uri:Uri,selection:String?,args:Array<out String>?)=0
        override fun update(uri:Uri,values:ContentValues?,selection:String?,args:Array<out String>?)=0
        override fun insert(uri:Uri,values:ContentValues?):Uri?=null
    }
    private class Documents(val storage:MemoryStorage):Provider() {
        override fun query(uri:Uri,projection:Array<out String>?,selection:String?,args:Array<out String>?,sort:String?):Cursor {
            val columns=projection ?: arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val id=DocumentsContract.getDocumentId(uri)
            val names=if(uri.lastPathSegment=="children") storage.documents.keys.filter{it.substringBeforeLast('/',"")==id} else listOf(id).filter{it in storage.documents}
            return MatrixCursor(columns).apply {
                names.forEach{key->addRow(columns.map { column->when(column) {
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID->key
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME->key.substringAfterLast('/')
                    DocumentsContract.Document.COLUMN_FLAGS->DocumentsContract.Document.FLAG_SUPPORTS_MOVE or DocumentsContract.Document.FLAG_SUPPORTS_RENAME
                    else->null
                } }.toTypedArray<Any?>())}
            }
        }
        @Suppress("DEPRECATION")
        override fun call(method:String,arg:String?,extras:Bundle?):Bundle {
            val source=extras!!.getParcelable<Uri>("uri")!!
            val old=DocumentsContract.getDocumentId(source)
            storage.calls++
            if(storage.fail) throw IllegalStateException("Provedor recusou a operação")
            val target=if(method=="android:moveDocument") {
                val parent=extras.getParcelable<Uri>("android.content.extra.TARGET_URI")!!
                DocumentsContract.getDocumentId(parent)+"/"+old.substringAfterLast('/')
            } else {old.substringBeforeLast('/')+"/"+extras.getString(DocumentsContract.Document.COLUMN_DISPLAY_NAME)}
            val moved=storage.documents.filterKeys{it==old || it.startsWith(old+"/")}
            moved.keys.forEach{storage.documents.remove(it)}
            moved.forEach{(key,value)->storage.documents[target+key.removePrefix(old)]=value}
            return Bundle().apply{putParcelable("uri",DocumentsContract.buildDocumentUri("com.android.externalstorage.documents",target))}
        }
    }
    private class Media(val storage:MemoryStorage):Provider() {
        override fun query(uri:Uri,projection:Array<out String>?,selection:String?,args:Array<out String>?,sort:String?):Cursor {
            val columns=projection ?: arrayOf(MediaStore.Audio.Media._ID)
            val wanted=uri.lastPathSegment?.toLongOrNull()
            return MatrixCursor(columns).apply {
                storage.media.filterKeys{wanted==null || wanted==it}.forEach{(id,path)->addRow(columns.map{column->when(column){
                    MediaStore.Audio.Media._ID->id
                    MediaStore.Audio.Media.TITLE->path.substringAfterLast('/')
                    MediaStore.Audio.Media.ARTIST->"Artista"
                    MediaStore.Audio.Media.ALBUM->"Álbum"
                    MediaStore.Audio.Media.MIME_TYPE->"audio/flac"
                    MediaStore.Audio.Media.DATA->path
                    MediaStore.Audio.Media.DURATION->30000L
                    else->0
                }}.toTypedArray<Any?>())}
            }
        }
    }
    private val context get()=RuntimeEnvironment.getApplication() as Context
    private lateinit var storage:MemoryStorage
    private fun tree(id:String)=DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents",id)
    private lateinit var folder:Folder
    @Before fun setup()=runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        storage=MemoryStorage();Scanner.storage=storage
        ShadowContentResolver.registerProviderInternal("com.android.externalstorage.documents",Documents(storage))
        ShadowContentResolver.registerProviderInternal("media",Media(storage))
        context.getSharedPreferences("onda_user",0).edit().clear().commit()
        context.getSharedPreferences("onda_file_operations",0).edit().clear().commit()
        UserStore::class.java.getDeclaredField("ready").apply{isAccessible=true}.setBoolean(UserStore,false)
        UserStore.init(context);UserStore.toggleFavorite(1);UserStore.toggleFolder("/Music/a");UserStore.togglePinnedFolder("/Music/a")
        val playlist=UserStore.createPlaylist("P",1);UserStore.addToPlaylist(playlist,2)
        ResumeStore.save(context,listOf(1,2,1),2,9000,true)
        LibraryRepository.refresh(context)
        folder=(LibraryRepository.state.value as LibraryState.Ready).library.folderByPath.getValue("/Music/a")
    }
    @After fun finish(){Dispatchers.resetMain()}
    @Test fun nativeMovePreservesAllContentsAndRemapsNestedTracks()=runBlocking {
        val original=storage.documents.getValue("primary:Music/a/cover.jpg").copyOf()
        LibraryFileOperations.mutateFolder(context,folder,tree("primary:Music"),tree("primary:Music/b"),null)
        assertFalse("primary:Music/a" in storage.documents)
        assertArrayEquals(original,storage.documents["primary:Music/b/a/cover.jpg"])
        assertArrayEquals(byteArrayOf(4,5,6),storage.documents["primary:Music/b/a/sub/two.flac"])
        assertEquals(setOf(100L),UserStore.data.value.favorites)
        assertEquals(listOf(100L,101L),UserStore.data.value.playlists.single().trackIds)
        assertEquals(setOf("/Music/b/a"),UserStore.data.value.pinnedFolders)
        assertEquals("100,101,100",context.getSharedPreferences("onda_resume",0).getString("ids",null))
        val library=(LibraryRepository.state.value as LibraryState.Ready).library
        assertEquals(setOf(100L,101L),library.byId.keys)
        assertEquals(setOf("/Music/b/a","/Music/b/a/sub"),library.folderByPath.keys)
        assertFalse(LibraryFileOperations.hasPending(context));assertEquals(1,storage.calls)
    }
    @Test fun failedProviderLeavesContentsAndReferencesUntouched()=runBlocking {
        storage.fail=true;val before=UserStore.data.value
        try{LibraryFileOperations.mutateFolder(context,folder,tree("primary:Music"),tree("primary:Music/b"),null);fail()}catch(_:Exception){}
        assertTrue("primary:Music/a/one.flac" in storage.documents);assertEquals(before,UserStore.data.value)
        assertFalse(LibraryFileOperations.hasPending(context))
    }
    @Test fun journalRecoversAfterMoveWithoutRepeatingTheFileOperation()=runBlocking {
        storage.scannerFails=true
        try{LibraryFileOperations.mutateFolder(context,folder,tree("primary:Music"),tree("primary:Music/b"),null);fail()}catch(_:Exception){}
        assertTrue(LibraryFileOperations.hasPending(context));assertTrue("primary:Music/b/a/cover.jpg" in storage.documents)
        assertTrue(1L in UserStore.data.value.favorites)
        storage.scannerFails=false
        assertTrue(LibraryFileOperations.recover(context));assertEquals(1,storage.calls)
        assertTrue(100L in UserStore.data.value.favorites);assertFalse(LibraryFileOperations.hasPending(context))
    }
    @Test fun collisionAndWrongSourceGrantAreRejectedBeforeProviderCalls()=runBlocking {
        storage.documents["primary:Music/b/a"]=byteArrayOf()
        try{LibraryFileOperations.mutateFolder(context,folder,tree("primary:Music"),tree("primary:Music/b"),null);fail()}catch(_:IllegalArgumentException){}
        try{LibraryFileOperations.mutateFolder(context,folder,tree("primary:Music/a"),tree("primary:Music/b"),null);fail()}catch(_:IllegalArgumentException){}
        assertEquals(0,storage.calls);assertTrue("primary:Music/a/one.flac" in storage.documents)
    }
    @Test fun nativeRenameAlsoUpdatesNestedReferences()=runBlocking {
        LibraryFileOperations.mutateFolder(context,folder,tree("primary:Music"),null,"Renomeada")
        assertTrue("primary:Music/Renomeada/sub/two.flac" in storage.documents)
        assertEquals(setOf("/Music/Renomeada"),UserStore.data.value.favoriteFolders)
        assertEquals(1,storage.calls)
    }
}
