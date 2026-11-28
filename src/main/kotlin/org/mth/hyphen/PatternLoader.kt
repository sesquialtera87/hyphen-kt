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
 * Loads [HyphenationData] from hyphenation pattern files:
 *
 * | Format | Files | Methods |
 * |---|---|---|
 * | TeX | `hyph-xx.tex` (hyph-utf8, TeX distributions) | [loadTex], [parseTex] |
 * | Plain text | `hyph-xx.pat.txt` + optional `hyph-xx.hyp.txt` (hyph-utf8) | [loadTxt], [parseTxt] |
 * | libhyphen | `hyph_xx_YY.dic` (LibreOffice and others) | [loadDic], [parseDic] |
 *
 * [load] picks the format from the file name.
 *
 * The minima are taken, in order of priority, from the `leftMin`/`rightMin` arguments, from the file when the
 * format declares them (TeX, libhyphen), and finally default to `2`.
 *
 * Entries that cannot be used are skipped. The `load` methods hide them; the `parse` methods return a
 * [PatternFile] whose [PatternFile.warnings] list them, and [PatternFile.toData] then builds the data.
 *
 * ```kotlin
 * val italian = PatternLoader.loadTex(Path.of("hyph-it.tex"))
 * val latin = PatternLoader.loadTex(Path.of("hyph-la-x-liturgic.tex"), leftMin = 1, rightMin = 1)
 * val english = PatternLoader.loadDic(Path.of("hyph_en_US.dic"))
 * val german = PatternLoader.load(Path.of("hyph-de-1901.pat.txt"))   // finds hyph-de-1901.hyp.txt if present
 * ```
 *
 * @author Mattia Marelli
 */
object PatternLoader {

    // --- Any format ------------------------------------------------------------------------------------------

    /**
     * Loads a pattern file, choosing the format from its name: `.tex`, `.dic`, or `.txt` for plain text. For
     * `xxx.pat.txt`, the exceptions in `xxx.hyp.txt` are loaded too if that file exists. Files are read as
     * UTF-8, except `.dic` files, which declare their encoding.
     *
     * @throws IOException if a file cannot be read.
     * @throws IllegalArgumentException if the format is not recognized, there are no patterns or a minimum is < 1.
     */
    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    fun load(path: Path, leftMin: Int? = null, rightMin: Int? = null): HyphenationData {
        val name = path.fileName?.toString()?.lowercase() ?: ""
        return when {
            name.endsWith(".tex") -> loadTex(path, leftMin, rightMin)
            name.endsWith(".dic") -> loadDic(path, leftMin, rightMin)
            name.endsWith(".hyp.txt") ->
                throw IllegalArgumentException("$path contains exceptions only: load the .pat.txt file instead")
            name.endsWith(".pat.txt") -> {
                val fileName = path.fileName.toString()
                val exceptions = path.resolveSibling(fileName.dropLast(".pat.txt".length) + ".hyp.txt")
                loadTxt(path, exceptions.takeIf { Files.isRegularFile(it) }, leftMin, rightMin)
            }
            name.endsWith(".txt") -> loadTxt(path, null, leftMin, rightMin)
            else -> throw IllegalArgumentException("Unknown pattern file format: $path (expected .tex, .dic or .txt)")
        }
    }

    // --- TeX -------------------------------------------------------------------------------------------------

    /**
     * Reads a TeX pattern file (UTF-8 by default).
     *
     * @throws IOException if the file cannot be read.
     * @throws IllegalArgumentException if there are no patterns or a minimum is < 1.
     */
    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    fun loadTex(
        path: Path,
        leftMin: Int? = null,
        rightMin: Int? = null,
        charset: Charset = StandardCharsets.UTF_8,
    ): HyphenationData = parseTex(path, charset).toData(leftMin, rightMin)

    /**
     * Reads a TeX pattern file from a stream (UTF-8 by default). The stream is closed.
     *
     * @throws IOException if the stream cannot be read.
     * @throws IllegalArgumentException if there are no patterns or a minimum is < 1.
     */
    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    fun loadTex(
        stream: InputStream,
        leftMin: Int? = null,
        rightMin: Int? = null,
        charset: Charset = StandardCharsets.UTF_8,
    ): HyphenationData = stream.use { parseTex(it.reader(charset).readText()) }.toData(leftMin, rightMin)

    /**
     * Reads a TeX pattern file from [reader]. The reader is not closed.
     *
     * @throws IOException if the reader fails.
     * @throws IllegalArgumentException if there are no patterns or a minimum is < 1.
     */
    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    fun loadTex(reader: Reader, leftMin: Int? = null, rightMin: Int? = null): HyphenationData =
        parseTex(reader.readText()).toData(leftMin, rightMin)

    /**
     * Parses the content of a TeX pattern file.
     */
    @JvmStatic
    fun parseTex(content: String): PatternFile = TexFormat.parse(content)

    /**
     * Reads and parses a TeX pattern file (UTF-8 by default).
     *
     * @throws IOException if the file cannot be read.
     */
    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    fun parseTex(path: Path, charset: Charset = StandardCharsets.UTF_8): PatternFile =
        TexFormat.parse(Files.readString(path, charset))

