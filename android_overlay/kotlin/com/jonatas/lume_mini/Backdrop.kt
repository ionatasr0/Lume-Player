package com.jonatas.lume_mini

import android.content.Context
import android.graphics.Bitmap
import androidx.core.graphics.scale
import java.io.ByteArrayOutputStream
import kotlin.math.sqrt

/**
 * O fundo desfocado do player, já pronto e pequenino: esticar uma imagem de 96 px custa quase nada,
 * ao contrário de desfocar a tela inteira a cada quadro. A conta é a mesma do ArtCache do Lume.
 */
object Backdrop {
    /** Força do desfoque em fração da largura: o blur "Médio" do Lume no player. */
    private const val SIGMA = 0.057f * 100f / 90f

    /** A imagem em PNG. Nulo se a faixa não tem capa. */
    fun of(context: Context, trackId: Long, file: String? = null): ByteArray? {
        val cover = (if (file == null) null else ArtSource.photo(file, 320)) ?: ArtSource.decode(context, trackId, 320) ?: return null
        val out = ByteArrayOutputStream()
        // PNG: em JPEG os blocos de compressão apareceriam na tela cheia.
        blur(cover).compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray()
    }

    private fun blur(src: Bitmap): Bitmap {
        val k = 96f / maxOf(src.width, src.height)
        val w = (src.width * k).toInt().coerceAtLeast(8)
        val h = (src.height * k).toInt().coerceAtLeast(8)
        val px = IntArray(w * h)
        src.scale(w, h).getPixels(px, 0, w, 0, 0, w, h)
        // Três caixas seguidas com desvio σ/√3 cada dão um desfoque quase gaussiano de desvio σ.
        val s = SIGMA * maxOf(w, h) / sqrt(3f)
        val r = ((sqrt(12f * s * s + 1f) - 1f) / 2f).toInt().coerceIn(1, 24)
        val tmp = IntArray(w * h)
        repeat(3) {
            boxPass(px, tmp, w, h, r, horizontal = true)
            boxPass(tmp, px, w, h, r, horizontal = false)
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    /** Média móvel de largura 2r+1 numa direção, com a borda repetida. */
    private fun boxPass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val lines = if (horizontal) h else w
        val len = if (horizontal) w else h
        val step = if (horizontal) 1 else w
        val div = 2 * r + 1
        for (line in 0 until lines) {
            val start = if (horizontal) line * w else line
            var a = 0; var rr = 0; var g = 0; var b = 0
            for (i in -r..r) {
                val c = src[start + i.coerceIn(0, len - 1) * step]
                a += c ushr 24; rr += (c shr 16) and 0xFF; g += (c shr 8) and 0xFF; b += c and 0xFF
            }
            for (i in 0 until len) {
                dst[start + i * step] = ((a / div) shl 24) or ((rr / div) shl 16) or ((g / div) shl 8) or (b / div)
                val out = src[start + (i - r).coerceIn(0, len - 1) * step]
                val inn = src[start + (i + r + 1).coerceIn(0, len - 1) * step]
                a += (inn ushr 24) - (out ushr 24)
                rr += ((inn shr 16) and 0xFF) - ((out shr 16) and 0xFF)
                g += ((inn shr 8) and 0xFF) - ((out shr 8) and 0xFF)
                b += (inn and 0xFF) - (out and 0xFF)
            }
        }
    }
}
