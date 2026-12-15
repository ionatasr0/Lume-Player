package com.interbus.ondaplayer.playback

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.interbus.ondaplayer.ui.ArtCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Capa da notificação e da tela de bloqueio: a mesma, por faixa, que o app mostra. */
@OptIn(UnstableApi::class)
internal class OndaBitmapLoader(context: Context) : BitmapLoader {
    private val app = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun supportsMimeType(mimeType: String): Boolean = mimeType.startsWith("image/")

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> = future {
        BitmapFactory.decodeByteArray(data, 0, data.size)
    }

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> = future {
        ArtCache.load(app, 0L, ContentUris.parseId(uri), large = true)?.asAndroidBitmap()
    }

    private fun future(block: suspend () -> Bitmap?): ListenableFuture<Bitmap> {
        val result = SettableFuture.create<Bitmap>()
        scope.launch {
            try {
                val bitmap = block()
                if (bitmap != null) result.set(bitmap) else result.setException(IllegalStateException("Sem capa"))
            } catch (e: Exception) {
                result.setException(e)
            }
        }
        return result
    }
}
