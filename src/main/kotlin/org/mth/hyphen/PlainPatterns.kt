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
 * Loads [HyphenationData] from plain-text pattern files, such as those in the `txt` directory of
 * [hyph-utf8](https://github.com/hyphenation/tex-hyphen/tree/master/hyph-utf8/tex/generic/hyph-utf8/patterns/txt):
 *
 * - `hyph-xx.pat.txt`: one Liang pattern per line, in TeX syntax (`.` as word boundary);
 * - `hyph-xx.hyp.txt` (optional): one hyphen-delimited exception per line, e.g. `as-so-ciate`.
 *
 * Blank lines and lines starting with `%` or `#` are ignored, a leading byte order mark is skipped, and several
 * entries on the same line, separated by whitespace, are accepted.
 *
 * These files do not declare the hyphenation minima: pass them explicitly (they default to `2`). For hyph-utf8
 * languages the values are listed in the header of the corresponding `.tex` file.
 *
 * ```kotlin
 * val english = PlainPatterns.load(Path.of("hyph-en-us.pat.txt"), Path.of("hyph-en-us.hyp.txt"), leftMin = 2, rightMin = 3)
 * ```
 *
 * @author Mattia Marelli
 */
object PlainPatterns {
    private const val DEFAULT_MIN = 2

    /**
     * Reads a pattern file and, optionally, an exception file (UTF-8 by default).
     *
     * @throws IOException if a file cannot be read.
     * @throws IllegalArgumentException if there are no patterns or a minimum is < 1.
     */
    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    fun load(
        patterns: Path,
        exceptions: Path? = null,
        leftMin: Int = DEFAULT_MIN,
        rightMin: Int = DEFAULT_MIN,
        charset: Charset = StandardCharsets.UTF_8,
    ): HyphenationData = parse(
        Files.readString(patterns, charset),
        exceptions?.let { Files.readString(it, charset) } ?: "",
        leftMin,
        rightMin,
    )

    /**
     * Reads patterns and, optionally, exceptions from streams (UTF-8 by default). The streams are closed.
     *
     * @throws IOException if a stream cannot be read.
     * @throws IllegalArgumentException if there are no patterns or a minimum is < 1.
     */
    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    fun load(
        patterns: InputStream,
        exceptions: InputStream? = null,
        leftMin: Int = DEFAULT_MIN,
        rightMin: Int = DEFAULT_MIN,
        charset: Charset = StandardCharsets.UTF_8,
    ): HyphenationData {
        val patternText = patterns.use { it.reader(charset).readText() }
        val exceptionText = exceptions?.use { it.reader(charset).readText() } ?: ""
        return parse(patternText, exceptionText, leftMin, rightMin)
    }

    /**
     * Reads patterns and, optionally, exceptions from readers. The readers are not closed.
     *
     * @throws IOException if a reader fails.
     * @throws IllegalArgumentException if there are no patterns or a minimum is < 1.
     */
    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    fun load(
        patterns: Reader,
        exceptions: Reader? = null,
        leftMin: Int = DEFAULT_MIN,
        rightMin: Int = DEFAULT_MIN,
    ): HyphenationData = parse(patterns.readText(), exceptions?.readText() ?: "", leftMin, rightMin)

    /**
     * Builds the data from the content of a pattern file and of an exception file.
     *
     * @throws IllegalArgumentException if there are no patterns or a minimum is < 1.
     */
    @JvmStatic
    @JvmOverloads
    fun parse(
        patterns: String,
        exceptions: String = "",
        leftMin: Int = DEFAULT_MIN,
        rightMin: Int = DEFAULT_MIN,
    ): HyphenationData = parseFile(patterns, exceptions).toData(leftMin, rightMin)

    /**
     * Parses the content of a pattern file and of an exception file without building [HyphenationData], e.g. to
     * inspect the [TexPatternFile.warnings]. The minima of the result are always `null`.
     */
    @JvmStatic
    @JvmOverloads
    fun parseFile(patterns: String, exceptions: String = ""): TexPatternFile {
        val warnings = ArrayList<String>()

        val parsedExceptions = entries(exceptions).mapNotNull { raw ->
            try {
                HyphenationException.parse(raw)
            } catch (e: IllegalArgumentException) {
                warnings += "Skipped invalid exception: ${e.message}"
                null
            }
        }

        return TexPatternFile(entries(patterns), parsedExceptions, null, null, warnings)
    }

    private val WHITESPACE = Regex("\\s+")

    private fun entries(content: String): List<String> =
        content.removePrefix("﻿").lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith('%') && !it.startsWith('#') }
            .flatMap { it.split(WHITESPACE) }
            .toList()
}
