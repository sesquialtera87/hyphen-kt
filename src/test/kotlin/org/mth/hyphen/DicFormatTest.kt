package org.mth.hyphen

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayInputStream
import java.nio.charset.Charset
import java.nio.file.Files
import java.nio.file.Path

class DicFormatTest {

    private fun dic(text: String, charset: Charset = Charsets.UTF_8) = text.trimIndent().toByteArray(charset)

    @Test
    fun `encoding line, keywords, comments and patterns`() {
        val file = PatternLoader.parseDic(
            dic(
                """
                UTF-8
                % comment
                # comment
                LEFTHYPHENMIN 1
                RIGHTHYPHENMIN 3
                .a1b
                c1d e1f

                g1h
                """
            )
        )
        assertEquals(listOf(".a1b", "c1d", "e1f", "g1h"), file.patterns)
        assertEquals(1, file.leftMin)
        assertEquals(3, file.rightMin)
        assertTrue(file.exceptions.isEmpty())
        assertTrue(file.warnings.isEmpty())
    }

    @Test
    fun `the declared encoding is used`() {
        val bytes = dic("ISO8859-1\n1ä\nö1\n", Charsets.ISO_8859_1)
        assertEquals(listOf("1ä", "ö1"), PatternLoader.parseDic(bytes).patterns)

        val cyrillic = dic("microsoft-cp1251\n1б\n", Charset.forName("windows-1251"))
        assertEquals(listOf("1б"), PatternLoader.parseDic(cyrillic).patterns)

        val koi = dic("KOI8-R\n1ж\n", Charset.forName("KOI8-R"))
        assertEquals(listOf("1ж"), PatternLoader.parseDic(koi).patterns)
    }

    @Test
    fun `encoding names in libhyphen style`() {
        assertEquals(Charsets.ISO_8859_1, DicFormat.charsetOf("ISO8859-1"))
        assertEquals(Charset.forName("ISO-8859-15"), DicFormat.charsetOf("ISO8859-15"))
        assertEquals(Charset.forName("windows-1250"), DicFormat.charsetOf("microsoft-cp1250"))
        assertEquals(Charsets.UTF_8, DicFormat.charsetOf("UTF-8"))
    }

    @Test
    fun `unknown or missing encodings are rejected`() {
        assertThrows<IllegalArgumentException> { PatternLoader.parseDic(dic("NO-SUCH-CHARSET\na1b\n")) }
        assertThrows<IllegalArgumentException> { PatternLoader.parseDic(dic("\na1b\n")) }
    }

    @Test
    fun `a byte order mark before the encoding is skipped`() {
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + dic("UTF-8\na1b\n")
        assertEquals(listOf("a1b"), PatternLoader.parseDic(bytes).patterns)
    }

    @Test
    fun `only the second level of two-level dictionaries is used`() {
        val file = PatternLoader.parseDic(
            dic(
                """
                ISO8859-1
                COMPOUNDLEFTHYPHENMIN 2
                COMPOUNDRIGHTHYPHENMIN 2
                NOHYPHEN -,'
                haus1tür
                1-1
                NEXTLEVEL
                .aa6l
                a1b
                """,
                Charsets.ISO_8859_1
            )
        )
        assertEquals(listOf(".aa6l", "a1b"), file.patterns)
        assertEquals(2, file.warnings.size)
        assertTrue(file.warnings.any { "2 first-level patterns" in it })
        assertTrue(file.warnings.any { "COMPOUNDLEFTHYPHENMIN, COMPOUNDRIGHTHYPHENMIN, NOHYPHEN" in it })
    }

    @Test
    fun `non-standard rules are skipped entirely`() {
        val file = PatternLoader.parseDic(dic("UTF-8\nas5szon2y/sz=,2,1\nzuc1ker/k=k,3,2\na1b\n"))
        assertEquals(listOf("a1b"), file.patterns)
        assertEquals(listOf("Non-standard hyphenation is not supported: 2 rules skipped"), file.warnings)
    }

    @Test
    fun `unknown keywords and invalid minima are reported`() {
        val file = PatternLoader.parseDic(dic("UTF-8\nLEFTHYPHENMIN x\nFOOBAR 3\na1b\n"))
        assertNull(file.leftMin)
        assertEquals(listOf("a1b"), file.patterns)
        assertEquals(2, file.warnings.size)
    }

    @Test
    fun `minima from the file, overridable, default 2`() {
        val bytes = dic("UTF-8\nLEFTHYPHENMIN 1\na1b\n")
        val data = PatternLoader.parseDic(bytes).toData()
        assertEquals(1, data.leftMin)
        assertEquals(2, data.rightMin)

        val overridden = PatternLoader.parseDic(bytes).toData(leftMin = 3, rightMin = 4)
        assertEquals(3, overridden.leftMin)
        assertEquals(4, overridden.rightMin)
    }

    @Test
    fun `a dictionary without patterns cannot be loaded`() {
        assertThrows<IllegalArgumentException> { PatternLoader.parseDic(dic("UTF-8\nLEFTHYPHENMIN 2\n")).toData() }
    }

    @Test
    fun `patterns from a dic file hyphenate like the same patterns from a TeX file`() {
        val tex = PatternLoader.parseTex(TestPatterns::class.java.getResource("/patterns/hyph-it.tex")!!.readText())
        val bytes = ("UTF-8\nLEFTHYPHENMIN 2\nRIGHTHYPHENMIN 2\n" + tex.patterns.joinToString("\n")).toByteArray()
        val fromDic = Hyphenator.of(PatternLoader.parseDic(bytes).toData())
        val fromTex = Hyphenator.of(TestPatterns.italian)

        for (word in listOf("allegro", "improvviso", "dell'anima", "quest'anno", "straordinario", "canzone")) {
            assertEquals(fromTex.hyphenate(word), fromDic.hyphenate(word), word)
        }
    }

    @Test
    fun `loading from a path and from a stream`(@TempDir dir: Path) {
        val file = dir.resolve("hyph_xx.dic").also { Files.write(it, dic("ISO8859-1\nLEFTHYPHENMIN 1\n1ä\n", Charsets.ISO_8859_1)) }
        assertEquals(listOf("1ä"), PatternLoader.loadDic(file).patterns().toList())

        var closed = false
        val stream = object : ByteArrayInputStream(dic("UTF-8\na1b\n")) {
            override fun close() {
                closed = true
                super.close()
            }
        }
        PatternLoader.loadDic(stream)
        assertTrue(closed)
    }
}
