package com.interbus.ondaplayer

import android.graphics.Bitmap
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PastasArtworkTest{
 @Test fun concurrentMosaicTilesShareOneDecodeAndFileChangesInvalidateTheCache()=runBlocking{
  val bitmap=Bitmap.createBitmap(384,384,Bitmap.Config.ARGB_8888).apply{eraseColor(android.graphics.Color.BLUE)}
  val bytes=ByteArrayOutputStream().also{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}.toByteArray();bitmap.recycle()
  val reads=AtomicInteger();val scope=CoroutineScope(coroutineContext+SupervisorJob())
  val artwork=PastasArtwork(RuntimeEnvironment.getApplication(),scope){reads.incrementAndGet();bytes}
  val node=PastasNode("song","song.flac","{}",false,"content://media/file/1",modified=1)
  try{
   val images=awaitAll(async{artwork.load(node)},async{artwork.load(node)})
   assertNotNull(images[0]);assertSame(images[0],images[1]);assertEquals(384,images[0]!!.width);assertEquals(1,reads.get())
   assertSame(images[0],artwork.load(node));assertEquals(1,reads.get())
   assertNotNull(artwork.load(node.copy(modified=2)));assertEquals(2,reads.get())
  }finally{artwork.clear();scope.cancel()}
 }
}
