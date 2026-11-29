@file:Suppress("DEPRECATION")

package org.mth.hyphen

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.StringReader
import java.nio.file.Files
import java.nio.file.Path

/**
 * The API of version 0.1.0 still works and gives the same results as [PatternLoader].
 */
class DeprecatedApiTest {

    private val content = "\\lefthyphenmin=1 \\patterns{a1b c1d} \\hyphenation{ta-ble}"

    @Test
    fun `TexPatterns delegates to PatternLoader`(@TempDir dir: Path) {
        val path = dir.resolve("hyph-xx.tex").also { Files.writeString(it, content) }
        val expected = PatternLoader.loadTex(path)

        for (data in listOf(
            TexPatterns.load(path),
            TexPatterns.load(Files.newInputStream(path)),
            TexPatterns.load(StringReader(content)),
            TexPatterns.parse(content),
        )) {
            assertEquals(expected.patterns().toList(), data.patterns().toList())
            assertEquals(expected.exceptions, data.exceptions)
            assertEquals(expected.leftMin, data.leftMin)
        }
        assertEquals(3, TexPatterns.parse(content, leftMin = 3).leftMin)
        assertThrows<IllegalArgumentException> { TexPatterns.parse("") }
    }

    @Test
    fun `TexPatternParser and TexPatternFile still work`(@TempDir dir: Path) {
        val path = dir.resolve("hyph-xx.tex").also { Files.writeString(it, content) }
        val file: TexPatternFile = TexPatternParser.parse(content)

        assertEquals(PatternLoader.parseTex(content), file)
        assertEquals(file, TexPatternParser.parse(path))
        assertEquals(file, TexPatternParser.parse(StringReader(content)))
    }
}
