package com.interbus.ondaplayer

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
}
