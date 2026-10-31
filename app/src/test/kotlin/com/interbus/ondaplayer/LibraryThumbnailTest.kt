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
@Config(sdk=[35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LibraryThumbnailTest {
    @Test fun largeImportedArtworkIsBoundedAndKeepsAspectRatio() {
        val original=Bitmap.createBitmap(2400,1200,Bitmap.Config.ARGB_8888)
        val bytes=ByteArrayOutputStream().use{out->original.compress(Bitmap.CompressFormat.PNG,100,out);out.toByteArray()}
        original.recycle()
        val thumb=LibraryArtwork.decodeThumbnail(bytes)!!
        assertEquals(192,thumb.width);assertEquals(96,thumb.height)
        assertFalse(thumb.isRecycled);thumb.recycle()
    }
    @Test fun malformedArtIsAPlaceholderAndSmallArtIsNotUpscaled() {
        assertNull(LibraryArtwork.decodeThumbnail(byteArrayOf(1,2,3)))
        val original=Bitmap.createBitmap(48,24,Bitmap.Config.ARGB_8888)
        val bytes=ByteArrayOutputStream().use{out->original.compress(Bitmap.CompressFormat.PNG,100,out);out.toByteArray()}
        original.recycle()
        val thumb=LibraryArtwork.decodeThumbnail(bytes)!!
        assertEquals(48,thumb.width);assertEquals(24,thumb.height);thumb.recycle()
    }
}
