package com.interbus.ondaplayer;
final class LegacyCopyPolicy {
  static boolean retire(boolean linked,boolean committed,boolean readable,boolean inUse,long actualSize,long actualModified,long verifiedSize,long verifiedModified){
    return linked&&committed&&readable&&!inUse&&verifiedSize>=0&&verifiedModified>=0&&actualSize==verifiedSize&&actualModified==verifiedModified;
  }
}
