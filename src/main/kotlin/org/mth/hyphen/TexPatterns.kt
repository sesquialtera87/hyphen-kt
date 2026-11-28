/*
 * MIT License
 *
 * Copyright (c) 2026 Mattia Marelli
 *
 * Permission is hereby granted, free of charge, to any person obtaining
 * a copy of this software and associated documentation files (the "Software"),
 * to deal in the Software without restriction, including without limitation the rights to use,
 * copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software,
 * and to permit persons to whom the Software is furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND,
 * EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT.
 * IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM,
 * DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE,
 * ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE
 * OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */

package org.mth.hyphen

import java.io.IOException
import java.io.InputStream
import java.io.Reader
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path

/**
 * Loads [HyphenationData] from TeX hyphenation pattern files, such as the `hyph-xx.tex` files of the
 * [hyph-utf8](https://github.com/hyphenation/tex-hyphen) project.
 *
 * ```kotlin
 * val italian = TexPatterns.load(Path.of("hyph-it.tex"))
 * val latin = TexPatterns.load(Path.of("hyph-la-x-liturgic.tex"), leftMin = 1, rightMin = 1)
 * ```
 *
 * The minima are taken, in order of priority, from the `leftMin`/`rightMin` arguments, from the file
 * (see [TexPatternParser]) and finally default to `2`.
 *
 * Invalid entries are skipped; use [TexPatternParser.parse] to inspect the [TexPatternFile.warnings].
 *
 * @author Mattia Marelli
 */
object TexPatterns {

    /**
     * Reads a `.tex` file (UTF-8 by default).
     *
     * @throws IOException if the file cannot be read.
     * @throws IllegalArgumentException if the file contains no patterns or a minimum is < 1.
     */
    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    fun load(
        path: Path,
        leftMin: Int? = null,
        rightMin: Int? = null,
        charset: Charset = StandardCharsets.UTF_8,
    ): HyphenationData = TexPatternParser.parse(Files.readString(path, charset)).toData(leftMin, rightMin)

    /**
     * Reads a `.tex` file from a stream (UTF-8 by default). The stream is closed.
     *
     * @throws IOException if the stream cannot be read.
     * @throws IllegalArgumentException if the file contains no patterns or a minimum is < 1.
     */
    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    fun load(
        stream: InputStream,
        leftMin: Int? = null,
        rightMin: Int? = null,
        charset: Charset = StandardCharsets.UTF_8,
    ): HyphenationData = stream.reader(charset).use { load(it, leftMin, rightMin) }

    /**
     * Reads a `.tex` file from [reader]. The reader is not closed.
     *
     * @throws IOException if the reader fails.
     * @throws IllegalArgumentException if the file contains no patterns or a minimum is < 1.
     */
    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    fun load(reader: Reader, leftMin: Int? = null, rightMin: Int? = null): HyphenationData =
        parse(reader.readText(), leftMin, rightMin)

    /**
     * Parses the content of a `.tex` file.
     *
     * @throws IllegalArgumentException if the content contains no patterns or a minimum is < 1.
     */
    @JvmStatic
    @JvmOverloads
    fun parse(content: String, leftMin: Int? = null, rightMin: Int? = null): HyphenationData =
        TexPatternParser.parse(content).toData(leftMin, rightMin)
}

/**
 * The content of a TeX hyphenation file.
 *
 * @property patterns Liang patterns in TeX syntax (`.` as word boundary), e.g. `".ab3c"`.
 * @property exceptions The valid entries of `\hyphenation{…}`.
 * @property leftMin Minimum left fragment declared by the file, or `null` if not declared.
 * @property rightMin Minimum right fragment declared by the file, or `null` if not declared.
 * @property warnings Entries that were skipped and why.
 */
