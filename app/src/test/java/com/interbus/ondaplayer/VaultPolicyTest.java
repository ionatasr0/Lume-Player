package com.interbus.ondaplayer;

public final class VaultPolicyTest {
  static void check(boolean ok,String what){if(!ok)throw new AssertionError(what);}
  /** Objetivo 2: o teste que o npm compilava com javac agora roda no Gradle (a regra virou Kotlin). */
  @org.junit.Test public void originalChecks() throws Exception { main(new String[0]); }
  public static void main(String[] args){
    String hash="";for(int i=0;i<32;i++)hash+="ab";
    check(VaultPolicy.blobName(hash).equals(hash+".audio"),"blob name from SHA-256");
    check(VaultPolicy.validBlobName(hash+".audio"),"valid blob");
    check(!VaultPolicy.validBlobName("../"+hash+".audio")&&!VaultPolicy.validBlobName(".tmp-a")&&!VaultPolicy.validBlobName(null),"no traversal or temp names");
    try{VaultPolicy.blobName("../x");throw new AssertionError("rejects bad hash");}catch(IllegalArgumentException expected){}
    check(VaultPolicy.hex(new byte[]{0,15,(byte)255}).equals("000fff"),"hex");
    long mb=1024L*1024;
    check(VaultPolicy.hasRoom(500*mb,100*mb),"room with reserve");
    check(!VaultPolicy.hasRoom(250*mb,100*mb),"keeps 200 MB free");
    check(VaultPolicy.hasRoom(300*mb,-1),"unknown size still needs the reserve");
    check(!VaultPolicy.hasRoom(Long.MAX_VALUE,5L*1024*mb),"absurd sizes refused");
    check(VaultPolicy.completeCopy(1234,1234)&&VaultPolicy.completeCopy(-1,10),"complete copies");
    check(!VaultPolicy.completeCopy(1234,1233)&&!VaultPolicy.completeCopy(-1,0),"truncated or empty copies refused");
    check(!VaultPolicy.deleteBlob(1)&&VaultPolicy.deleteBlob(0),"shared copy kept while referenced");
    System.out.println("Onda Vault policy checks passed");
  }
}
