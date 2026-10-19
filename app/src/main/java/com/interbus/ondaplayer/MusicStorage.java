package com.interbus.ondaplayer;

import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import java.io.File;
import java.util.*;

final class MusicStorage {
  static List<String> volumes(Context c){
    if(Build.VERSION.SDK_INT<29)return Collections.singletonList("external");
    return MusicDiscoveryPlan.volumes(MediaStore.getExternalVolumeNames(c));
  }
  static List<String> roots(Context c){
    Set<String> roots=new LinkedHashSet<>();roots.add(Environment.getExternalStorageDirectory().getAbsolutePath());
    // System-provided mount points; no search outside the two music folders.
    for(File own:c.getExternalFilesDirs(null))if(own!=null){String path=own.getAbsolutePath();int at=path.indexOf("/Android/");if(at>0)roots.add(path.substring(0,at));}
    return new ArrayList<>(roots);
  }
  static Uri initialSdMusic(Context c){
    try{StorageManager manager=c.getSystemService(StorageManager.class);for(StorageVolume volume:manager.getStorageVolumes()){
      if(volume.isRemovable()&&volume.getUuid()!=null&&Environment.MEDIA_MOUNTED.equals(volume.getState()))return DocumentsContract.buildDocumentUri("com.android.externalstorage.documents",volume.getUuid()+":Music");
    }}catch(RuntimeException ignored){}
    return null;
  }
}
