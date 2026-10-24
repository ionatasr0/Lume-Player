package com.interbus.ondaplayer;

/**
 * Operação FLAC nativo — quando o Onda pode entregar o áudio ao Android sem reduzir para 16 bits.
 *
 * <p>No Media3 (DefaultAudioSink 1.11.1), a saída em float PCM e os processadores próprios são
 * excludentes: com float ligado, a cadeia vira só "trimming + channel mapping + ToFloat" e o
 * processador do Onda (normalização, Forçar volume, Audio Lab) e o Sonic (velocidade) ficam de fora.
 * Por isso o caminho fiel só entra quando nada disso está em uso. Regra pura, sem Android.
 */
final class HiResPolicy {
  private HiResPolicy(){}

  /** O que impede a saída fiel agora (vazio = pode usar). Ordem fixa: aparece assim no diagnóstico. */
  static String blocker(boolean enabled,boolean normalization,boolean audioLab,float boost,float speed){
    if(!enabled)return "Saída em alta resolução desligada";
    if(normalization)return "Normalização de volume ligada";
    if(audioLab)return "Audio Lab ligado";
    if(!(boost<=1.0001f))return "Forçar volume acima de 100%";
    if(!(Math.abs(speed-1f)<0.001f))return "Velocidade diferente de 1×";
    return "";
  }
  static boolean faithful(boolean enabled,boolean normalization,boolean audioLab,float boost,float speed){
    return blocker(enabled,normalization,audioLab,boost,speed).isEmpty();
  }
  /** Nome do formato PCM entregue ao AudioTrack (constantes de android.media.AudioFormat). */
  static String encodingName(int encoding){
    switch(encoding){
      case 2:return "PCM 16 bits";
      case 3:return "PCM 8 bits";
      case 4:return "PCM float 32 bits";
      case 21:return "PCM 24 bits";
      case 22:return "PCM 32 bits";
      default:return encoding<=0?"—":"Codificação "+encoding;
    }
  }
  /** Profundidade útil de um formato PCM do Media3 (C.ENCODING_*): float carrega 24 bits sem perda. */
  static int effectiveBits(int encoding){
    switch(encoding){
      case 2:return 16;case 3:return 8;case 4:return 24;case 21:return 24;case 22:return 32;
      default:return 0;
    }
  }
  /**
   * Resumo honesto para a interface: se o arquivo chega ao Android com a profundidade original.
   * Não fala em bit-perfect: o mixer do Android ainda pode reamostrar e misturar.
   */
  static String verdict(int sourceBits,int deliveredBits,boolean processed){
    if(sourceBits<=0||deliveredBits<=0)return "Toque uma música para conferir";
    if(processed)return "Processado pelo Onda (normalização, volume ou Audio Lab)";
    if(deliveredBits>=sourceBits)return "Entregue ao Android sem reduzir bits";
    return "Reduzido de "+sourceBits+" para "+deliveredBits+" bits antes do Android";
  }
}
