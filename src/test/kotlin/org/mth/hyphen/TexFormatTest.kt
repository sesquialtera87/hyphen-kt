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
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path

class TexFormatTest {

    @Test
    fun `patterns and exceptions are read from their blocks`() {
        val file = PatternLoader.parseTex(
            """
            \patterns{ .ab1c 2d1e
              f1g }
            \hyphenation{ ta-ble Pro-JECT }
            """.trimIndent()
        )
        assertEquals(listOf(".ab1c", "2d1e", "f1g"), file.patterns)
        assertEquals(listOf("ta-ble", "pro-ject"), file.exceptions.map { it.toRawString() })
        assertTrue(file.warnings.isEmpty())
    }

    @Test
    fun `several blocks are concatenated`() {
        val file = PatternLoader.parseTex("\\patterns{a1b}\n\\patterns{c1d}\n\\hyphenation{x-y}\\hyphenation{z-w}")
        assertEquals(listOf("a1b", "c1d"), file.patterns)
        assertEquals(2, file.exceptions.size)
    }

    @Test
    fun `comments are ignored`() {
        val file = PatternLoader.parseTex(
            """
            % \patterns{z1z}
            \patterns{ a1b % c1d
              e1f }
            """.trimIndent()
        )
        assertEquals(listOf("a1b", "e1f"), file.patterns)
    }

    @Test
    fun `commands with a longer name are not blocks`() {
        assertTrue(PatternLoader.parseTex("\\patternsx{a1b}").patterns.isEmpty())
    }

    @Test
    fun `caret notation is decoded`() {
        val file = PatternLoader.parseTex("\\patterns{1^^e8 ^^^^00e0a1}")
        assertEquals(listOf("1è", "àa1"), file.patterns)
    }

    @Test
    fun `unsupported and invalid entries are skipped with a warning`() {
        val file = PatternLoader.parseTex("\\patterns{a1b \\'e1 c\\%1} \\hyphenation{ok-ay -bad}")
        assertEquals(listOf("a1b"), file.patterns)
        assertEquals(listOf("ok-ay"), file.exceptions.map { it.toRawString() })
        assertEquals(3, file.warnings.size)
    }

    @Test
    fun `an unterminated block is reported`() {
        val file = PatternLoader.parseTex("\\patterns{a1b")
        assertTrue(file.patterns.isEmpty())
        assertTrue(file.warnings.single().contains("Unterminated"))
    }

    @Test
    fun `minima from the typesetting section`() {
        val file = PatternLoader.parseTex(
            """
            % hyphenmins:
            %     typesetting:
            %         left: 2
            %         right: 3
            \patterns{a1b}
            """.trimIndent()
        )
        assertEquals(2, file.leftMin)
        assertEquals(3, file.rightMin)
    }

    @Test
    fun `typesetting takes priority over generation`() {
        val file = PatternLoader.parseTex(
            """
            % hyphenmins:
            %     generation:
            %         left: 1
            %         right: 2
            %     typesetting:
            %         left: 2
            %         right: 2
            """.trimIndent()
        )
        assertEquals(2, file.leftMin)
        assertEquals(2, file.rightMin)
    }

    @Test
    fun `generation is used when it is the only section`() {
        val file = PatternLoader.parseTex("% hyphenmins:\n%     generation:\n%         left: 1\n%         right: 1\n")
        assertEquals(1, file.leftMin)
        assertEquals(1, file.rightMin)
    }

    @Test
    fun `minima without sections`() {
        val file = PatternLoader.parseTex("% hyphenmins:\n%   left: 1\n%   right: 4\n")
        assertEquals(1, file.leftMin)
        assertEquals(4, file.rightMin)
    }

    @Test
    fun `the metadata block ends at the next key`() {
        val file = PatternLoader.parseTex("% hyphenmins:\n%   left: 1\n% other:\n%   right: 9\n")
        assertEquals(1, file.leftMin)
        assertNull(file.rightMin)
    }

    @Test
    fun `TeX commands take priority over the metadata`() {
        val file = PatternLoader.parseTex(
            "% hyphenmins:\n%   left: 2\n%   right: 2\n\\lefthyphenmin=3 \\righthyphenmin 4\n\\patterns{a1b}"
        )
        assertEquals(3, file.leftMin)
        assertEquals(4, file.rightMin)
    }

    @Test
    fun `no minima declared`() {
        val file = PatternLoader.parseTex("\\patterns{a1b}")
        assertNull(file.leftMin)
        assertNull(file.rightMin)
        val data = file.toData()
        assertEquals(2, data.leftMin)
        assertEquals(2, data.rightMin)
    }

    @Test
    fun `explicit minima override the file`() {
        val file = PatternLoader.parseTex("\\lefthyphenmin=3 \\patterns{a1b}")
        val data = file.toData(rightMin = 1)
        assertEquals(3, data.leftMin)
        assertEquals(1, data.rightMin)
        assertEquals(1, file.toData(leftMin = 1).leftMin)
    }

    @Test
    fun `a file without patterns cannot be loaded`() {
        assertThrows<IllegalArgumentException> { PatternLoader.parseTex("\\hyphenation{ta-ble}").toData() }
        assertThrows<IllegalArgumentException> { PatternLoader.parseTex("").toData() }
    }

    @Test
    fun `loading from a path with a charset`(@TempDir dir: Path) {
        val file = dir.resolve("latin1.tex")
        Files.writeString(file, "\\patterns{1è}", StandardCharsets.ISO_8859_1)

        val data = PatternLoader.loadTex(file, charset = StandardCharsets.ISO_8859_1)
        assertEquals(listOf("1è"), data.patterns().toList())
        assertEquals(listOf("1è"), PatternLoader.parseTex(file, StandardCharsets.ISO_8859_1).patterns)
    }

    @Test
    fun `loading from a stream closes it`() {
        var closed = false
        val stream = object : ByteArrayInputStream("\\patterns{a1b}".toByteArray()) {
            override fun close() {
                closed = true
                super.close()
            }
        }
        PatternLoader.loadTex(stream)
        assertTrue(closed)
    }

    @Test
    fun `loading from a reader does not close it`() {
        var closed = false
        val reader = object : StringReader("\\patterns{a1b}") {
            override fun close() {
                closed = true
            }
        }
        PatternLoader.loadTex(reader, 1, 1)
        assertFalse(closed)
    }

    @Test
    fun `real files are parsed without warnings`() {
        for (name in listOf("hyph-it.tex", "hyph-en-us.tex", "hyph-la-x-liturgic.tex")) {
            val text = TestPatterns::class.java.getResource("/patterns/$name")!!.readText()
            val file = PatternLoader.parseTex(text)
            assertTrue(file.warnings.isEmpty(), "$name: ${file.warnings}")
            assertTrue(file.patterns.isNotEmpty(), name)
        }
    }
}
