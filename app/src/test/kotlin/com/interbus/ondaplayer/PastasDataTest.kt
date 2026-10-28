package com.interbus.ondaplayer

import android.os.Looper
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.*
import org.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@LooperMode(LooperMode.Mode.PAUSED)
class PastasDataTest{
 @Test fun sameFileThroughMediaStoreAndSafCountsAndPlaysOnce(){
  val b=PastasIndexBuilder();val song=PastasFixture.song(1,"Music/Rock/");b.media(PastasFixture.root(),listOf(song,song))
  val tree=DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents","primary:Music/Rock")
  val folder=JSONObject().put("name","Rock").put("location",NativeExplorer.treeLocation(tree,"primary:Music/Rock"));b.treeFolder(folder,null,"primary")
  val file=JSONObject(song.toString()).put("location",NativeExplorer.treeLocation(tree,"primary:Music/Rock/Song 1.flac")).put("uri",DocumentsContract.buildDocumentUriUsingTree(tree,"primary:Music/Rock/Song 1.flac").toString())
  val key=PastasIdentity.folder(folder.getJSONObject("location"));b.treeFile(file,key,"primary")
  val index=b.build();assertEquals(1,index.songs.size);assertEquals(1,index.summaries[key]!!.count);assertEquals(180.0,index.summaries[key]!!.duration,0.0);assertEquals(1,index.descendants(key).size)
  assertEquals("content://media/external_primary/audio/media/1",index.songs.single().uri)
 }
 @Test fun sameNamesOnSdAreDistinctAndEmptyAuthorizedDirectoriesSurvive(){
  val b=PastasIndexBuilder();b.media(PastasFixture.root(),listOf(PastasFixture.song(1)));b.media(PastasFixture.root("abcd-1234"),listOf(PastasFixture.song(1,volume="abcd-1234")))
  val tree=DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents","ABCD-1234:Empty");val folder=JSONObject().put("name","Empty").put("location",NativeExplorer.treeLocation(tree,"ABCD-1234:Empty"));b.treeFolder(folder,null,"abcd-1234")
  val index=b.build();assertEquals(2,index.songs.size);assertTrue(index.entries(null,true).any{it.name=="Empty"});assertTrue(index.entries(null,false).none{it.name=="Empty"});assertEquals(0,index.summaries[PastasIdentity.folder(folder.getJSONObject("location"))]!!.count)
 }
 @Test fun summariesAggregateMixedSubfoldersAndUseAtMostFourRealFiles(){
  val b=PastasIndexBuilder();b.media(PastasFixture.root(),(0..8).map{PastasFixture.song(it,"Music/Mixed/")}+listOf(PastasFixture.song(9,"Music/Mixed/Sub/")))
  val index=b.build();val mixed=index.nodes.values.first{it.name=="Mixed"};val stats=index.summaries[mixed.key]!!
  assertEquals(10,stats.count);assertEquals(1800.0,stats.duration,0.0);assertEquals(1,stats.subfolders);assertEquals(4,stats.covers.size);assertTrue(stats.covers.all{it.uri.startsWith("content://media/")});assertEquals(10,index.descendants(mixed.key).size)
  assertEquals(10,index.entries(mixed.key,false).size)
 }
 @Test fun nativeNavigationKeepsHistorySourceAndSelectionWithoutChangingAudio(){
  val model=PastasViewModel();val index=PastasFixture.index()
  model.bind(object:PastasData{
   override suspend fun roots()=JSONObject().put("permitted",true)
   override suspend fun index(roots:JSONObject,progress:suspend(PastasIndex)->Unit)=index
   override suspend fun saved()=listOf(JSONObject().put("location",JSONObject(index.nodes.values.first{it.name=="meus forró"}.location)).toString())
   override suspend fun permission()=roots()
   override suspend fun authorize()=JSONObject()
  })
  model.refresh();Shadows.shadowOf(Looper.getMainLooper()).idle()
  assertEquals(34,model.state.value.index.songs.size)
  val music=index.nodes.values.first{it.name=="Music"};val folder=index.nodes.values.first{it.name=="meus forró"}
  model.open(music);model.open(folder);assertEquals(32,model.state.value.tracks.size);assertTrue(model.state.value.selected(folder))
  model.source(true);assertFalse(model.state.value.hasSd);model.source(false);assertEquals(folder,model.state.value.current)
  model.openAll();assertEquals(34,model.state.value.tracks.size);assertTrue(model.back());assertEquals(folder,model.state.value.current)
  model.query("Música 1");assertTrue(model.state.value.entries.size<32);assertTrue(model.back());assertEquals("",model.state.value.query)
  assertTrue(model.back());assertEquals(music,model.state.value.current);assertTrue(model.back());assertFalse(model.back());model.unbind()
 }
 @Test fun engineMembershipIsIndependentOfPinsAndExistingMusicFiles(){
  val model=PastasViewModel();val index=PastasFixture.index();val folder=index.nodes.values.first{it.name=="meus forró"}
  model.membership(listOf(JSONObject().put("location",JSONObject(folder.location)).put("included",false).put("pinned",true).toString()))
  assertFalse(model.state.value.selected(folder))
  val tree=DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents","primary:Music/meus forró")
  model.engine(JSONObject().put("folders",JSONArray().put(JSONObject().put("uri",tree.toString()).put("state","available"))))
  assertTrue(model.state.value.selected(folder));model.engine(JSONObject().put("folders",JSONArray()));assertFalse(model.state.value.selected(folder))
  assertEquals(32,index.descendants(folder.key).size)
 }
 @Test fun ordinaryFilesRemainBrowsableWithoutEnteringTheAudioQueue(){
  val b=PastasIndexBuilder();val tree=DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents","primary:Notes");val loc=NativeExplorer.treeLocation(tree,"primary:Notes");val root=JSONObject().put("name","Notes").put("location",loc);b.treeFolder(root,null,"primary")
  val key=PastasIdentity.folder(loc);b.treeFile(JSONObject().put("name","readme.txt").put("audio",false).put("directory",false).put("uri","content://files/readme").put("location",NativeExplorer.treeLocation(tree,"primary:Notes/readme.txt")),key,"primary")
  val index=b.build();assertTrue(index.songs.isEmpty());assertTrue(index.descendants(key).isEmpty());val state=PastasState(index=index,trail=listOf(key));assertTrue(state.entries.isEmpty());assertEquals("readme.txt",state.copy(filter="all").entries.single().name)
 }
 @Test fun processStateRestoresDirectoryHistoryWithoutPersistingMusicOrPlayback(){
  val saved=androidx.lifecycle.SavedStateHandle();val model=PastasViewModel(saved);val index=PastasFixture.index();val music=index.nodes.values.first{it.name=="Music"}
  model.open(music);Shadows.shadowOf(Looper.getMainLooper()).idle()
  val restored=PastasViewModel(androidx.lifecycle.SavedStateHandle(mapOf("trail" to saved.get<ArrayList<String>>("trail"),"sd" to saved.get<Boolean>("sd"))))
  assertEquals(listOf(music.key),restored.state.value.trail);assertTrue(restored.state.value.index.songs.isEmpty());assertFalse(restored.state.value.sd)
  model.unbind();restored.unbind()
 }
 @Test fun obsoleteRefreshCannotOverwriteTheLatestStorageRead(){
  val model=PastasViewModel();var calls=0;val gate=CompletableDeferred<Unit>();val old=PastasFixture.index()
  model.bind(object:PastasData{
   override suspend fun roots():JSONObject{if(++calls==1)withContext(NonCancellable){gate.await()};return JSONObject().put("permitted",true).put("old",calls==1)}
   override suspend fun index(roots:JSONObject,progress:suspend(PastasIndex)->Unit)=if(roots.optBoolean("old"))old else PastasIndex()
   override suspend fun saved()=emptyList<String>()
   override suspend fun permission()=roots()
   override suspend fun authorize()=JSONObject()
  })
  model.refresh();Shadows.shadowOf(Looper.getMainLooper()).idle();model.refresh();Shadows.shadowOf(Looper.getMainLooper()).idle();gate.complete(Unit);Shadows.shadowOf(Looper.getMainLooper()).idle()
  assertTrue(model.state.value.index.songs.isEmpty());assertFalse(model.state.value.loading);model.unbind()
 }
}
