package com.interbus.ondaplayer;

import java.util.*;

/** Concrete mounted volumes only: never substitute the primary volume for an SD card. */
final class MusicDiscoveryPlan {
  static List<String> volumes(Collection<String> mounted){
    Set<String> unique=new HashSet<>(mounted);unique.remove(null);unique.remove("");unique.remove("internal");unique.remove("external");
    List<String> result=new ArrayList<>(unique);
    Collections.sort(result,(a,b)->a.equals(b)?0:a.equals("external_primary")?-1:b.equals("external_primary")?1:a.compareTo(b));
    return result;
  }
}
