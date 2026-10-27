package com.interbus.ondaplayer

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * Operação FLAC nativo, correção do aparelho — confere se um buffer anunciado como PCM float é mesmo float.
 *
 * <p>No aparelho, com a saída em alta resolução, o som virou ruído alto e a música andou 2×: é o efeito
 * de amostras de 16 bits lidas como float (dois inteiros viram um float: metade dos quadros e valores
 * absurdos). Float de verdade vindo de um decodificador fica em [-1, 1] com folga, sem NaN e sem valores
 * minúsculos não nulos; 16 bits lidos como float dão NaN/infinito (amostras negativas), valores enormes
 * ou subnormais (amostras pequenas). Regra pura, sem Android; não move a posição do buffer.
 */
internal object FloatPcmCheck {
  const val UNKNOWN = 0
  const val VALID = 1
  const val INVALID = 2

  /** Amostras não nulas necessárias para decidir, e o máximo lido por chamada. */
  const val MIN_DECIDE = 256
  const val ENOUGH = 2048
  const val MAX_READ = 8192

  /** Acumulado entre buffers até decidir (silêncio no começo da faixa não decide nada). */
  class State {
    @JvmField var nonZero: Int = 0
    @JvmField var suspicious: Int = 0
    @JvmField var verdict: Int = UNKNOWN
  }

  @JvmStatic
  fun suspicious(x: Float): Boolean {
    if (x.isNaN() || x.isInfinite()) return true
    val a = abs(x)
    return a > 4f || (a != 0f && a < 1e-20f)
  }

  /** Lê até MAX_READ floats (ordem nativa) a partir da posição atual, sem alterá-la, e atualiza o estado. */
  @JvmStatic
  fun inspect(buffer: ByteBuffer, state: State): Int {
    if (state.verdict != UNKNOWN) return state.verdict
    val view = buffer.duplicate().order(ByteOrder.nativeOrder())
    val count = minOf(view.remaining() / 4, MAX_READ)
    val at = view.position()
    for (i in 0 until count) {
      val x = view.getFloat(at + i * 4)
      if (x == 0f) continue
      state.nonZero++
      if (suspicious(x)) state.suspicious++
    }
    if (state.nonZero >= MIN_DECIDE && state.suspicious * 10 > state.nonZero) {
      state.verdict = INVALID
    } else if (state.nonZero >= ENOUGH) {
      state.verdict = if (state.suspicious * 100 <= state.nonZero) VALID else INVALID
    }
    return state.verdict
  }
}
