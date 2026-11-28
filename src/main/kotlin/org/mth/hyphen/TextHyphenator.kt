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
 * How apostrophes between letters are treated.
 */
enum class ApostropheMode {
    /**
     * [PART_OF_WORD] if the language patterns contain apostrophe rules (e.g. Italian), [SPLIT] otherwise.
     */
    AUTO,

    /**
     * The apostrophe belongs to the word, which is hyphenated as a whole: `dell'anima` → `del-l'a-ni-ma`.
     */
    PART_OF_WORD,

    /**
     * The apostrophe ends the hyphenatable unit and each side is hyphenated separately:
     * `shouldn't` → `shouldn` + `'t` (as TeX does for English).
     */
    SPLIT,
}

/**
 * Options for [TextHyphenator].
 *
 * @property apostrophe Treatment of apostrophes between letters (`'`, `’`).
 * @property hyphenateCompounds If `true`, each part of a hyphenated compound (`anti-inflammatory`) is hyphenated;
 * if `false`, compounds are left untouched.
 * @property skipCamelCase Skip words with an upper-case letter after a lower-case one (`camelCase`, `iPhone`, `McDonald`).
 * @property skipAllCaps Skip words written entirely in upper case (acronyms).
 * @property skipUrlsAndEmails Skip anything that looks like a URL or an e-mail address.
 * @property minWordLength Words shorter than this (in UTF-16 units) are not hyphenated.
 * @property hyphenationSign The string inserted at every break point by [TextHyphenator.hyphenate]:
 * [SOFT_HYPHEN] (default) for rendering, `"-"` to display the syllables, or any other marker your output format needs.
 */
data class TextHyphenationOptions @JvmOverloads constructor(
    val apostrophe: ApostropheMode = ApostropheMode.AUTO,
    val hyphenateCompounds: Boolean = true,
    val skipCamelCase: Boolean = true,
    val skipAllCaps: Boolean = false,
    val skipUrlsAndEmails: Boolean = true,
    val minWordLength: Int = 0,
    val hyphenationSign: String = SOFT_HYPHEN,
)

/**
 * A slice `[start, end)` of the tokenized text.
 */
sealed interface TextToken {
    val start: Int
    val end: Int

    /**
     * The text of this token.
     */
    val value: String

    /**
     * Anything that is not a word: spaces, punctuation, the hyphen of a compound, a splitting apostrophe.
     */
    data class Other(override val start: Int, override val end: Int, override val value: String) : TextToken

    /**
     * A word.
     *
     * @property breaks Absolute offsets in the text where a break is allowed, i.e. the index of the first char of
     * the next syllable. For [WordKind.MANUAL] words, it is the index of the soft hyphen itself.
     */
    class Word(
        override val start: Int,
        override val end: Int,
        override val value: String,
        val kind: WordKind,
        val breaks: IntArray,
    ) : TextToken {
        /**
         * The syllables of the word (soft hyphens removed for [WordKind.MANUAL] words).
         */
        val syllables: List<String>
            get() {
                val relative = IntArray(breaks.size) { breaks[it] - start }
                return splitAt(value, relative).map { if (kind == WordKind.MANUAL) it.replace(SOFT_HYPHEN, "") else it }
            }

        override fun toString(): String = "Word($start..$end, $kind, $syllables)"
    }
}

/**
 * Origin of the break points of a [TextToken.Word].
 */
enum class WordKind {
    /**
     * Break points computed by the [Hyphenator] (patterns or exceptions).
     */
    HYPHENATED,

    /**
     * The word already contains soft hyphens (U+00AD): they are the only break points, as with `\-` in TeX.
     */
    MANUAL,

    /**
     * Not hyphenated (numbers, identifiers, URLs, CamelCase, too short, …).
     */
    SKIPPED,
}

/** U+00AD SOFT HYPHEN. */
const val SOFT_HYPHEN = "­"

/**
 * Hyphenates running text: splits it into words and non-words, hyphenates the words with a [Hyphenator]
 * and renders the result with a configurable hyphenation sign (see [TextHyphenationOptions.hyphenationSign]).
 *
 * The tokenization is lossless: concatenating the [TextToken.value]s of [tokenize] gives back the input.
 *
 * Words are maximal runs of letters, combining marks (needed by Indic scripts) and format characters
 * (soft hyphen, ZWJ, ZWNJ). Hyphens, apostrophes and underscores are part of a run only *between* word
 * characters. Then:
 * - runs containing digits or an inner underscore (`mp3`, `snake_case`) are skipped;
 * - hyphens split compounds into separately hyphenated parts;
 * - apostrophes are handled according to [TextHyphenationOptions.apostrophe];
 * - words already containing soft hyphens keep exactly those break points, so with the default sign the operation
 *   is idempotent: hyphenating a text already hyphenated with [SOFT_HYPHEN] does not change it.
 *
 * Instances are immutable and thread-safe.
 *
 * @author Mattia Marelli
 */
