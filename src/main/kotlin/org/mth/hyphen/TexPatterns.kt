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

import com.eclipsesource.json.JsonArray
import com.eclipsesource.json.JsonObject
import com.eclipsesource.json.WriterConfig
import org.tinylog.Logger
import java.io.IOException
import java.io.InputStream
import java.io.Reader
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path

/**
 * The content of a TeX hyphenation file.
 *
 * @property patterns Liang patterns in TeX syntax (`.` as word boundary), e.g. `".ab3c"`.
 * @property exceptions Hyphen-delimited exception words from `\hyphenation{…}`, e.g. `"ta-ble"`.
 * @property leftMin Minimum left fragment declared by the file, or `null` if not declared.
 * @property rightMin Minimum right fragment declared by the file, or `null` if not declared.
 */
data class TexPatternFile(
    val patterns: List<String>,
    val exceptions: List<String>,
    val leftMin: Int?,
    val rightMin: Int?,
)

/**
 * Parser for TeX hyphenation pattern files, primarily the UTF-8 files of the
 * [hyph-utf8](https://github.com/hyphenation/tex-hyphen) project (`hyph-xx.tex`), but also tolerant of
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
 * Other TeX commands (`\message`, `\lccode`, …) are ignored. Entries still containing a backslash after
 * decoding (e.g. `\'e` accents) are skipped with a warning.
 *
 * @author Mattia Marelli
 */
object TexPatternParser {

    /**
     * Parses the content of a TeX hyphenation file.
     */
    @JvmStatic
    fun parse(content: String): TexPatternFile {
        val (metaLeft, metaRight) = parseHyphenMins(content)
        val body = decodeCaretNotation(stripComments(content))

        val left = findMinCommand(body, "lefthyphenmin") ?: metaLeft // NON-NLS
        val right = findMinCommand(body, "righthyphenmin") ?: metaRight // NON-NLS

        val patterns = blocks(body, "patterns").filter { token -> // NON-NLS
            val ok = '\\' !in token && '{' !in token && '}' !in token
            if (!ok) Logger.warn { "Skipping unsupported pattern '$token'" } // NON-NLS
            ok
        }

        val exceptions = blocks(body, "hyphenation").filter { token -> // NON-NLS
            val ok = '\\' !in token && '{' !in token && '}' !in token
            if (!ok) Logger.warn { "Skipping unsupported exception '$token'" } // NON-NLS
            ok
        }

        return TexPatternFile(patterns, exceptions, left, right)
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
    private fun blocks(body: String, name: String): List<String> {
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
                Logger.warn { "Unterminated \\$name block" } // NON-NLS
                continue
            }
            body.substring(start, i - 1).split(WHITESPACE).filterTo(result) { it.isNotEmpty() }
        }
        return result
    }

    private val WHITESPACE = Regex("\\s+")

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
                if (trimmed == "hyphenmins:") { // NON-NLS
                    inBlock = true
                    blockIndent = indent
                }
                continue
            }

            if (trimmed.isEmpty()) continue
            if (indent <= blockIndent) break

            when {
                trimmed.endsWith(":") -> section = trimmed.dropLast(1).trim().lowercase()
                trimmed.startsWith("left:") || trimmed.startsWith("right:") -> { // NON-NLS
                    val value = trimmed.substringAfter(':').trim().toIntOrNull() ?: continue
                    val slot = sections.getOrPut(section) { intArrayOf(-1, -1) }
                    slot[if (trimmed.startsWith("left")) 0 else 1] = value // NON-NLS
                }
            }
        }

        val chosen = sections["typesetting"] ?: sections[""] ?: sections["generation"] // NON-NLS
            ?: return null to null
        return chosen[0].takeIf { it >= 0 } to chosen[1].takeIf { it >= 0 }
    }
}

/**
 * A [HyphenationLanguage] built from a TeX hyphenation file at runtime.
 *
 * ```kotlin
 * val de = TexHyphenationLanguage.fromFile("DE", Path.of("hyph-de-1996.tex"))
 * val latin = TexHyphenationLanguage.fromFile("LA-LIT", Path.of("hyph-la-x-liturgic.tex"), leftMin = 1, rightMin = 1)
 * Hyphenator.getInstance(de).hyphenate("Silbentrennung")
 * ```
 *
 * The instance is ready to use (no lazy initialization). Its minima can still be changed, but changes only
 * affect [Hyphenator] instances created afterwards (see [Hyphenator.invalidate]).
 *
 * @author Mattia Marelli
 */
