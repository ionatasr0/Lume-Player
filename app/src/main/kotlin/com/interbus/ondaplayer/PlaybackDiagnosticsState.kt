package com.interbus.ondaplayer

import org.json.JSONObject

/** Objetivo 2 — linhas do "Diagnóstico da reprodução", iguais às da interface web (audio-fidelity.js). */
internal data class DiagnosticsRow(val label: String, val value: String)

internal data class PlaybackDiagnosticsState(val rows: List<DiagnosticsRow>, val explorerReport: String = "") {
    fun report(): String = "Onda — diagnóstico da reprodução\n" + rows.joinToString("\n") { "${it.label}: ${it.value}" } + if (explorerReport.isNotEmpty()) "\n\nExplorer (amostras brutas):\n$explorerReport" else ""

    companion object {
        private val MIME = mapOf("audio/flac" to "FLAC", "audio/mpeg" to "MP3", "audio/mp4a-latm" to "AAC", "audio/opus" to "Opus",
            "audio/vorbis" to "Vorbis", "audio/raw" to "PCM", "audio/alac" to "ALAC")
        private fun mimeName(mime: String): String = MIME[mime] ?: mime.removePrefix("audio/").uppercase()
        private fun JSONObject.text(key: String): String = if (isNull(key)) "" else optString(key, "")
        private fun join(vararg parts: String) = parts.filter { it.isNotEmpty() }.joinToString(" · ")

        /** Igual ao `decimal` do audio-fidelity.js: uma casa, vírgula, nunca "-0". */
        @JvmStatic fun decimal(value: Double): String {
            val r = Math.round(value * 10) / 10.0
            if (r == 0.0 || !r.isFinite()) return "0"
            val whole = r == Math.floor(r)
            return (if (whole) r.toLong().toString() else String.format(java.util.Locale.ROOT, "%.1f", r)).replace('.', ',')
        }

        /** Igual ao `normalizationText` do audio-fidelity.js. */
        @JvmStatic fun normalizationText(n: JSONObject): String {
            val source = n.text("source")
            if (!n.optBoolean("enabled") || source == "off") return "Desligada"
            val gain = n.optDouble("gainDb", 0.0)
            if (source == "interim") return "Medindo esta música · ganho provisório de ${decimal(gain)} dB no volume"
            if (source == "measured" || source == "replaygain") {
                if (!n.has("lufs") || n.isNull("lufs")) return "Silêncio · sem ganho"
                val origin = if (source == "replaygain") "ReplayGain do arquivo" else "medida pelo Onda"
                return "${decimal(n.optDouble("lufs"))} LUFS ($origin) · " +
                    if (Math.round(gain * 10) < 0) "${decimal(gain)} dB no volume, sem alterar o áudio" else "no alvo ou abaixo dele, sem corte"
            }
            return "Sem ganho"
        }

        private fun explorerRows(d: JSONObject): List<DiagnosticsRow> {
            val samples = d.optJSONObject("explorerLatency")?.optJSONArray("samples") ?: return emptyList()
            if (samples.length() == 0) return emptyList()
            val last = samples.optJSONObject(samples.length() - 1) ?: return emptyList()
            val n = last.optJSONObject("nativeMs") ?: JSONObject()
            val rows = arrayListOf(DiagnosticsRow("Explorer · amostras", samples.length().toString()))
            if (last.has("webTapToCommandMs")) rows += DiagnosticsRow("Explorer · toque → comando", "${decimal(last.optDouble("webTapToCommandMs"))} ms (WebView)")
            if (n.has("previewReady") && n.has("previewStart")) rows += DiagnosticsRow("Explorer · resolver arquivo", "${decimal(n.optDouble("previewReady") - n.optDouble("previewStart"))} ms")
            rows += DiagnosticsRow("Explorer · ponte → áudio", if (n.has("audioAdvancing")) "${decimal(n.optDouble("audioAdvancing"))} ms (Media3; sem medir saída física)" else if (n.has("error")) "Falha nesta tentativa" else "Ainda sem evento de áudio")
            return rows
        }

        @JvmStatic fun fromJson(json: String?): PlaybackDiagnosticsState {
            val d = try { JSONObject(json ?: "{}") } catch (_: org.json.JSONException) { JSONObject() }
            val s = d.optJSONObject("source")
            val explorer = explorerRows(d)
            val raw = d.optJSONObject("explorerLatency")?.takeIf { explorer.isNotEmpty() }?.toString(2).orEmpty()
            if (d.optBoolean("idle") || s == null) return PlaybackDiagnosticsState(listOf(DiagnosticsRow("Reprodução", "Toque uma música para ver o diagnóstico")) + explorer, raw)
            val o = d.optJSONObject("output") ?: JSONObject()
            val rows = ArrayList<DiagnosticsRow>()
            val bits = s.optInt("bits", 0); val channels = s.optInt("channels", 0); val bitrate = s.optLong("bitrate", 0)
            rows += DiagnosticsRow("Arquivo", join(mimeName(s.text("mime")), AudioText.khz(s.optInt("sampleRate", 0)),
                if (bits != 0) "$bits bits" else "", if (channels != 0) "$channels ${if (channels == 1) "canal" else "canais"}" else "",
                if (bits == 0 && bitrate > 0) "${Math.round(bitrate / 1000.0)} kbps" else ""))
            rows += DiagnosticsRow("Decodificador", d.text("decoder").ifEmpty { "—" })
            d.text("decoderCompatibility").takeIf { it.isNotEmpty() }?.let {
                rows += DiagnosticsRow("Compatibilidade", it)
            }
            rows += DiagnosticsRow("Saída do decodificador", d.text("decoderOutput").ifEmpty { "—" })
            val outRate = o.optInt("sampleRate", 0)
            rows += DiagnosticsRow("Entregue ao Android", join(o.text("encoding"), AudioText.khz(outRate)).ifEmpty { "—" })
            val blocker = d.text("blocker")
            rows += DiagnosticsRow("Caminho do Onda", if (d.text("path") == "fiel") "Fiel (sem processamento do Onda)" else "Processado" + if (blocker.isNotEmpty()) " · $blocker" else "")
            d.optJSONObject("normalization")?.let { rows += DiagnosticsRow("Normalização", normalizationText(it)) }
            val mixer = d.optInt("mixerSampleRate", 0)
            if (mixer > 0) {
                val resample = outRate > 0 && outRate != mixer
                rows += DiagnosticsRow("Mixer do Android", AudioText.khz(mixer) + if (resample) " · o Android converte ${AudioText.khz(outRate)} para ${AudioText.khz(mixer)}" else "")
            }
            d.optJSONObject("device")?.let { dv ->
                val rates = (0 until (dv.optJSONArray("sampleRates")?.length() ?: 0)).map { dv.getJSONArray("sampleRates").optInt(it, 0) }.filter { it > 0 }
                val name = dv.text("name")
                rows += DiagnosticsRow("Saída", join(dv.text("type"), if (name.isNotEmpty() && name != "null") name else "",
                    if (rates.isNotEmpty()) "aceita " + rates.joinToString(", ") { AudioText.khz(it) } else ""))
                if (dv.has("bitPerfectAvailable")) rows += DiagnosticsRow("Bit-perfect do Android",
                    if (dv.optBoolean("bitPerfectAvailable")) "Disponível nesta saída (o Onda ainda não usa)" else "Não disponível nesta saída")
            }
            rows += DiagnosticsRow("Resultado", d.text("verdict").ifEmpty { "—" })
            return PlaybackDiagnosticsState(rows + explorer, raw)
        }
    }
}
