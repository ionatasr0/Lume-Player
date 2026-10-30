package com.interbus.ondaplayer

import android.content.Context
import android.content.pm.ProviderInfo
import android.provider.DocumentsContract
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.io.File
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class NativeLyricsStoreTest {
    private lateinit var context:Context
    private lateinit var store:NativeLyricsStore
    private val events=LinkedBlockingQueue<JSONObject>()
    @Before fun setup(){context=RuntimeEnvironment.getApplication();File(context.filesDir,"lyrics").deleteRecursively();store=NativeLyricsStore(context){events.add(it)}}
    @After fun finish(){store.close()}
    private fun event()=events.poll(5,TimeUnit.SECONDS)?:error("No native lyric response")
    @Test fun importedUtf16LrcPersistsAndSynchronizesWithoutFetchOrJavaScript(){
        val tree=DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents","primary:Music")
        val uri=DocumentsContract.buildDocumentUriUsingTree(tree,"primary:Music/song.lrc")
        val provider=LyricsRepositoryTest.LyricsProvider()
        provider.attachInfo(context,ProviderInfo().apply{authority=tree.authority})
        provider.lrc=File(context.cacheDir,"native-import.lrc").apply{writeBytes(byteArrayOf(0xff.toByte(),0xfe.toByte())+"[00:01.20]Canção\n[00:03.40]Outro verso".toByteArray(Charsets.UTF_16LE))}
        ShadowContentResolver.registerProviderInternal(tree.authority,provider)
        store.selected("pick","native-lyrics",uri);assertEquals("saved",event().getString("type"))
        store.close();store=NativeLyricsStore(context){events.add(it)}
        store.read("read","native-lyrics")
        val lyrics=PlayerLyricText.read(event(),"user")
        assertEquals("Letra adicionada",lyrics.source);val lines=PlayerLyrics.parse(lyrics.text)
        assertEquals(listOf(1200L,3400L),lines.map{it.time});assertEquals(1,PlayerLyrics.active(lines,3500))
    }
    @Test fun invalidReplacementKeepsThePreviouslySavedText(){
        store.save("one","native-lyrics","[00:01]Original","Minha letra");assertEquals("saved",event().getString("type"))
        store.save("two","native-lyrics","x".repeat(128001),"Inválida");assertEquals("error",event().getString("type"))
        store.read("three","native-lyrics");assertEquals("[00:01]Original",event().getJSONObject("user").getString("text"))
    }
    @Test fun unusableSidecarDoesNotHideEmbeddedLyricsAndWarningsRemainActionable(){
        val value=JSONObject().put("sidecar","[ar:Artista]\n[00:01]...").put("synced","[00:02]Verso válido").put("warnings",org.json.JSONArray().put("Reconecte a pasta."))
        val lyrics=PlayerLyricText.read(value,"sidecar")
        assertEquals("[00:02]Verso válido",lyrics.text);assertEquals("Reconecte a pasta.",lyrics.error)
    }
}
