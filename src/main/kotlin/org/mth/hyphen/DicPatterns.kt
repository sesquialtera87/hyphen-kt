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
import java.nio.charset.Charset
import java.nio.file.Files
import java.nio.file.Path

/**
 * Loads [HyphenationData] from the hyphenation dictionaries of LibreOffice and other libhyphen-based software
 * (`hyph_xx_YY.dic`).
 *
 * The format is:
 * - first line: the character encoding of the file (e.g. `UTF-8`, `ISO8859-1`, `microsoft-cp1251`);
 * - optional keywords, one per line: `LEFTHYPHENMIN n` and `RIGHTHYPHENMIN n` set the minima;
 * - Liang patterns, one per line, in TeX syntax (`.` as word boundary);
 * - comment lines starting with `%` or `#`.
 *
 * Two libhyphen extensions are not supported, and are reported in [TexPatternFile.warnings]:
 * - two-level hyphenation of compound words (`NEXTLEVEL`, `COMPOUNDLEFTHYPHENMIN`, `COMPOUNDRIGHTHYPHENMIN`):
 *   only the patterns of the second level, which hyphenate the word parts, are used;
 * - non-standard hyphenation, where a break changes letters (e.g. Hungarian `asszony` → `asz-szony`, written as
 *   `as5szon2y/sz=,2,1`): these rules are skipped entirely, so the standard patterns decide alone.
 * `NOHYPHEN` is ignored as well.
 *
 * ```kotlin
 * val english = DicPatterns.load(Path.of("/usr/share/hyphen/hyph_en_US.dic"))
 * ```
 *
 * @author Mattia Marelli
 */
object DicPatterns {

    /**
     * Reads a `.dic` file.
     *
     * @param leftMin Overrides `LEFTHYPHENMIN`; if both are absent, `2` is used.
     * @param rightMin Overrides `RIGHTHYPHENMIN`; if both are absent, `2` is used.
     * @throws IOException if the file cannot be read.
     * @throws IllegalArgumentException if the encoding is unknown, there are no patterns or a minimum is < 1.
     */
    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    fun load(path: Path, leftMin: Int? = null, rightMin: Int? = null): HyphenationData =
        parse(Files.readAllBytes(path), leftMin, rightMin)

    /**
     * Reads a `.dic` file from a stream. The stream is closed.
     *
     * @throws IOException if the stream cannot be read.
     * @throws IllegalArgumentException if the encoding is unknown, there are no patterns or a minimum is < 1.
     */
    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    fun load(stream: InputStream, leftMin: Int? = null, rightMin: Int? = null): HyphenationData =
        parse(stream.use { it.readBytes() }, leftMin, rightMin)

    /**
     * Builds the data from the bytes of a `.dic` file.
     *
     * @throws IllegalArgumentException if the encoding is unknown, there are no patterns or a minimum is < 1.
     */
    @JvmStatic
    @JvmOverloads
    fun parse(bytes: ByteArray, leftMin: Int? = null, rightMin: Int? = null): HyphenationData =
        parseFile(bytes).toData(leftMin, rightMin)

    /**
     * Parses the bytes of a `.dic` file without building [HyphenationData], e.g. to inspect the warnings.
     *
     * @throws IllegalArgumentException if the encoding declared on the first line is unknown.
     */
    @JvmStatic
    fun parseFile(bytes: ByteArray): TexPatternFile {
        var start = 0
        // UTF-8 byte order mark
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            start = 3
        }

        var end = start
        while (end < bytes.size && bytes[end] != '\n'.code.toByte() && bytes[end] != '\r'.code.toByte()) end++

        val declared = String(bytes, start, end - start, Charsets.US_ASCII).trim()
        val charset = charsetOf(declared)
        return parseContent(String(bytes, end, bytes.size - end, charset))
    }

    /**
     * Parses the content of a `.dic` file already decoded, without its first line (the encoding declaration).
     */
    @JvmStatic
    fun parseContent(content: String): TexPatternFile {
        val warnings = ArrayList<String>()
        var patterns = ArrayList<String>()
        var leftMin: Int? = null
        var rightMin: Int? = null
        var nonStandard = 0
        val ignoredKeywords = LinkedHashSet<String>()

        for (rawLine in content.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith('%') || line.startsWith('#')) continue

            val tokens = line.split(WHITESPACE)
            val keyword = tokens[0]

            when {
                keyword == "LEFTHYPHENMIN" || keyword == "RIGHTHYPHENMIN" -> {
                    val value = tokens.getOrNull(1)?.toIntOrNull()
                    if (value == null) {
                        warnings += "Invalid $keyword line: '$line'"
                    } else if (keyword == "LEFTHYPHENMIN") {
                        leftMin = value
                    } else {
                        rightMin = value
                    }
                }

                keyword == "NEXTLEVEL" -> {
                    if (patterns.isNotEmpty()) {
                        warnings += "Two-level hyphenation is not supported: ${patterns.size} first-level patterns ignored"
                    }
                    patterns = ArrayList()
                }

                keyword in IGNORED_KEYWORDS -> ignoredKeywords += keyword

                keyword.all { it.isUpperCase() || it == '_' } && keyword.length > 1 && keyword.any { it.isLetter() } ->
                    warnings += "Unknown keyword ignored: '$line'"

                else -> for (token in tokens) {
                    if ('/' in token) nonStandard++ else patterns += token
                }
            }
        }

        if (ignoredKeywords.isNotEmpty()) {
            warnings += "Keywords not supported, ignored: ${ignoredKeywords.joinToString()}"
        }
        if (nonStandard > 0) {
            warnings += "Non-standard hyphenation is not supported: $nonStandard rules skipped"
        }

        return TexPatternFile(patterns, emptyList(), leftMin, rightMin, warnings)
    }

    // ---------------------------------------------------------------------------------------------------------

    private val WHITESPACE = Regex("\\s+")

    private val IGNORED_KEYWORDS = setOf("COMPOUNDLEFTHYPHENMIN", "COMPOUNDRIGHTHYPHENMIN", "NOHYPHEN")

    /**
     * Resolves the encoding names used by libhyphen dictionaries (`ISO8859-1`, `microsoft-cp1251`, …).
     */
    internal fun charsetOf(name: String): Charset {
        require(name.isNotEmpty()) { "Missing encoding declaration on the first line" }

        val candidates = listOf(
            name,
            name.replace(Regex("(?i)^ISO[-_]?8859[-_]?(\\d+)$"), "ISO-8859-$1"),
            name.replace(Regex("(?i)^(microsoft-)?cp[-_]?(\\d+)$"), "windows-$2"),
        )
        for (candidate in candidates) {
            try {
                if (Charset.isSupported(candidate)) return Charset.forName(candidate)
            } catch (_: IllegalArgumentException) {
                // illegal charset name: try the next candidate
            }
        }
        throw IllegalArgumentException("Unsupported encoding '$name' declared on the first line")
    }
}
