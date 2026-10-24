package com.interbus.ondaplayer;
import java.util.Arrays;
public final class DirectStoragePolicyTest {
  static void check(boolean value){if(!value)throw new AssertionError();}
  static void range(String header,long length,long first,long last){check(Arrays.equals(NativeMediaRange.parse(header,length),new long[]{first,last}));}
  /** Objetivo 2: o teste que o npm compilava com javac agora roda no Gradle (a regra virou Kotlin). */
  @org.junit.Test public void originalChecks() throws Exception { main(new String[0]); }
  public static void main(String[] args){
    check(LegacyCopyPolicy.retire(true,true,true,false,100,200,100,200));
    check(!LegacyCopyPolicy.retire(false,true,true,false,100,200,100,200));
    check(!LegacyCopyPolicy.retire(true,false,true,false,100,200,100,200));
    check(!LegacyCopyPolicy.retire(true,true,false,false,100,200,100,200));
    check(!LegacyCopyPolicy.retire(true,true,true,true,100,200,100,200));
    check(!LegacyCopyPolicy.retire(true,true,true,false,100,201,100,200));
    check(!LegacyCopyPolicy.retire(true,true,true,false,101,200,100,200));
    check(!LegacyCopyPolicy.retire(true,true,true,false,100,200,-1,-1));
    range("bytes=0-9",100,0,9);range("bytes=10-",100,10,99);range("bytes=-12",100,88,99);range("bytes=0-999",100,0,99);
    range("bytes=5000000000-",6000000000L,5000000000L,5999999999L);range("bytes=100-",100,-1,-1);range("bytes=-0",100,-1,-1);range("bytes=20-10",100,-1,-1);range("bytes=0-1,5-6",100,-1,-1);
    check(NativeMediaRange.parse(null,100)==null);check(NativeMediaRange.parse("bytes=0-",-1)==null);
    System.out.println("Direct storage policies passed: commit/read/access gates, active playback, changed files, large and invalid ranges.");
  }
}
