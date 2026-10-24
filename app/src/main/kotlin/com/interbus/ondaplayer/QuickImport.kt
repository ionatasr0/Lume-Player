package com.interbus.ondaplayer

import java.security.MessageDigest
import java.util.Locale

/**
 * Onda 1.0.3 — adição rápida à biblioteca (estrela na pasta).
 *
 * A importação completa lia o arquivo inteiro para calcular o SHA-256 e abria o decodificador de
 * cada música antes de mostrá-la. A leitura rápida guarda a referência com o que o índice do
 * Android já sabe; formato real, taxa de amostragem e capa em alta chegam depois, em segundo plano.
 * Regras puras, sem Android: testáveis na JVM e chamadas pelo NativeExplorer (Java).
 */
internal object QuickImport {
    /** Prefixo que separa a identidade rápida do SHA-256 completo ("sha256:"). */
    const val HASH_PREFIX = "quick:"

    private val EXTENSIONS = mapOf(
        "flac" to "FLAC", "mp3" to "MP3", "m4a" to "M4A", "aac" to "AAC", "ogg" to "OGG", "oga" to "OGG",
        "opus" to "OPUS", "wav" to "WAV", "wave" to "WAV", "aif" to "AIFF", "aiff" to "AIFF", "alac" to "ALAC",
        "wma" to "WMA", "amr" to "AMR", "mka" to "MKA", "ape" to "APE", "wv" to "WV", "dsf" to "DSF", "dff" to "DFF"
    )
    private val MIMES = mapOf(
        "audio/flac" to "FLAC", "audio/x-flac" to "FLAC", "audio/mpeg" to "MP3", "audio/mp3" to "MP3",
        "audio/mp4" to "M4A", "audio/x-m4a" to "M4A", "audio/aac" to "AAC", "audio/ogg" to "OGG",
        "audio/opus" to "OPUS", "audio/wav" to "WAV", "audio/x-wav" to "WAV", "audio/aiff" to "AIFF", "audio/x-aiff" to "AIFF"
    )

    /**
     * Identidade sem ler o arquivo: endereço do original + tamanho + data. Muda quando o arquivo
     * muda (tamanho ou data), o que basta para separar duplicatas na mesma referência.
     */
    @JvmStatic
    fun quickHash(uri: String, size: Long, modified: Long): String {
        val digest = MessageDigest.getInstance("SHA-256").digest("$uri|$size|$modified".toByteArray(Charsets.UTF_8))
        return HASH_PREFIX + digest.joinToString("") { String.format(Locale.ROOT, "%02x", it.toInt() and 255) }
    }

    @JvmStatic
    fun isQuickHash(hash: String?): Boolean = hash != null && hash.startsWith(HASH_PREFIX)

    /** Formato pelo nome do arquivo; sem extensão conhecida, pelo tipo informado pelo Android. */
    @JvmStatic
    fun format(fileName: String?, mime: String?): String {
        val ext = fileName.orEmpty().substringAfterLast('.', "").lowercase(Locale.ROOT)
        EXTENSIONS[ext]?.let { return it }
        MIMES[mime.orEmpty().lowercase(Locale.ROOT)]?.let { return it }
        return ext.uppercase(Locale.ROOT).ifEmpty { "Áudio" }
    }

    /** Título vazio vira o nome do arquivo sem extensão. */
    @JvmStatic
    fun title(tag: String?, fileName: String?): String {
        val clean = tag.orEmpty().trim()
        if (clean.isNotEmpty() && clean != "<unknown>") return clean
        val name = fileName.orEmpty().trim()
        val dot = name.lastIndexOf('.')
        return (if (dot > 0) name.substring(0, dot) else name).ifEmpty { "Sem título" }
    }

    @JvmStatic
    fun artist(tag: String?): String {
        val clean = tag.orEmpty().trim()
        return if (clean.isEmpty() || clean == "<unknown>") "Artista desconhecido" else clean
    }

    /** O filtro "Só FLAC" na leitura rápida usa o formato aparente; a conferência fina vem depois. */
    @JvmStatic
    fun acceptsFlacFilter(flacOnly: Boolean, fileName: String?, mime: String?): Boolean = !flacOnly || format(fileName, mime) == "FLAC"

    /** Itens por lote enviado à interface: grande o bastante para poucas idas e vindas. */
    const val BATCH = 100
}
