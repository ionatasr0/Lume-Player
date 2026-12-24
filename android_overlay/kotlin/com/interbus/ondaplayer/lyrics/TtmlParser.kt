package com.interbus.ondaplayer.lyrics

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader

/**
 * TTML, o formato de letras do Apple Music, que já traz o tempo de cada palavra:
 *
 *   <p begin="00:12.400" end="00:15.100">
 *     <span begin="00:12.400" end="00:12.900">Que</span> <span begin="00:12.900" …>a</span> …
 *   </p>
 *
 * - <p> com <span begin> = palavra por palavra (spans colados = sílabas).
 * - <p> sem span = linha por linha.
 * - <span ttm:role="x-bg"> = voz de fundo; tradução e romanização ficam de fora por enquanto.
 */
object TtmlParser {

    fun looksLikeTtml(text: String): Boolean {
        val head = text.trimStart().take(400)
        return head.startsWith("<") && head.contains("<tt", ignoreCase = true)
    }

    fun parse(text: String, source: String): Lyrics? = runCatching { doParse(text, source) }.getOrNull()

    private fun doParse(text: String, source: String): Lyrics? {
        val p = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            setInput(StringReader(text.removePrefix("\uFEFF")))
        }
        return read(p, source)
    }

    /** Um <span> aberto. `skip` = tradução/romanização; `background` = dentro da voz de fundo. */
    private class Span(val begin: Long?, val end: Long?, val background: Boolean, val skip: Boolean) {
        val text = StringBuilder()
        var hasChild = false
    }

    /** Separado do [parse] para os testes usarem outro leitor de XML. */
    internal fun read(p: XmlPullParser, source: String): Lyrics? {
        val lines = ArrayList<LyricLine>()

        var inLine = false
        var lineStart = 0L
        var lineEnd = -1L
        val lineText = StringBuilder()
        val words = ArrayList<LyricWord>()
        val background = ArrayList<LyricWord>()
        val spans = ArrayList<Span>()

        var event = p.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "p" -> {
                        // Algumas exportações não põem tempo no <p>: aí vale o da primeira palavra.
                        inLine = true
                        lineStart = time(attr(p, "begin")) ?: -1L
                        lineEnd = time(attr(p, "end")) ?: -1L
                        lineText.clear()
                        words.clear()
                        background.clear()
                        spans.clear()
                    }
                    "span" -> if (inLine) {
                        val parent = spans.lastOrNull()
                        parent?.hasChild = true
                        val role = attr(p, "role")
                        val b = time(attr(p, "begin"))
                        spans += Span(
                            begin = b,
                            end = time(attr(p, "end")),
                            background = role == "x-bg" || parent?.background == true,
                            skip = (role != null && role != "x-bg") || parent?.skip == true,
                        )
                        if (b != null && lineStart < 0) lineStart = b
                    }
                }

                XmlPullParser.TEXT -> if (inLine) {
                    val t = p.text.orEmpty()
                    val span = spans.lastOrNull()
                    val timed = span?.begin != null && !span.hasChild
                    when {
                        span?.skip == true -> Unit
                        timed -> span!!.text.append(t)
                        // Espaço entre spans = fim de palavra.
                        t.isBlank() -> if (t.isNotEmpty()) endWord(if (span?.background == true) background else words)
                        span?.background != true -> lineText.append(t)
                    }
                }

                XmlPullParser.END_TAG -> when (p.name) {
                    "span" -> spans.removeLastOrNull()?.let { s ->
                        if (!s.skip && !s.hasChild && s.begin != null && s.text.isNotEmpty()) {
                            val list = if (s.background) background else words
                            list += LyricWord(s.text.toString(), s.begin, s.end ?: -1L)
                        }
                    }
                    "p" -> if (inLine) {
                        inLine = false
                        // Linha só com voz de fundo: ela vira a linha principal.
                        val main = if (words.isEmpty() && lineText.isBlank()) background.toList() else words.toList()
                        val bg = if (words.isEmpty() && lineText.isBlank()) emptyList() else background.toList()
                        val raw = if (main.isNotEmpty()) main.joinToString("") { it.text } else lineText.toString()
                        val clean = raw.replace(Regex("""\s+"""), " ").trim()
                        val end = maxOf(lineEnd, (main + bg).maxOfOrNull { it.endMs } ?: -1L)
                        if (clean.isNotEmpty() && lineStart >= 0) lines += LyricLine(lineStart, clean, main, end, bg)
                    }
                }
            }
            event = p.next()
        }

        if (lines.isEmpty()) return null
        lines.sortBy { it.timeMs }
        return Lyrics(lines, lines.joinToString("\n") { it.text }, source)
    }

    private fun endWord(list: MutableList<LyricWord>) {
        val last = list.lastOrNull() ?: return
        if (!last.text.endsWith(" ")) list[list.lastIndex] = last.copy(text = last.text + " ")
    }

    /** Atributo pelo nome, com ou sem prefixo ("begin", "ttp:begin", "ttm:role"). */
    private fun attr(p: XmlPullParser, local: String): String? {
        for (i in 0 until p.attributeCount) {
            val n = p.getAttributeName(i)
            if (n == local || n.endsWith(":$local")) return p.getAttributeValue(i)
        }
        return null
    }

    /** "12.4s", "350ms", "1:02.345", "00:01:02.345" ou "62.3". */
    private fun time(value: String?): Long? {
        val s = value?.trim().orEmpty()
        if (s.isEmpty()) return null
        return when {
            s.endsWith("ms") -> s.dropLast(2).toDoubleOrNull()?.toLong()
            s.endsWith("s") -> s.dropLast(1).toDoubleOrNull()?.let { (it * 1000).toLong() }
            else -> {
                var total = 0.0
                for (part in s.split(':')) total = total * 60 + (part.toDoubleOrNull() ?: return null)
                (total * 1000).toLong()
            }
        }
    }
}
