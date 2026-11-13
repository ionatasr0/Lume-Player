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
 * - Spans com ttm:role (vocal de fundo, tradução, romanização) ficam de fora por enquanto.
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
        val lines = ArrayList<LyricLine>()

        var inLine = false
        var lineStart = 0L
        val lineText = StringBuilder()
        val words = ArrayList<LyricWord>()

        var inSpan = false
        var spanStart = 0L
        val spanText = StringBuilder()
        var skipDepth = 0

        var event = p.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "p" -> {
                        // Algumas exportações não põem tempo no <p>: aí vale o da primeira palavra.
                        inLine = true
                        lineStart = time(attr(p, "begin")) ?: -1L
                        lineText.clear()
                        words.clear()
                    }
                    "span" -> if (inLine) {
                        if (skipDepth > 0 || attr(p, "role") != null) {
                            skipDepth++
                        } else {
                            val b = time(attr(p, "begin"))
                            if (b != null) {
                                inSpan = true
                                spanStart = b
                                spanText.clear()
                                if (lineStart < 0) lineStart = b
                            }
                        }
                    }
                }

                XmlPullParser.TEXT -> if (inLine && skipDepth == 0) {
                    val t = p.text.orEmpty()
                    when {
                        inSpan -> spanText.append(t)
                        // Espaço entre spans = fim de palavra.
                        t.isBlank() && t.isNotEmpty() && words.isNotEmpty() -> {
                            val last = words.removeAt(words.lastIndex)
                            words += if (last.text.endsWith(" ")) last else last.copy(text = last.text + " ")
                        }
                        else -> lineText.append(t)
                    }
                }

                XmlPullParser.END_TAG -> when (p.name) {
                    "span" -> when {
                        skipDepth > 0 -> skipDepth--
                        inSpan -> {
                            if (spanText.isNotEmpty()) words += LyricWord(spanText.toString(), spanStart)
                            inSpan = false
                        }
                    }
                    "p" -> if (inLine) {
                        val raw = if (words.isNotEmpty()) words.joinToString("") { it.text } else lineText.toString()
                        val clean = raw.replace(Regex("""\s+"""), " ").trim()
                        if (clean.isNotEmpty() && lineStart >= 0) lines += LyricLine(lineStart, clean, words.toList())
                        inLine = false
                    }
                }
            }
            event = p.next()
        }

        if (lines.isEmpty()) return null
        lines.sortBy { it.timeMs }
        return Lyrics(lines, lines.joinToString("\n") { it.text }, source)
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