class TexHyphenationLanguage private constructor(
    override val code: String,
    leftMin: Int,
    rightMin: Int,
    patterns: Map<Int, String>,
    exceptions: List<HyphenationException>,
) : HyphenationLanguage {

    @Volatile
    override var leftMin: Int = leftMin

    @Volatile
    override var rightMin: Int = rightMin

    @Volatile
    override var patterns: Map<Int, String>? = patterns

    @Volatile
    override var exceptions: List<HyphenationException> = exceptions

    override val isInitialized: Boolean
        get() = patterns?.isNotEmpty() == true

    override fun toString(): String = "TexHyphenationLanguage($code, leftMin=$leftMin, rightMin=$rightMin)"

    /**
     * Serializes this language in the JSON format read by [initializePattern] (`"leftMin"`, `"rightMin"`,
     * `"patterns"` with `_` as boundary, `"exceptions"`), so that a `.tex` file can be converted once into a
     * resource for [HyphenationPattern].
     *
     * @param pretty Pretty-print the output.
     */
    @JvmOverloads
    fun toJson(pretty: Boolean = false): String {
        val json = JsonObject()
        json.add("leftMin", leftMin) // NON-NLS
        json.add("rightMin", rightMin) // NON-NLS

        val patternArray = JsonArray()
        val map = patterns ?: emptyMap()
        for ((length, concatenated) in map.toSortedMap()) {
            var i = 0
            while (i + length <= concatenated.length) {
                patternArray.add(concatenated.substring(i, i + length))
                i += length
            }
        }
        json.add("patterns", patternArray) // NON-NLS

        if (exceptions.isNotEmpty()) {
            val exceptionArray = JsonArray()
            exceptions.forEach { exceptionArray.add(it.toRawString()) }
            json.add("exceptions", exceptionArray) // NON-NLS
        }

        return if (pretty) json.toString(WriterConfig.PRETTY_PRINT) else json.toString()
    }

    companion object {
        private const val DEFAULT_MIN = 2

        /**
         * Builds a language from already parsed content.
         *
         * @param leftMin Overrides the value declared in the file; if both are absent, `2` is used.
         * @param rightMin Overrides the value declared in the file; if both are absent, `2` is used.
         * @throws IllegalArgumentException if the file defines no patterns.
         */
        @JvmStatic
        @JvmOverloads
        fun from(code: String, file: TexPatternFile, leftMin: Int? = null, rightMin: Int? = null): TexHyphenationLanguage {
            require(file.patterns.isNotEmpty()) { "No \\patterns found for language $code" } // NON-NLS

            val patternMap = HashMap<Int, StringBuilder>()
            for (pattern in file.patterns) {
                // TeX '.' boundary → '_' used by the trie; same normalization as the words to hyphenate
                val chars = CharArray(pattern.length) { i ->
                    val c = pattern[i]
                    if (c == '.') '_' else normalizeChar(c)
                }
                patternMap.getOrPut(chars.size) { StringBuilder() }.append(chars)
            }

            val exceptions = file.exceptions
                .mapNotNull { raw ->
                    try {
                        HyphenationException.parse(raw)
                    } catch (e: IllegalArgumentException) {
                        Logger.warn { "Skipping invalid exception in $code: ${e.message}" } // NON-NLS
                        null
                    }
                }
                .distinctBy { it.word }
                .sortedBy { it.word }

            return TexHyphenationLanguage(
                code = code,
                leftMin = leftMin ?: file.leftMin ?: DEFAULT_MIN,
                rightMin = rightMin ?: file.rightMin ?: DEFAULT_MIN,
                patterns = patternMap.mapValues { it.value.toString() },
                exceptions = exceptions,
            )
        }

        /**
         * Parses [content] (the text of a `.tex` file).
         */
        @JvmStatic
        @JvmOverloads
        fun fromString(code: String, content: String, leftMin: Int? = null, rightMin: Int? = null) =
            from(code, TexPatternParser.parse(content), leftMin, rightMin)

        /**
         * Reads a `.tex` file (UTF-8 by default).
         */
        @JvmStatic
        @JvmOverloads
        @Throws(IOException::class)
        fun fromFile(
            code: String,
            path: Path,
            leftMin: Int? = null,
            rightMin: Int? = null,
            charset: Charset = StandardCharsets.UTF_8,
        ) = from(code, TexPatternParser.parse(path, charset), leftMin, rightMin)

        /**
         * Reads a `.tex` file from a stream (UTF-8 by default). The stream is closed.
         */
        @JvmStatic
        @JvmOverloads
        @Throws(IOException::class)
        fun fromStream(
            code: String,
            stream: InputStream,
            leftMin: Int? = null,
            rightMin: Int? = null,
            charset: Charset = StandardCharsets.UTF_8,
        ) = stream.reader(charset).use { fromString(code, it.readText(), leftMin, rightMin) }
    }
}
