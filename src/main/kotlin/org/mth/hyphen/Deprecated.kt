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
import java.nio.file.Path

// API of version 0.1.0, kept for compatibility. It will be removed in 1.0.

/**
 * The content of a TeX pattern file.
 */
@Deprecated("Renamed to PatternFile", ReplaceWith("PatternFile", "org.mth.hyphen.PatternFile"))
typealias TexPatternFile = PatternFile

/**
 * Loads [HyphenationData] from TeX pattern files.
 */
@Deprecated("Use PatternLoader", ReplaceWith("PatternLoader", "org.mth.hyphen.PatternLoader"))
object TexPatterns {

    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    @Deprecated(
        "Use PatternLoader.loadTex",
        ReplaceWith("PatternLoader.loadTex(path, leftMin, rightMin, charset)", "org.mth.hyphen.PatternLoader")
    )
    fun load(
        path: Path,
        leftMin: Int? = null,
        rightMin: Int? = null,
        charset: Charset = StandardCharsets.UTF_8,
    ): HyphenationData = PatternLoader.loadTex(path, leftMin, rightMin, charset)

    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    @Deprecated(
        "Use PatternLoader.loadTex",
        ReplaceWith("PatternLoader.loadTex(stream, leftMin, rightMin, charset)", "org.mth.hyphen.PatternLoader")
    )
    fun load(
        stream: InputStream,
        leftMin: Int? = null,
        rightMin: Int? = null,
        charset: Charset = StandardCharsets.UTF_8,
    ): HyphenationData = PatternLoader.loadTex(stream, leftMin, rightMin, charset)

    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    @Deprecated(
        "Use PatternLoader.loadTex",
        ReplaceWith("PatternLoader.loadTex(reader, leftMin, rightMin)", "org.mth.hyphen.PatternLoader")
    )
    fun load(reader: Reader, leftMin: Int? = null, rightMin: Int? = null): HyphenationData =
        PatternLoader.loadTex(reader, leftMin, rightMin)

    @JvmStatic
    @JvmOverloads
    @Deprecated(
        "Use PatternLoader.parseTex",
        ReplaceWith("PatternLoader.parseTex(content).toData(leftMin, rightMin)", "org.mth.hyphen.PatternLoader")
    )
    fun parse(content: String, leftMin: Int? = null, rightMin: Int? = null): HyphenationData =
        PatternLoader.parseTex(content).toData(leftMin, rightMin)
}

/**
 * Parser for TeX pattern files.
 */
@Deprecated("Use PatternLoader", ReplaceWith("PatternLoader", "org.mth.hyphen.PatternLoader"))
object TexPatternParser {

    @JvmStatic
    @Deprecated("Use PatternLoader.parseTex", ReplaceWith("PatternLoader.parseTex(content)", "org.mth.hyphen.PatternLoader"))
    fun parse(content: String): PatternFile = PatternLoader.parseTex(content)

    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    @Deprecated(
        "Use PatternLoader.parseTex",
        ReplaceWith("PatternLoader.parseTex(path, charset)", "org.mth.hyphen.PatternLoader")
    )
    fun parse(path: Path, charset: Charset = StandardCharsets.UTF_8): PatternFile = PatternLoader.parseTex(path, charset)

    @JvmStatic
    @Throws(IOException::class)
    @Deprecated(
        "Use PatternLoader.parseTex",
        ReplaceWith("PatternLoader.parseTex(reader.readText())", "org.mth.hyphen.PatternLoader")
    )
    fun parse(reader: Reader): PatternFile = PatternLoader.parseTex(reader.readText())
}
