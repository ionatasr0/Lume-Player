package com.interbus.ondaplayer.audio.engine

import android.content.ContentResolver
import android.net.Uri
import java.io.FileNotFoundException

/** Local SAF/MediaStore adapter. Does not copy files, persist grants, or touch Standard playback. */
internal object OndaFlacSource {
    /** Call on an IO worker. The URI must already have read permission. */
    fun inspect(resolver: ContentResolver, uri: Uri): OndaFlacEngine.Result {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT && uri.scheme != ContentResolver.SCHEME_FILE) {
            return OndaFlacEngine.Result.Rejected("UNSUPPORTED_SOURCE", "Choose a local content:// or file:// source")
        }
        return OndaFlacEngine.inspect {
            resolver.openInputStream(uri) ?: throw FileNotFoundException("Source did not open")
        }
    }
    /** Streaming decode on an IO worker. Opens sources read-only; PCM is sent only to the consumer. */
    fun decode(
        resolver: ContentResolver,
        uri: Uri,
        cancellation: OndaFlacDecoder.Cancellation = OndaFlacDecoder.Cancellation(),
        onPcm: (OndaFlacDecoder.PcmBlock) -> Boolean
    ): OndaFlacDecoder.Result {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT && uri.scheme != ContentResolver.SCHEME_FILE) {
            return OndaFlacDecoder.Result.Failed("UNSUPPORTED_SOURCE", "Choose a local content:// or file:// source")
        }
        return OndaFlacDecoder.decode({
            resolver.openInputStream(uri) ?: throw FileNotFoundException("Source did not open")
        }, cancellation, onPcm)
    }
}

