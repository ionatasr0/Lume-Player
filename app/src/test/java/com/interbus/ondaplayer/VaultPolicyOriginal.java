package com.interbus.ondaplayer;

import java.util.Locale;

/** Pure rules for Onda Vault, kept free of Android types so they can be tested on the JVM. */
/** Oráculo congelado: a versão Java original, antes da migração para Kotlin (Objetivo 2). Só para testes. */
final class VaultPolicyOriginal {
  private VaultPolicyOriginal(){}
  /** Free space kept untouched after a copy, so the Vault never fills the device. */
  static final long RESERVE_BYTES=200L*1024*1024;
  static final long MAX_FILE_BYTES=4L*1024*1024*1024;

  /** Blob names are the SHA-256 of the exact bytes, so identical files are stored once. */
  static String blobName(String sha256){
    if(sha256==null||!sha256.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("hash");
    return sha256+".audio";
  }
  static boolean validBlobName(String name){return name!=null&&name.matches("[0-9a-f]{64}\\.audio");}
  static String hex(byte[] digest){
    StringBuilder out=new StringBuilder(digest.length*2);
    for(byte b:digest)out.append(String.format(Locale.ROOT,"%02x",b&0xff));
    return out.toString();
  }
  /** Unknown source size (-1) is accepted; the copy itself checks space again while writing. */
  static boolean hasRoom(long usableBytes,long sourceBytes){
    if(sourceBytes>MAX_FILE_BYTES)return false;
    long needed=Math.max(0,sourceBytes)+RESERVE_BYTES;
    return usableBytes>=needed;
  }
  /** A copy is valid only if every byte arrived: same length as the source when the source reports one. */
  static boolean completeCopy(long expectedBytes,long writtenBytes){
    return writtenBytes>0&&(expectedBytes<=0||expectedBytes==writtenBytes);
  }
  /** A blob is deleted only when no library entry points to it anymore. */
  static boolean deleteBlob(int remainingReferences){return remainingReferences<=0;}
}
