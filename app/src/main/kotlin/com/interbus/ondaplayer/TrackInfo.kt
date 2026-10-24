package com.interbus.ondaplayer

import org.json.JSONObject
import java.util.Locale

/**
 * Objetivo 2 — dados de uma música como o app (WebView) os envia ao nativo, num tipo só.
 *
 * Os campos de texto ficam `null` quando o org.json usaria o padrão de `optString(nome, padrão)`, para
 * manter a regra antiga: o padrão só entra nesse caso (uma string vazia continua vazia).
 */
internal data class TrackInfo(
    val id: String,
    val title: String?,
    val artist: String?,
    val album: String?,
    /** Duração em ms (0 quando desconhecida), como `(long)(optDouble("duration",0)*1000)`. */
    val durationMs: Long,
    val fileName: String?,
    val format: String?,
    val sampleRate: Int,
    val bitDepth: Int,
    val channels: Int,
    val video: Boolean,
) {
    fun titleOr(fallback: String): String = title ?: fallback
    fun artistOr(fallback: String): String = artist ?: fallback
    fun albumOr(fallback: String): String = album ?: fallback
    /** "FLAC · 24 bits · 96 kHz · 2 canais" (só o que se sabe). */
    fun formatLabel(): String = AudioText.formatLabel(format, bitDepth, sampleRate, channels)
    fun durationLabel(): String = AudioText.clock(durationMs)

    companion object {
        @JvmStatic fun from(json: JSONObject?): TrackInfo {
            if (json == null) return EMPTY
            // O org.json devolve o próprio padrão quando decide que o valor falta; um marcador único
            // reproduz isso para qualquer padrão depois (titleOr/artistOr), em qualquer versão do org.json.
            fun text(key: String): String? = json.optString(key, ABSENT).takeUnless { it === ABSENT }
            return TrackInfo(
                id = json.optString("id"),
                title = text("title"), artist = text("artist"), album = text("album"),
                durationMs = durationMs(json),
                fileName = text("fileName"), format = text("format"),
                sampleRate = json.optInt("sampleRate", 0), bitDepth = json.optInt("bitDepth", 0), channels = json.optInt("channels", 0),
                video = json.optBoolean("video"),
            )
        }

        /** O mesmo cálculo usado no serviço: segundos (double) do JSON para ms; NaN e ausente viram 0. */
        @JvmStatic fun durationMs(json: JSONObject?): Long = if (json == null) 0L else (json.optDouble("duration", 0.0) * 1000).toLong()

        @JvmField val EMPTY = TrackInfo("", null, null, null, 0, null, null, 0, 0, 0, false)
        private val ABSENT: String = StringBuilder().append('\u0000').append('?').toString()
    }
}

/** Formatação de áudio em pt-BR, igual à interface web (vírgula decimal, "kHz", relógio m:ss). */
internal object AudioText {
    private val PT_BR: Locale = Locale.forLanguageTag("pt-BR")

    /** 44100 → "44,1 kHz"; 96000 → "96 kHz"; 0 ou negativo → "". */
    @JvmStatic fun khz(rate: Int): String {
        if (rate <= 0) return ""
        // Uma casa decimal, sem ",0" (como toLocaleString('pt-BR',{maximumFractionDigits:1})).
        val value = Math.round(rate / 100.0) / 10.0
        val text = if (value == Math.floor(value)) value.toLong().toString() else String.format(PT_BR, "%.1f", value)
        return "$text kHz"
    }

    /** Relógio da interface: 245_000 → "4:05"; 3_725_000 → "1:02:05"; negativo vira 0. */
    @JvmStatic fun clock(ms: Long): String {
        val total = Math.max(0L, Math.round(ms / 1000.0))
        val h = total / 3600
        val m = total % 3600 / 60
        val s = total % 60
        return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s) else String.format(Locale.ROOT, "%d:%02d", m, s)
    }

    @JvmStatic fun formatLabel(format: String?, bits: Int, sampleRate: Int, channels: Int): String = listOfNotNull(
        format?.trim()?.takeIf { it.isNotEmpty() },
        if (bits > 0) "$bits bits" else null,
        khz(sampleRate).takeIf { it.isNotEmpty() },
        if (channels > 0) "$channels ${if (channels == 1) "canal" else "canais"}" else null,
    ).joinToString(" · ")
}
