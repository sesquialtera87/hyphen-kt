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

/**
 * Parser for plain-text pattern files, such as those in the `txt` directory of hyph-utf8: `hyph-xx.pat.txt` (one
 * pattern per line) and the optional `hyph-xx.hyp.txt` (one hyphen-delimited exception per line). Used through
 * [PatternLoader.loadTxt] and [PatternLoader.parseTxt].
 *
 * Blank lines and lines starting with `%` or `#` are ignored, a leading byte order mark is skipped, and several
 * entries on the same line, separated by whitespace, are accepted. These files do not declare the minima.
 *
 * @author Mattia Marelli
 */
internal object TxtFormat {

    /**
     * Parses the content of a pattern file and of an exception file. The minima of the result are always `null`.
     */
    fun parse(patterns: String, exceptions: String = ""): PatternFile {
        val warnings = ArrayList<String>()

        val parsedExceptions = entries(exceptions).mapNotNull { raw ->
            try {
                HyphenationException.parse(raw)
            } catch (e: IllegalArgumentException) {
                warnings += "Skipped invalid exception: ${e.message}"
                null
            }
        }

        return PatternFile(entries(patterns), parsedExceptions, null, null, warnings)
    }

    private val WHITESPACE = Regex("\\s+")

    private fun entries(content: String): List<String> =
        content.removePrefix("\uFEFF").lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith('%') && !it.startsWith('#') }
            .flatMap { it.split(WHITESPACE) }
            .toList()
}
