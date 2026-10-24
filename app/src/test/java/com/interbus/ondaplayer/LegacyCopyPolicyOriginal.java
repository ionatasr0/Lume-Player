package com.interbus.ondaplayer;
/** Oráculo congelado: a versão Java original, antes da migração para Kotlin (Objetivo 2). Só para testes. */
final class LegacyCopyPolicyOriginal {
  static boolean retire(boolean linked,boolean committed,boolean readable,boolean inUse,long actualSize,long actualModified,long verifiedSize,long verifiedModified){
    return linked&&committed&&readable&&!inUse&&verifiedSize>=0&&verifiedModified>=0&&actualSize==verifiedSize&&actualModified==verifiedModified;
  }
}