data class TexPatternFile(
    val patterns: List<String>,
    val exceptions: List<HyphenationException>,
    val leftMin: Int?,
    val rightMin: Int?,
    val warnings: List<String>,
) {
    /**
     * Converts into [HyphenationData].
     *
     * @param leftMin Overrides [TexPatternFile.leftMin]; if both are absent, `2` is used.
     * @param rightMin Overrides [TexPatternFile.rightMin]; if both are absent, `2` is used.
     * @throws IllegalArgumentException if there are no patterns or a minimum is < 1.
     */
    @JvmOverloads
    fun toData(leftMin: Int? = null, rightMin: Int? = null): HyphenationData {
        require(patterns.isNotEmpty()) { "No \\patterns found" }
        return HyphenationData.of(
            leftMin ?: this.leftMin ?: DEFAULT_MIN,
            rightMin ?: this.rightMin ?: DEFAULT_MIN,
            patterns,
            exceptions,
        )
    }

    private companion object {
        const val DEFAULT_MIN = 2
    }
}

/**
 * Parser for TeX hyphenation pattern files, primarily the UTF-8 files of hyph-utf8, but also tolerant of
 * classic 8-bit-era files.
 *
 * Supported syntax:
 * - `\patterns{…}` and `\hyphenation{…}` blocks (any number of them), entries separated by whitespace;
 * - `%` comments (`\%` is not a comment);
 * - TeX `^^xx` and `^^^^xxxx` hexadecimal character notation;
 * - hyphenation minima from the hyph-utf8 metadata header (`% hyphenmins:` → `typesetting:`, falling back to
 *   the un-sectioned form and then to `generation:`) or from `\lefthyphenmin=N` / `\righthyphenmin=N`,
 *   which take precedence.
 *
 * Other TeX commands (`\message`, `\lccode`, …) are ignored. Entries still containing a backslash or a brace after
 * decoding (e.g. `\'e` accents) and malformed exceptions are skipped and reported in [TexPatternFile.warnings].
 *
 * @author Mattia Marelli
 */
object TexPatternParser {

    /**
     * Parses the content of a TeX hyphenation file.
     */
    @JvmStatic
    fun parse(content: String): TexPatternFile {
        val warnings = ArrayList<String>()
        val (metaLeft, metaRight) = parseHyphenMins(content)
        val body = decodeCaretNotation(stripComments(content))

        val left = findMinCommand(body, "lefthyphenmin") ?: metaLeft
        val right = findMinCommand(body, "righthyphenmin") ?: metaRight

        val patterns = blocks(body, "patterns", warnings).filter { token ->
            val ok = isPlain(token)
            if (!ok) warnings += "Skipped unsupported pattern '$token'"
            ok
        }

        val exceptions = blocks(body, "hyphenation", warnings).mapNotNull { token ->
            if (!isPlain(token)) {
                warnings += "Skipped unsupported exception '$token'"
                return@mapNotNull null
            }
            try {
                HyphenationException.parse(token)
            } catch (e: IllegalArgumentException) {
                warnings += "Skipped invalid exception: ${e.message}"
                null
            }
        }

        return TexPatternFile(patterns, exceptions, left, right, warnings)
    }

    /**
     * Reads and parses a file (UTF-8 by default).
     */
    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    fun parse(path: Path, charset: Charset = StandardCharsets.UTF_8): TexPatternFile =
        parse(Files.readString(path, charset))

    /**
     * Reads and parses the whole content of [reader]. The reader is not closed.
     */
    @JvmStatic
    @Throws(IOException::class)
    fun parse(reader: Reader): TexPatternFile = parse(reader.readText())

    // ---------------------------------------------------------------------------------------------------------

    private val WHITESPACE = Regex("\\s+")

    private fun isPlain(token: String) = '\\' !in token && '{' !in token && '}' !in token

    /**
     * Removes `%` comments, keeping escaped `\%`.
     */
    internal fun stripComments(content: String): String {
        val sb = StringBuilder(content.length)
        var inComment = false
        for (i in content.indices) {
            val c = content[i]
            if (inComment) {
                if (c == '\n' || c == '\r') {
                    inComment = false
                    sb.append(c)
                }
            } else if (c == '%' && (i == 0 || content[i - 1] != '\\')) {
                inComment = true
            } else {
                sb.append(c)
            }
        }
        return sb.toString()
    }

