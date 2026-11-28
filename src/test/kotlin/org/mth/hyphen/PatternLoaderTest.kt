package org.mth.hyphen

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path

class PatternLoaderTest {

    @TempDir
    lateinit var dir: Path

    private fun file(name: String, content: String, charset: java.nio.charset.Charset = StandardCharsets.UTF_8): Path =
        dir.resolve(name).also { Files.writeString(it, content, charset) }

    @Test
    fun `load picks the format from the extension`() {
        val tex = PatternLoader.load(file("hyph-xx.tex", "\\lefthyphenmin=1 \\patterns{a1b}"))
        assertEquals(1, tex.leftMin)

        val dic = PatternLoader.load(file("hyph_xx.dic", "ISO8859-1\nRIGHTHYPHENMIN 3\n1ä\n", StandardCharsets.ISO_8859_1))
        assertEquals(3, dic.rightMin)
        assertEquals(listOf("1ä"), dic.patterns().toList())

        val txt = PatternLoader.load(file("custom.txt", "a1b\nc1d\n"))
        assertEquals(2, txt.patternCount)

        val upper = PatternLoader.load(file("HYPH-YY.TEX", "\\patterns{a1b}"))
        assertEquals(1, upper.patternCount)
    }

    @Test
    fun `a pat txt file brings its hyp txt file along`() {
        file("hyph-xx.pat.txt", "a1b\n")
        file("hyph-xx.hyp.txt", "ta-ble\n")
        file("hyph-yy.pat.txt", "a1b\n")

        assertEquals(listOf("ta-ble"), PatternLoader.load(dir.resolve("hyph-xx.pat.txt")).exceptions.map { it.toRawString() })
        assertEquals(0, PatternLoader.load(dir.resolve("hyph-yy.pat.txt")).exceptions.size)
    }

    @Test
    fun `minima passed to load override the file`() {
        val data = PatternLoader.load(file("hyph-xx.tex", "\\lefthyphenmin=3 \\patterns{a1b}"), leftMin = 1, rightMin = 4)
        assertEquals(1, data.leftMin)
        assertEquals(4, data.rightMin)
    }

    @Test
    fun `unknown formats and exception-only files are rejected`() {
        assertThrows<IllegalArgumentException> { PatternLoader.load(file("hyph-xx.hyp.txt", "ta-ble\n")) }
        assertThrows<IllegalArgumentException> { PatternLoader.load(file("patterns.json", "{}")) }
        assertThrows<IllegalArgumentException> { PatternLoader.load(file("patterns", "a1b")) }
    }
}
