package com.interbus.ondaplayer;

import java.io.File;
import java.io.IOException;

/** Pure rules for the narrow, read-only file provider. */
public final class ShareImagePolicy {
  static final int SIZE=1080,MAX_BYTES=3*1024*1024,MAX_BASE64=4*1024*1024;
  static boolean validName(String name){return name!=null&&name.matches("[a-f0-9-]{36}\\.png");}
  static File resolve(File root,String name)throws IOException{
    if(!validName(name))throw new IOException("Invalid share name");
    File file=new File(root,name).getCanonicalFile();
    if(!root.getCanonicalFile().equals(file.getParentFile()))throw new IOException("Outside share directory");
    return file;
  }
  private ShareImagePolicy(){}
}