    /**
     * Decodes TeX `^^^^xxxx` and `^^xx` (lower-case hexadecimal) character notation.
     */
    internal fun decodeCaretNotation(s: String): String {
        if (!s.contains("^^")) return s

        val sb = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            if (s.startsWith("^^^^", i) && i + 8 <= s.length && isLowerHex(s, i + 4, 4)) {
                sb.append(s.substring(i + 4, i + 8).toInt(16).toChar())
                i += 8
            } else if (s.startsWith("^^", i) && i + 4 <= s.length && isLowerHex(s, i + 2, 2)) {
                sb.append(s.substring(i + 2, i + 4).toInt(16).toChar())
                i += 4
            } else {
                sb.append(s[i++])
            }
        }
        return sb.toString()
    }

    private fun isLowerHex(s: String, from: Int, count: Int): Boolean {
        for (k in from until from + count) {
            val c = s[k]
            if (c !in '0'..'9' && c !in 'a'..'f') return false
        }
        return true
    }

    /**
     * Whitespace-separated entries of every `\name{…}` block.
     */
    private fun blocks(body: String, name: String, warnings: MutableList<String>): List<String> {
        val result = ArrayList<String>()
        val regex = Regex("""\\$name(?![A-Za-z])\s*\{""")

        for (match in regex.findAll(body)) {
            var depth = 1
            var i = match.range.last + 1
            val start = i
            while (i < body.length && depth > 0) {
                when (body[i]) {
                    '{' -> depth++
                    '}' -> depth--
                }
                i++
            }
            if (depth != 0) {
                warnings += "Unterminated \\$name block"
                continue
            }
            body.substring(start, i - 1).split(WHITESPACE).filterTo(result) { it.isNotEmpty() }
        }
        return result
    }

    private fun findMinCommand(body: String, name: String): Int? =
        Regex("""\\$name\s*=?\s*(\d+)""").find(body)?.groupValues?.get(1)?.toInt()

    /**
     * Reads the hyph-utf8 metadata header:
     * ```
     * % hyphenmins:
     * %     generation:      (optional)
     * %         left: 1
     * %         right: 2
     * %     typesetting:     (optional)
     * %         left: 2
     * %         right: 2
     * ```
     */
    internal fun parseHyphenMins(content: String): Pair<Int?, Int?> {
        val sections = HashMap<String, IntArray>() // section → [left, right], -1 = absent
        var inBlock = false
        var blockIndent = 0
        var section = ""

        for (rawLine in content.lineSequence()) {
            val line = rawLine.trimEnd()
            if (!line.startsWith("%")) {
                if (inBlock) break
                continue
            }

            val text = line.substring(1)
            val indent = text.length - text.trimStart().length
            val trimmed = text.trim()

            if (!inBlock) {
                if (trimmed == "hyphenmins:") {
                    inBlock = true
                    blockIndent = indent
                }
                continue
            }

            if (trimmed.isEmpty()) continue
            if (indent <= blockIndent) break

            when {
                trimmed.endsWith(":") -> section = trimmed.dropLast(1).trim().lowercase()
                trimmed.startsWith("left:") || trimmed.startsWith("right:") -> {
                    val value = trimmed.substringAfter(':').trim().toIntOrNull() ?: continue
                    val slot = sections.getOrPut(section) { intArrayOf(-1, -1) }
                    slot[if (trimmed.startsWith("left")) 0 else 1] = value
                }
            }
        }

        val chosen = sections["typesetting"] ?: sections[""] ?: sections["generation"]
            ?: return null to null
        return chosen[0].takeIf { it >= 0 } to chosen[1].takeIf { it >= 0 }
    }
}
