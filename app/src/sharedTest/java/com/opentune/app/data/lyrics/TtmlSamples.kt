package com.opentune.app.data.lyrics

import com.opentune.app.domain.model.LyricsTiming
import kotlin.time.Duration.Companion.seconds
import org.junit.Assert.assertEquals

/** TTML read by both the desktop's XML parser and Android's, which must agree. The words are made up. */
object TtmlSamples {
    val DUET = """
        <?xml version="1.0" encoding="UTF-8"?>
        <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata" xmlns:itunes="http://example.com/itunes" itunes:timing="Word">
          <head><metadata>
            <ttm:agent type="person" xml:id="v1"/><ttm:agent type="person" xml:id="v2"/><ttm:agent type="group" xml:id="v1000"/>
          </metadata></head>
          <body><div begin="1.0" end="12.0">
            <p begin="1.0" end="3.0" ttm:agent="v1"><span begin="1.0" end="1.5">The</span> <span begin="1.5" end="2.0">last</span> <span begin="2.0" end="2.4">bu</span><span begin="2.4" end="3.0">ses</span><span ttm:role="x-bg"> <span begin="2.6" end="2.9">(oh</span> <span begin="2.9" end="3.4">oh)</span></span><span ttm:role="x-translation" xml:lang="es">Los buses</span></p>
            <p begin="4.0" end="6.0" ttm:agent="v2"><span begin="4.0" end="6.0">Hold on</span></p>
            <p begin="7.0" end="9.0" ttm:agent="v1000"><span begin="7.0" end="9.0">Together</span></p>
          </div></body>
        </tt>
    """.trimIndent()

    /** No namespaces declared for its prefixes, as careless files have it. */
    const val LINES = "<tt><body><p begin=\"5s\" end=\"9s\" ttm:agent=\"v1\">one &amp;\n   one</p><p begin=\"1:05.5\">two</p></body></tt>"

    fun checkDuet(parsed: ParsedLyrics) {
        assertEquals(LyricsTiming.WORDS, parsed.timing)
        assertEquals(listOf("The last buses", "(oh oh)", "Hold on", "Together"), parsed.lines.map { it.text })
        assertEquals(listOf(false, true, false, false), parsed.lines.map { it.isBackground })
        assertEquals(listOf(false, false, true, false), parsed.lines.map { it.isOtherVoice })
        assertEquals(listOf("The ", "last ", "bu", "ses"), parsed.lines[0].words.map { it.text })
        assertEquals(listOf(3.0, 3.4, 6.0, 9.0).map { it.seconds }, parsed.lines.map { it.end })
    }
}
