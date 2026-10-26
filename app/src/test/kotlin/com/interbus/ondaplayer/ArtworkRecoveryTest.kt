package com.interbus.ondaplayer

import android.graphics.Bitmap
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class ArtworkRecoveryTest {
    @Test fun transientFailureExpiresAndSourceRevisionDoesNotInheritFailure() {
        var clock=0L
        val cache=ArtworkMissCache({clock},2)
        cache.record("uri|revision1")
        assertTrue(cache.blocked("uri|revision1"))
        assertFalse(cache.blocked("uri|revision2"))
        clock=4999;assertTrue(cache.blocked("uri|revision1"))
        clock=5000;assertFalse(cache.blocked("uri|revision1"))
        cache.record("a");cache.record("b");cache.record("c")
        assertFalse(cache.blocked("a"))
    }
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun embeddedImageKeepsRequestedResolutionWithoutUpscaling() {
        val original=Bitmap.createBitmap(1536,1536,Bitmap.Config.ARGB_8888)
        val out=ByteArrayOutputStream();original.compress(Bitmap.CompressFormat.PNG,100,out);original.recycle()
        val player=AudioArt.decode(out.toByteArray(),1024)!!
        assertEquals(1024,player.width);assertEquals(1024,player.height);player.recycle()
        val list=AudioArt.decode(out.toByteArray(),192)!!
        assertEquals(192,list.width);list.recycle()
        assertNull(AudioArt.decode(byteArrayOf(1,2,3),1024))
    }
}
