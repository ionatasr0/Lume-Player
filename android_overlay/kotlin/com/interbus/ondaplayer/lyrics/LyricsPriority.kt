package com.interbus.ondaplayer.lyrics

/**
 * Qual letra vai para a tela, entre a online e a do arquivo da música.
 *
 * - A online vem primeiro: a recém-buscada ou, sem internet, a cópia guardada no aparelho.
 * - A do arquivo (embutida ou .lrc/.ttml) entra quando a online não veio: sem internet,
 *   erro, demora ou nenhum resultado.
 * - Exceção: se a online só tem texto parado e o arquivo tem letra sincronizada, fica a do
 *   arquivo — trocar uma letra que acompanha a música por uma parada seria piorar.
 *
 * Sem Android aqui dentro: dá para testar no JVM.
 */
internal object LyricsPriority {
    /** @param rank 0 = texto parado, 1+ = sincronizada (ver LyricsRepository.rank). */
    fun choose(online: Lyrics?, local: () -> Lyrics?, rank: (Lyrics) -> Int): Lyrics? {
        val o = online?.takeIf { !it.isEmpty }?.copy(origin = LyricsOrigin.Online)
        if (o != null && rank(o) > 0) return o
        val l = local()?.takeIf { !it.isEmpty }?.copy(origin = LyricsOrigin.File)
        return when {
            o == null -> l
            l != null && rank(l) > 0 -> l
            else -> o
        }
    }

    /** Imagem, áudio ou outro binário escolhido por engano não vira "letra". */
    fun looksLikeText(text: String): Boolean {
        if ('\u0000' in text) return false
        val bad = text.count { it == '\uFFFD' || (it < ' ' && it != '\n' && it != '\r' && it != '\t') }
        return bad * 50 <= text.length
    }
}

/** Qual letra a pessoa quer para uma música (menu do selo, na tela de letras). */
enum class LyricsChoice(val label: String) {
    /** Online primeiro, depois a cópia salva, depois a da faixa. O padrão. */
    Auto("Letra automática"),
    /** A que já vem com a faixa: embutida ou .lrc/.ttml ao lado dela. */
    Track("Da faixa"),
    /** O arquivo que a pessoa escolheu. */
    Chosen("Arquivo escolhido"),
}

/** Passo do ajuste de sincronia. */
const val LYRICS_SHIFT_STEP_MS = 500L

/**
 * Desloca todos os tempos da letra. Negativo = a letra aparece antes (adiantar);
 * positivo = depois (atrasar). Tempos "não informados" (-1) ficam como estão.
 */
fun Lyrics.shifted(ms: Long): Lyrics {
    if (ms == 0L || synced.isEmpty()) return this
    fun t(v: Long) = if (v < 0) v else (v + ms).coerceAtLeast(0)
    fun w(list: List<LyricWord>) = list.map { it.copy(timeMs = t(it.timeMs), endMs = t(it.endMs)) }
    return copy(synced = synced.map { it.copy(timeMs = t(it.timeMs), endMs = t(it.endMs), words = w(it.words), background = w(it.background)) })
}

/** "+0,5 s", "−1,0 s", "0 s". */
fun shiftLabel(ms: Long): String = when {
    ms == 0L -> "0 s"
    else -> (if (ms > 0) "+" else "−") + "%d,%d s".format(kotlin.math.abs(ms) / 1000, kotlin.math.abs(ms) % 1000 / 100)
}

/** Espera uma tarefa por um tempo; se passar, segue sem ela e recebe o resultado depois. */
internal object Deadline {
    /**
     * Roda [block] em [executor] e espera até [ms]. Respondeu a tempo: devolve o resultado.
     * Passou do prazo: chama [onTimeout], devolve null e, se a tarefa terminar com algo,
     * entrega em [late] (na thread do executor). Erro: null.
     */
    fun <T : Any> run(
        executor: java.util.concurrent.ExecutorService,
        ms: Long,
        block: () -> T?,
        onTimeout: () -> Unit = {},
        late: (T) -> Unit = {},
    ): T? {
        val job = executor.submit(java.util.concurrent.Callable { block() })
        return try {
            job.get(ms, java.util.concurrent.TimeUnit.MILLISECONDS)
        } catch (_: java.util.concurrent.TimeoutException) {
            onTimeout()
            executor.execute { runCatching { job.get() }.getOrNull()?.let(late) }
            null
        } catch (_: Exception) {
            null
        }
    }
}
