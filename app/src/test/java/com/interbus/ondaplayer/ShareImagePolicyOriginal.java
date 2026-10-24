package com.interbus.ondaplayer;

import java.io.File;
import java.io.IOException;

/** Pure rules for the narrow, read-only file provider. */
/** Oráculo congelado: a versão Java original, antes da migração para Kotlin (Objetivo 2). Só para testes. */
final class ShareImagePolicyOriginal {
  static final int SIZE=1080,MAX_BYTES=3*1024*1024,MAX_BASE64=4*1024*1024;
  /** 0.14.2.4: cartão story em JPEG (1080×1920) além dos PNG do Onda Share. */
  static final int STORY_WIDTH=1080,STORY_HEIGHT=1920;
  static boolean validName(String name){return name!=null&&name.matches("[a-f0-9-]{36}\\.(png|jpg)");}
  static String mime(String name){return name!=null&&name.endsWith(".jpg")?"image/jpeg":"image/png";}
  static File resolve(File root,String name)throws IOException{
    if(!validName(name))throw new IOException("Invalid share name");
    File file=new File(root,name).getCanonicalFile();
    if(!root.getCanonicalFile().equals(file.getParentFile()))throw new IOException("Outside share directory");
    return file;
  }
  private ShareImagePolicyOriginal(){}
}