class TextHyphenator @JvmOverloads constructor(
    val hyphenator: Hyphenator,
    val options: TextHyphenationOptions = TextHyphenationOptions(),
) {
    private val splitApostrophes = when (options.apostrophe) {
        ApostropheMode.AUTO -> !hyphenator.data.patternsHandleApostrophe
        ApostropheMode.PART_OF_WORD -> false
        ApostropheMode.SPLIT -> true
    }

    /**
     * Splits [text] into tokens and computes the break points of each word.
     */
    fun tokenize(text: CharSequence): List<TextToken> {
        val tokens = ArrayList<TextToken>()

        // Current whitespace-delimited chunk, and whether it is a URL / e-mail
        var chunkEnd = -1
        var chunkSkipped = false

        val len = text.length
        var otherStart = 0
        var i = 0

        while (i < len) {
            val cp = Character.codePointAt(text, i)

            if (!isWordChar(cp)) {
                i += Character.charCount(cp)
                continue
            }

            // Extend the run: word chars, plus joiners only when followed by a word char
            val runStart = i
            var end = i + Character.charCount(cp)

            while (end < len) {
                val c = Character.codePointAt(text, end)
                if (isWordChar(c)) {
                    end += Character.charCount(c)
                } else if (isJoiner(c) && end + 1 < len && isWordChar(Character.codePointAt(text, end + 1))) {
                    end += 1 // joiners are all BMP
                } else {
                    break
                }
            }

            if (otherStart < runStart) tokens.add(other(text, otherStart, runStart))

            if (options.skipUrlsAndEmails && runStart >= chunkEnd) {
                var cs = runStart
                while (cs > 0 && !Character.isWhitespace(text[cs - 1])) cs--
                var ce = end
                while (ce < len && !Character.isWhitespace(text[ce])) ce++
                chunkEnd = ce
                chunkSkipped = isUrlOrEmail(text, cs, ce)
            }

            processRun(text, runStart, end, options.skipUrlsAndEmails && chunkSkipped, tokens)

            otherStart = end
            i = end
        }

        if (otherStart < len) tokens.add(other(text, otherStart, len))
        return tokens
    }

    /**
     * All break offsets in [text], in increasing order (see [TextToken.Word.breaks]).
     */
    fun breakOffsets(text: CharSequence): IntArray {
        val result = IntArrayList(text.length / 4 + 1)
        for (token in tokenize(text)) {
            if (token is TextToken.Word) for (b in token.breaks) result.add(b)
        }
        return result.toArray()
    }

    /**
     * Returns [text] with [hyphenationSign] inserted at every break point.
     *
     * Soft hyphens of manually hyphenated words are replaced by [hyphenationSign]; everything else is copied unchanged.
     *
     * @param hyphenationSign Overrides [TextHyphenationOptions.hyphenationSign] for this call.
     */
    @JvmOverloads
    fun hyphenate(text: CharSequence, hyphenationSign: String = options.hyphenationSign): String {
        val sb = StringBuilder(text.length + text.length / 4)

        for (token in tokenize(text)) {
            if (token !is TextToken.Word || token.kind == WordKind.SKIPPED) {
                sb.append(text, token.start, token.end)
                continue
            }

            val breaks = token.breaks
            val manual = token.kind == WordKind.MANUAL
            var b = 0

            for (idx in token.start until token.end) {
                if (b < breaks.size && breaks[b] == idx) {
                    sb.append(hyphenationSign)
                    b++
                }
                val c = text[idx]
                if (!(manual && c == SHY)) sb.append(c)
            }
        }
        return sb.toString()
    }

    // ---------------------------------------------------------------------------------------------------------

    private fun processRun(text: CharSequence, start: Int, end: Int, inSkipRange: Boolean, tokens: MutableList<TextToken>) {
        if (inSkipRange || containsIdentifierChars(text, start, end)) {
            tokens.add(word(text, start, end, WordKind.SKIPPED, NO_BREAKS))
            return
        }

        val compound = (start until end).any { isHyphen(text[it]) }
        var partStart = start

        for (idx in start until end) {
            val c = text[idx]
            val splitsHere = isHyphen(c) || (splitApostrophes && isApostrophe(c))
            if (!splitsHere) continue

            addPart(text, partStart, idx, compound, tokens)
            tokens.add(other(text, idx, idx + 1))
            partStart = idx + 1
        }
        addPart(text, partStart, end, compound, tokens)
    }

    private fun addPart(text: CharSequence, start: Int, end: Int, inCompound: Boolean, tokens: MutableList<TextToken>) {
        if (start >= end) return

        val skip = (inCompound && !options.hyphenateCompounds) ||
                end - start < options.minWordLength ||
                (options.skipCamelCase && isCamelCase(text, start, end)) ||
                (options.skipAllCaps && isAllCaps(text, start, end))

        if (skip) {
            tokens.add(word(text, start, end, WordKind.SKIPPED, NO_BREAKS))
            return
        }

        val shyBreaks = softHyphenBreaks(text, start, end)
        if (shyBreaks != null) {
            tokens.add(word(text, start, end, WordKind.MANUAL, shyBreaks))
            return
        }

        val value = text.substring(start, end)
        val points = hyphenator.hyphenationPoints(value)
        for (k in points.indices) points[k] += start
        tokens.add(TextToken.Word(start, end, value, WordKind.HYPHENATED, points))
    }

    /**
     * Offsets of the soft hyphens of a word, ignoring leading, trailing and repeated ones;
     * `null` if the word contains no soft hyphen.
     */
    private fun softHyphenBreaks(text: CharSequence, start: Int, end: Int): IntArray? {
        var found = false
        val result = IntArrayList(4)
        var seenLetter = false
        var pending = -1

        for (idx in start until end) {
            if (text[idx] == SHY) {
                found = true
                if (seenLetter && pending < 0) pending = idx
            } else {
                if (pending >= 0) result.add(pending)
                pending = -1
                seenLetter = true
            }
        }
        return if (found) result.toArray() else null
    }

    private fun other(text: CharSequence, start: Int, end: Int) = TextToken.Other(start, end, text.substring(start, end))

    private fun word(text: CharSequence, start: Int, end: Int, kind: WordKind, breaks: IntArray) =
        TextToken.Word(start, end, text.substring(start, end), kind, breaks)

    private companion object {
        const val SHY = '­'
        val NO_BREAKS = IntArray(0)
        /**
         * Whether the whitespace-delimited chunk `[start, end)` looks like a URL (`scheme://…`, `www.…`, `mailto:…`)
         * or an e-mail address (`…@domain.tld`). Linear, no regex.
         */
        fun isUrlOrEmail(text: CharSequence, start: Int, end: Int): Boolean {
            // Leading punctuation such as "(" or "«" is not part of the address
            var s = start
            while (s < end && !Character.isLetterOrDigit(text[s])) s++

            if (startsWithIgnoreCase(text, s, end, "www.") || startsWithIgnoreCase(text, s, end, "mailto:")) return true

            for (idx in s until end) {
                when (text[idx]) {
                    ':' -> if (idx + 2 < end && text[idx + 1] == '/' && text[idx + 2] == '/' && idx > s) return true
                    '@' -> if (idx > s && Character.isLetterOrDigit(text[idx - 1])) {
                        // a dot followed by a letter or digit somewhere after the '@'
                        for (k in idx + 1 until end - 1) {
                            if (text[k] == '.' && k > idx + 1 && Character.isLetterOrDigit(text[k + 1])) return true
                        }
                    }
                }
            }
            return false
        }

        fun startsWithIgnoreCase(text: CharSequence, start: Int, end: Int, prefix: String): Boolean {
            if (end - start < prefix.length) return false
            for (k in prefix.indices) {
                if (Character.toLowerCase(text[start + k]) != prefix[k]) return false
            }
            return true
        }

        fun isWordChar(cp: Int): Boolean {
            if (Character.isLetterOrDigit(cp)) return true
            return when (Character.getType(cp).toByte()) {
                Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK -> true
                // Soft hyphen, ZWJ, ZWNJ, word joiner… but not ZERO WIDTH SPACE and BOM, which separate words
                Character.FORMAT -> cp != 0x200B && cp != 0xFEFF
                else -> false
            }
        }

        fun isHyphen(c: Char) = c == '-' || c == '‐'

        fun isApostrophe(c: Char) = c == '\'' || c == '’'

        fun isJoiner(cp: Int) = cp == '_'.code || (cp <= 0xFFFF && (isHyphen(cp.toChar()) || isApostrophe(cp.toChar())))

        fun containsIdentifierChars(text: CharSequence, start: Int, end: Int): Boolean {
            for (idx in start until end) {
                val c = text[idx]
                if (c == '_' || Character.isDigit(c)) return true
            }
            return false
        }

        fun isCamelCase(text: CharSequence, start: Int, end: Int): Boolean {
            for (idx in start + 1 until end) {
                if (Character.isUpperCase(text[idx]) && Character.isLowerCase(text[idx - 1])) return true
            }
            return false
        }

        fun isAllCaps(text: CharSequence, start: Int, end: Int): Boolean {
            var letters = 0
            for (idx in start until end) {
                val c = text[idx]
                if (Character.isLetter(c)) {
                    if (!Character.isUpperCase(c)) return false
                    letters++
                }
            }
            return letters > 1
        }

        fun CharSequence.substring(start: Int, end: Int): String = subSequence(start, end).toString()
    }
}

/**
 * Shortcut for `TextHyphenator(this, options).hyphenate(text)`.
 */
@JvmOverloads
fun Hyphenator.hyphenateText(
    text: CharSequence,
    options: TextHyphenationOptions = TextHyphenationOptions(),
): String = TextHyphenator(this, options).hyphenate(text)

/**
 * Shortcut for `TextHyphenator(this).hyphenate(text, hyphenationSign)`.
 */
fun Hyphenator.hyphenateText(text: CharSequence, hyphenationSign: String): String =
    TextHyphenator(this).hyphenate(text, hyphenationSign)
