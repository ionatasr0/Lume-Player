package com.interbus.ondaplayer

import kotlin.math.abs

/**
 * Operação FLAC nativo / Objetivo 3 — quando o Onda entrega o áudio ao Android sem reduzir para 16 bits.
 *
 * <p>No Media3 (DefaultAudioSink 1.11.1), a saída em float PCM e os processadores próprios são
 * excludentes: com float ligado, a cadeia vira só "trimming + channel mapping + ToFloat" e o
 * processador do Onda (Forçar volume, Audio Lab) e o Sonic (velocidade) ficam de fora.
 * Objetivo 3: não há mais chave de alta resolução e a normalização não bloqueia nada, porque
 * ela virou um ganho fixo aplicado no volume (NormalizationPolicy). O caminho fiel é o padrão;
 * só o que recalcula amostras usa o caminho processado. Regra pura, sem Android.
 */
internal object HiResPolicy {

  /** O que impede a saída fiel agora (vazio = pode usar). Ordem fixa: aparece assim no diagnóstico. */
  @JvmStatic
  fun blocker(audioLab: Boolean, boost: Float, speed: Float): String {
    if (audioLab) return "Audio Lab ligado"
    if (!(boost <= 1.0001f)) return "Forçar volume acima de 100%"
    if (!(abs(speed - 1f) < 0.001f)) return "Velocidade diferente de 1×"
    return ""
  }

  @JvmStatic
  fun faithful(audioLab: Boolean, boost: Float, speed: Float): Boolean =
    blocker(audioLab, boost, speed).isEmpty()

  /** Nome do formato PCM entregue ao AudioTrack (constantes de android.media.AudioFormat). */
  @JvmStatic
  fun encodingName(encoding: Int): String = when (encoding) {
    2 -> "PCM 16 bits"
    3 -> "PCM 8 bits"
    4 -> "PCM float 32 bits"
    21 -> "PCM 24 bits"
    22 -> "PCM 32 bits"
    else -> if (encoding <= 0) "—" else "Codificação $encoding"
  }

  /** Profundidade útil de um formato PCM do Media3 (C.ENCODING_*): float carrega 24 bits sem perda. */
  @JvmStatic
  fun effectiveBits(encoding: Int): Int = when (encoding) {
    2 -> 16
    3 -> 8
    4 -> 24
    21 -> 24
    22 -> 32
    else -> 0
  }

  /**
   * Resumo honesto para a interface: se o arquivo chega ao Android com a profundidade original.
   * Não fala em bit-perfect: o mixer do Android ainda pode reamostrar e misturar.
   */
  @JvmStatic
  fun verdict(sourceBits: Int, deliveredBits: Int, processed: Boolean): String {
    if (sourceBits <= 0 || deliveredBits <= 0) return "Toque uma música para conferir"
    if (processed) return "Processado pelo Onda (Forçar volume, Audio Lab ou velocidade)"
    if (deliveredBits >= sourceBits) return "Entregue ao Android sem reduzir bits"
    return "Reduzido de $sourceBits para $deliveredBits bits antes do Android"
  }
}
