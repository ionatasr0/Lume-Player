package com.interbus.ondaplayer

import android.app.Application
import android.content.*
import android.os.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import org.robolectric.shadows.ShadowContentResolver

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class PastasRepositoryTest{
 @Test fun realExplorerBatchesBuildNativeIndexWithoutImportingOrStartingPlayback()=runBlocking{
  val context=RuntimeEnvironment.getApplication() as Application
  Shadows.shadowOf(context).grantPermissions(android.Manifest.permission.READ_EXTERNAL_STORAGE)
  val provider=NativeExplorerTest.Provider();provider.attachInfo(context,android.content.pm.ProviderInfo().apply{authority="media"});provider.rows=250
  ShadowContentResolver.registerProviderInternal("media",provider)
  lateinit var repository:PastasRepository
  val explorer=NativeExplorer(context,NativeExplorer.MetadataReader{_,_->true},NativeExplorer.Listener{repository.event(it)})
  repository=PastasRepository(context,explorer,{fail("Permission already granted")},{fail("No picker during a read")})
  try{
   val roots=repository.roots();assertTrue(roots.getBoolean("permitted"));val snapshots=mutableListOf<PastasIndex>()
   val index=repository.index(roots){snapshots.add(it)}
   assertEquals("Duplicate index rows for the same path/name must collapse",2,index.songs.size)
   assertTrue("$roots -> ${index.roots}",index.entries(null,false).any{it.name=="Music"});assertTrue(index.roots.containsKey("primary"));assertTrue(snapshots.isNotEmpty())
   assertTrue(NativeMusicFiles.knownByHash(context).isEmpty());assertTrue(repository.saved().isEmpty())
  }finally{repository.close();explorer.close()}
 }
 @Test fun legacyDefaultVolumeStillMeansInternalStorage(){assertEquals("primary",PastasIdentity.source(NativeExplorer.mediaLocation("external","Music/")))}
 @Test fun revokedPermissionYieldsNoInventedRootsAndNoImport()=runBlocking{
  val context=RuntimeEnvironment.getApplication() as Application;Shadows.shadowOf(context).denyPermissions(android.Manifest.permission.READ_EXTERNAL_STORAGE)
  lateinit var repository:PastasRepository
  val explorer=NativeExplorer(context,NativeExplorer.MetadataReader{_,_->true},NativeExplorer.Listener{repository.event(it)})
  repository=PastasRepository(context,explorer,{},{})
  try{val roots=repository.roots();assertFalse(roots.getBoolean("permitted"));assertEquals(0,roots.getJSONArray("roots").length());assertTrue(repository.index(roots){}.songs.isEmpty());assertTrue(NativeMusicFiles.knownByHash(context).isEmpty())}finally{repository.close();explorer.close()}
 }
}
