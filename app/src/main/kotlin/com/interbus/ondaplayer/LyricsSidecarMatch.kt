package com.interbus.ondaplayer

import java.text.Normalizer
import java.util.Locale

/**
 * Qual .lrc da pasta pertence à música. Regra pura (sem Android), em ordem:
 * 1. o nome do arquivo de áudio com .lrc (sem diferença de maiúsculas) — a regra de sempre;
 * 2. o mesmo nome ignorando acentos, espaços repetidos, "_" e pontuação ("01_Minha Musica.lrc" ≈ "01 - Minha Música.flac");
 * 3. o título da faixa ou "Artista - Título" (players como o Musixmatch salvam assim).
 * Em cada etapa, dois candidatos = não escolhe nenhum (nunca adivinha).
 */
internal object LyricsSidecarMatch {
    @JvmStatic fun pick(candidates: List<String>, audioName: String, title: String = "", artist: String = ""): String? {
        val lrc = candidates.filter { it.lowercase(Locale.ROOT).endsWith(".lrc") && it.length > 4 }.distinct()
        if (lrc.isEmpty()) return null
        val base = audioName.substringBeforeLast('.', audioName).takeIf { audioName.lastIndexOf('.') > 0 } ?: audioName
        if (base.isBlank()) return null
        unique(lrc.filter { it.dropLast(4).equals(base, true) })?.let { return it }
        val key = loose(base)
        if (key.isNotEmpty()) unique(lrc.filter { loose(it.dropLast(4)) == key })?.let { return it }
        val names = listOfNotNull(
            loose(title).takeIf { it.isNotEmpty() },
            if (artist.isNotBlank() && title.isNotBlank()) loose("$artist - $title") else null,
            if (artist.isNotBlank() && title.isNotBlank()) loose("$title - $artist") else null
        ).distinct()
        if (names.isEmpty()) return null
        return unique(lrc.filter { loose(it.dropLast(4)) in names })
    }
    private fun unique(list: List<String>): String? = list.singleOrNull()
    /** Minúsculas, sem acentos, só letras e números separados por um espaço. */
    @JvmStatic fun loose(value: String): String {
        val plain = Normalizer.normalize(value, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        return plain.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
    }
}

/** Arquivo escolhido à mão: aceita pelo conteúdo (texto de letra), não pela extensão do nome. */
internal object LyricsFileCheck {
    @JvmStatic fun looksLikeText(text: String): Boolean {
        if (text.isBlank() || text.indexOf('\u0000') >= 0) return false
        var control = 0
        for (ch in text) if (ch < ' ' && ch != '\n' && ch != '\r' && ch != '\t') control++
        return control * 100 <= text.length
    }
}