    // --- Plain text ------------------------------------------------------------------------------------------

    /**
     * Reads a plain-text pattern file and, optionally, an exception file (UTF-8 by default). These files do not
     * declare the minima: for hyph-utf8 languages the values are in the header of the corresponding `.tex` file.
     *
     * @throws IOException if a file cannot be read.
     * @throws IllegalArgumentException if there are no patterns or a minimum is < 1.
     */
    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    fun loadTxt(
        patterns: Path,
        exceptions: Path? = null,
        leftMin: Int? = null,
        rightMin: Int? = null,
        charset: Charset = StandardCharsets.UTF_8,
    ): HyphenationData = parseTxt(
        Files.readString(patterns, charset),
        exceptions?.let { Files.readString(it, charset) } ?: "",
    ).toData(leftMin, rightMin)

    /**
     * Reads plain-text patterns and, optionally, exceptions from streams (UTF-8 by default). The streams are closed.
     *
     * @throws IOException if a stream cannot be read.
     * @throws IllegalArgumentException if there are no patterns or a minimum is < 1.
     */
    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    fun loadTxt(
        patterns: InputStream,
        exceptions: InputStream? = null,
        leftMin: Int? = null,
        rightMin: Int? = null,
        charset: Charset = StandardCharsets.UTF_8,
    ): HyphenationData {
        val patternText = patterns.use { it.reader(charset).readText() }
        val exceptionText = exceptions?.use { it.reader(charset).readText() } ?: ""
        return parseTxt(patternText, exceptionText).toData(leftMin, rightMin)
    }

    /**
     * Reads plain-text patterns and, optionally, exceptions from readers. The readers are not closed.
     *
     * @throws IOException if a reader fails.
     * @throws IllegalArgumentException if there are no patterns or a minimum is < 1.
     */
    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    fun loadTxt(
        patterns: Reader,
        exceptions: Reader? = null,
        leftMin: Int? = null,
        rightMin: Int? = null,
    ): HyphenationData = parseTxt(patterns.readText(), exceptions?.readText() ?: "").toData(leftMin, rightMin)

    /**
     * Parses the content of a plain-text pattern file and of an exception file. The minima of the result are
     * always `null`.
     */
    @JvmStatic
    @JvmOverloads
    fun parseTxt(patterns: String, exceptions: String = ""): PatternFile = TxtFormat.parse(patterns, exceptions)

    // --- libhyphen -------------------------------------------------------------------------------------------

    /**
     * Reads a libhyphen `.dic` file; the encoding is declared on its first line.
     *
     * Two-level compound hyphenation (`NEXTLEVEL`) and non-standard hyphenation are not supported: only the
     * second-level patterns are used and non-standard rules are skipped (see [parseDic] for the warnings).
     *
     * @throws IOException if the file cannot be read.
     * @throws IllegalArgumentException if the encoding is unknown, there are no patterns or a minimum is < 1.
     */
    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    fun loadDic(path: Path, leftMin: Int? = null, rightMin: Int? = null): HyphenationData =
        parseDic(Files.readAllBytes(path)).toData(leftMin, rightMin)

    /**
     * Reads a libhyphen `.dic` file from a stream. The stream is closed.
     *
     * @throws IOException if the stream cannot be read.
     * @throws IllegalArgumentException if the encoding is unknown, there are no patterns or a minimum is < 1.
     */
    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    fun loadDic(stream: InputStream, leftMin: Int? = null, rightMin: Int? = null): HyphenationData =
        parseDic(stream.use { it.readBytes() }).toData(leftMin, rightMin)

    /**
     * Parses the bytes of a libhyphen `.dic` file.
     *
     * @throws IllegalArgumentException if the encoding declared on the first line is unknown.
     */
    @JvmStatic
    fun parseDic(bytes: ByteArray): PatternFile = DicFormat.parse(bytes)
}

/**
 * The content of a pattern file, as returned by the `parse` methods of [PatternLoader].
 *
 * @property patterns Liang patterns in TeX syntax (`.` as word boundary), e.g. `".ab3c"`.
 * @property exceptions The valid exceptions of the file.
 * @property leftMin Minimum left fragment declared by the file, or `null` if not declared.
 * @property rightMin Minimum right fragment declared by the file, or `null` if not declared.
 * @property warnings Entries that were skipped, and features that are not supported, with the reason.
 */
data class PatternFile(
    val patterns: List<String>,
    val exceptions: List<HyphenationException>,
    val leftMin: Int?,
    val rightMin: Int?,
    val warnings: List<String>,
) {
    /**
     * Converts into [HyphenationData].
     *
     * @param leftMin Overrides [PatternFile.leftMin]; if both are absent, `2` is used.
     * @param rightMin Overrides [PatternFile.rightMin]; if both are absent, `2` is used.
     * @throws IllegalArgumentException if there are no patterns or a minimum is < 1.
     */
    @JvmOverloads
    fun toData(leftMin: Int? = null, rightMin: Int? = null): HyphenationData {
        require(patterns.isNotEmpty()) { "No patterns found" }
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
