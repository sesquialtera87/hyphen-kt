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
 * A word paired with its pre-determined break points.
 *
 * An exception with no [locations] is valid and means "never hyphenate this word" (as in TeX's `\hyphenation`).
 *
 * @param word The unhyphenated word, in any case and Unicode form: it is normalized to NFC and lower-cased
 * (see [hyphenationKey]).
 * @param locations Strictly increasing offsets in `1 until word.length` of the word as passed, where a break is
 * allowed; a break cannot precede a combining mark or split a surrogate pair.
 * @author Mattia Marelli
 */
class HyphenationException(word: String, locations: IntArray) {

    /**
     * The normalized (NFC, lower-case), unhyphenated word.
     */
    val word: String

    private val offsets: IntArray

    init {
        require(word.isNotEmpty()) { "Exception word cannot be empty" }
        var previous = 0
        for (offset in locations) {
            require(offset > previous && offset < word.length) { "Invalid break offsets for '$word'" }
            require(!isInsideCharacter(word[offset])) { "Break inside a character in '$word' at $offset" }
            previous = offset
        }

        val nfc = Nfc.of(word)
        if (nfc == null) {
            this.word = hyphenationKey(word)
            this.offsets = locations.copyOf()
        } else {
            this.word = hyphenationKey(nfc.text)
            this.offsets = IntArray(locations.size) { i ->
                val mapped = nfc.offsetToNormalized(locations[i])
                require(mapped > 0) { "Break inside a character in '$word' at ${locations[i]}" }
                mapped
            }
        }
    }

    /**
     * The break offsets (a copy).
     */
    val locations: IntArray get() = offsets.copyOf()

    /**
     * Internal access without copy.
     */
    internal val rawLocations: IntArray get() = offsets

    /**
     * Splits [word] into syllables.
     */
    fun hyphenate(): List<String> = split(word)

    /**
     * Splits [original] using this exception's break offsets. [original] is typically the same word with its
     * original capitalization, in any Unicode form; its NFC form must have the same length as [word].
     */
    fun split(original: String): List<String> {
        val nfc = Nfc.of(original)
        if (nfc == null) {
            require(original.length == word.length) { "'$original' does not match '$word'" }
            return splitAt(original, offsets)
        }
        require(nfc.text.length == word.length) { "'$original' does not match '$word'" }
        return splitAt(original, nfc.offsetsToOriginal(offsets))
    }

    /**
     * Rebuilds the hyphen-delimited form, e.g. `"al-le-gro"`; [parse] reads it back.
     */
    fun toRawString(): String {
        val sb = StringBuilder(word.length + offsets.size)
        var start = 0
        for (loc in offsets) {
            sb.append(word, start, loc).append('-')
            start = loc
        }
        return sb.append(word, start, word.length).toString()
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is HyphenationException) return false
        return word == other.word && offsets.contentEquals(other.offsets)
    }

    override fun hashCode(): Int = 31 * word.hashCode() + offsets.contentHashCode()

    override fun toString(): String = toRawString()

    companion object {
        /**
         * Parses a hyphen-delimited word (e.g. `"Al-le-gro"`) into an exception with a normalized [word].
         * A word without hyphens produces an exception that forbids any break.
         *
         * @throws IllegalArgumentException if the word is blank or has leading, trailing or consecutive hyphens.
         */
        @JvmStatic
        fun parse(raw: String): HyphenationException {
            val trimmed = Nfc.normalize(raw.trim())
            val word = StringBuilder(trimmed.length)
            val locations = IntArrayList(4)

            for (c in trimmed) {
                if (c == '-') {
                    require(word.length > locations.lastOr(0)) { "Invalid hyphen position in '$raw'" }
                    locations.add(word.length)
                } else {
                    word.append(c)
                }
            }

            require(word.isNotEmpty()) { "Exception word cannot be empty" }
            require(locations.lastOr(0) < word.length) { "Trailing hyphen in '$raw'" }

            return HyphenationException(word.toString(), locations.toArray())
        }
    }
}

/**
 * Normalizes a single UTF-16 unit for pattern matching: lower-case (locale-independent, length-preserving)
 * and typographic apostrophes (`’` U+2019, `ʼ` U+02BC) mapped to the ASCII `'` used by TeX patterns.
 */
internal fun normalizeChar(c: Char): Char = when (c) {
    '’', 'ʼ' -> '\''
    else -> Character.toLowerCase(c)
}

/**
 * The normalized form of [word] used to match patterns and exceptions: lower-cased one UTF-16 unit at a time and
 * with typographic apostrophes replaced by `'`. It does not change the Unicode form: [Hyphenator] normalizes words
 * to NFC before computing the key.
 *
 * Unlike [String.lowercase] this never changes the length of the string (e.g. `"İ"`) and does not depend on
 * the default locale (e.g. Turkish `"I"` → `"ı"`), so offsets computed on the key are valid on the original word.
 */
fun hyphenationKey(word: String): String {
    val chars = CharArray(word.length)
    for (i in word.indices) chars[i] = normalizeChar(word[i])
    return String(chars)
}

/**
 * Whether a break before [c] would split a character: [c] is a combining mark or the second half of a surrogate pair.
 */
internal fun isInsideCharacter(c: Char): Boolean {
    if (Character.isLowSurrogate(c)) return true
    return when (Character.getType(c).toByte()) {
        Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK -> true
        else -> false
    }
}

/**
 * Splits [word] at the given strictly increasing [offsets].
 */
internal fun splitAt(word: String, offsets: IntArray): List<String> {
    if (offsets.isEmpty()) return listOf(word)

    val tokens = ArrayList<String>(offsets.size + 1)
    var start = 0
    for (offset in offsets) {
        tokens.add(word.substring(start, offset))
        start = offset
    }
    tokens.add(word.substring(start))
    return tokens
}
