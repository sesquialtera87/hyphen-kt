package org.mth.hyphen

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayInputStream
import java.io.StringReader
import java.nio.file.Files
import java.nio.file.Path

class TxtFormatTest {

    /**
     * The `.pat.txt` / `.hyp.txt` content equivalent to a `.tex` test resource, as hyph-utf8 generates it:
     * one entry per line, and patterns with `'` duplicated with the typographic apostrophe `’`.
     * (The real `.txt` files are not bundled because they lack the copyright notice the licenses require.)
     */
    private fun plainFrom(texName: String): Pair<String, String> {
        val text = TestPatterns::class.java.getResource("/patterns/$texName")!!.readText()
        val tex = PatternLoader.parseTex(text)
        val patterns = tex.patterns + tex.patterns.filter { '\'' in it }.map { it.replace('\'', '’') }
        return patterns.joinToString("\n", postfix = "\n") to
                tex.exceptions.joinToString("\n", postfix = "\n") { it.toRawString() }
    }

    @Test
    fun `one entry per line, blank and comment lines ignored`() {
        val file = PatternLoader.parseTxt("﻿a1b\n\n% comment\n# comment\n  c1d e1f  \r\n.g1h\n")
        assertEquals(listOf("a1b", "c1d", "e1f", ".g1h"), file.patterns)
        assertNull(file.leftMin)
        assertNull(file.rightMin)
        assertTrue(file.warnings.isEmpty())
    }

    @Test
    fun `exceptions are parsed and invalid ones reported`() {
        val file = PatternLoader.parseTxt("a1b", "as-so-ciate\n\nTa-ble\n-bad\n")
        assertEquals(listOf("as-so-ciate", "ta-ble"), file.exceptions.map { it.toRawString() })
        assertEquals(1, file.warnings.size)
    }

    @Test
    fun `minima default to 2 and can be set`() {
        val default = PatternLoader.parseTxt("a1b").toData()
        assertEquals(2, default.leftMin)
        assertEquals(2, default.rightMin)

        val custom = PatternLoader.parseTxt("a1b").toData(leftMin = 1, rightMin = 3)
        assertEquals(1, custom.leftMin)
        assertEquals(3, custom.rightMin)

        assertThrows<IllegalArgumentException> { PatternLoader.parseTxt("a1b").toData(leftMin = 0) }
    }

    @Test
    fun `a file without patterns cannot be loaded`() {
        assertThrows<IllegalArgumentException> { PatternLoader.parseTxt("").toData() }
        assertThrows<IllegalArgumentException> { PatternLoader.parseTxt("% only a comment\n\n", "ta-ble").toData() }
    }

    @Test
    fun `Italian from plain files equals Italian from the TeX file`() {
        val (patterns, _) = plainFrom("hyph-it.tex")
        val plain = PatternLoader.parseTxt(patterns).toData(leftMin = 2, rightMin = 2)
        val tex = TestPatterns.italian

        // The ’ variants collapse onto the ' patterns
        assertEquals(tex.patternCount, plain.patternCount)
        assertEquals(tex.patterns().toSet(), plain.patterns().toSet())

        val a = Hyphenator.of(plain)
        val b = Hyphenator.of(tex)
        for (word in WORDS_IT) assertEquals(b.hyphenate(word), a.hyphenate(word), word)
    }

    @Test
    fun `English from plain files equals English from the TeX file`() {
        val (patterns, exceptions) = plainFrom("hyph-en-us.tex")
        val plain = PatternLoader.parseTxt(patterns, exceptions).toData(leftMin = 2, rightMin = 3)
        val tex = TestPatterns.english

        assertEquals(tex.patternCount, plain.patternCount)
        assertEquals(tex.exceptions, plain.exceptions)

        val a = Hyphenator.of(plain)
        val b = Hyphenator.of(tex)
        for (word in WORDS_EN) assertEquals(b.hyphenate(word), a.hyphenate(word), word)
        assertEquals("ta-ble", a.hyphenate("table", "-"))
    }

    @Test
    fun `loading from paths`(@TempDir dir: Path) {
        val (patterns, exceptions) = plainFrom("hyph-en-us.tex")
        val pat = dir.resolve("hyph-en-us.pat.txt").also { Files.writeString(it, patterns) }
        val hyp = dir.resolve("hyph-en-us.hyp.txt").also { Files.writeString(it, exceptions) }

        val data = PatternLoader.loadTxt(pat, hyp, leftMin = 2, rightMin = 3)
        assertEquals(14, data.exceptions.size)
        assertEquals(0, PatternLoader.loadTxt(pat).exceptions.size)
    }

    @Test
    fun `streams are closed, readers are not`() {
        val closed = mutableListOf<String>()
        fun stream(name: String, text: String) = object : ByteArrayInputStream(text.toByteArray()) {
            override fun close() {
                closed += name
                super.close()
            }
        }
        PatternLoader.loadTxt(stream("patterns", "a1b"), stream("exceptions", "ta-ble"))
        assertEquals(listOf("patterns", "exceptions"), closed)

        var readerClosed = false
        val reader = object : StringReader("a1b") {
            override fun close() {
                readerClosed = true
            }
        }
        PatternLoader.loadTxt(reader)
        assertFalse(readerClosed)
    }

    private companion object {
        val WORDS_IT = ("allegro improvviso intervento economico straordinario canzone anima Italia dell'anima " +
                "dell’anima all'improvviso quest'anno un'altra l’amore sant’Antonio").split(" ")
        val WORDS_EN = ("hyphenation eventually dictionary manuscript representative extraordinary demonstration " +
                "medication inflammatory project Project table associate philanthropic").split(" ")
    }
}
