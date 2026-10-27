package com.interbus.ondaplayer

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.provider.MediaStore
import java.io.File

internal object MusicStorage {

  @JvmStatic
  fun volumes(c: Context): List<String> {
    if (Build.VERSION.SDK_INT < 29) return listOf("external")
    return MusicDiscoveryPlan.volumes(MediaStore.getExternalVolumeNames(c))
  }

  @JvmStatic
  fun roots(c: Context): List<String> {
    val roots = LinkedHashSet<String>()
    roots.add(Environment.getExternalStorageDirectory().absolutePath)
    // System-provided mount points; no search outside the two music folders.
    for (own in c.getExternalFilesDirs(null)) {
      if (own != null) {
        val path = own.absolutePath
        val at = path.indexOf("/Android/")
        if (at > 0) roots.add(path.substring(0, at))
      }
    }
    return ArrayList(roots)
  }

  @JvmStatic
  fun initialSdMusic(c: Context): Uri? {
    return try {
      val manager = c.getSystemService(StorageManager::class.java)
      for (volume in manager.storageVolumes) {
        if (volume.isRemovable && volume.uuid != null &&
          Environment.MEDIA_MOUNTED == volume.state
        ) {
          return DocumentsContract.buildDocumentUri(
            "com.android.externalstorage.documents",
            "${volume.uuid}:Music"
          )
        }
      }
      null
    } catch (_: RuntimeException) {
      null
    }
  }
}
