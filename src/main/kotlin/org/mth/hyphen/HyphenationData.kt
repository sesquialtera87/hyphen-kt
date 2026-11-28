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

import java.util.*

/**
 * Immutable hyphenation rules of a language: minima, Liang patterns and the exceptions of TeX's `\hyphenation`.
 *
 * Instances are usually obtained from [PatternLoader]; [of] builds them from arbitrary patterns.
 *
 * Patterns are stored grouped by length and concatenated (`3 → "a1bc2d..."`), which is far more compact than one
 * `String` per pattern. Exceptions are normalized (see [hyphenationKey]), de-duplicated (the last occurrence wins)
 * and sorted, so that [getException] is a binary search.
 *
 * @property leftMin Minimum number of characters before a break (≥ 1).
 * @property rightMin Minimum number of characters after a break (≥ 1).
 * @property exceptions The exceptions of the pattern file, sorted by word.
 * @author Mattia Marelli
 */
class HyphenationData private constructor(
    val leftMin: Int,
    val rightMin: Int,
    internal val patternsByLength: Map<Int, String>,
    val exceptions: List<HyphenationException>,
    trie: Lazy<TrieNode>?,
) {
    init {
        require(leftMin >= 1 && rightMin >= 1) { "Minima must be >= 1 (left=$leftMin, right=$rightMin)" }
        require(patternsByLength.isNotEmpty()) { "No hyphenation patterns" }
    }

    /**
     * The pattern trie, built on first use and shared with every [withMinima] variant.
     */
    internal val trie: Lazy<TrieNode> = trie ?: lazy { TrieNode.build(patternsByLength) }

    /**
     * Number of patterns.
     */
    val patternCount: Int = patternsByLength.entries.sumOf { (length, s) -> s.length / length }

    /**
     * `true` if some pattern involves the apostrophe (e.g. Italian `2'2`, `2d'`): words with elision such as
     * `dell'anima` must then be hyphenated as a whole.
     */
    val patternsHandleApostrophe: Boolean = patternsByLength.values.any { '\'' in it }

    /**
     * The patterns, with `_` as word boundary (e.g. `"_ab3c"`), ordered by length.
     */
    fun patterns(): Sequence<String> = patternsByLength.toSortedMap().asSequence().flatMap { (length, s) ->
        (0 until s.length / length).asSequence().map { s.substring(it * length, (it + 1) * length) }
    }

    /**
     * Looks up an exception of the pattern file by binary search.
     *
     * @param key The normalized word (see [hyphenationKey]).
     */
    fun getException(key: String): HyphenationException? {
        val index = exceptions.binarySearch { it.word.compareTo(key) }
        return if (index >= 0) exceptions[index] else null
    }

    /**
     * Same patterns and exceptions (shared, not copied), different minima. Returns `this` if they are unchanged.
     */
    fun withMinima(leftMin: Int, rightMin: Int): HyphenationData =
        if (leftMin == this.leftMin && rightMin == this.rightMin) this
        else HyphenationData(leftMin, rightMin, patternsByLength, exceptions, trie)

    override fun toString() =
        "HyphenationData(leftMin=$leftMin, rightMin=$rightMin, patterns=$patternCount, exceptions=${exceptions.size})"

    companion object {
        /**
         * Builds the data from patterns and exceptions.
         *
         * @param patterns Liang patterns in TeX syntax (`.` as word boundary; `_` is accepted too), e.g. `".ab3c"`.
         * They are normalized like the words to hyphenate: Unicode NFC, then [hyphenationKey].
         * Patterns that become identical after normalization are kept once.
         * @param exceptions Exceptions; duplicates are resolved in favour of the last one.
         * @throws IllegalArgumentException if there are no patterns or the minima are < 1.
         */
        @JvmStatic
        @JvmOverloads
        fun of(
            leftMin: Int,
            rightMin: Int,
            patterns: Iterable<String>,
            exceptions: Iterable<HyphenationException> = emptyList(),
        ): HyphenationData {
            val grouped = HashMap<Int, StringBuilder>()
            val seen = HashSet<String>()
            for (raw in patterns) {
                if (raw.isEmpty()) continue
                val pattern = normalizePattern(raw)
                val chars = CharArray(pattern.length) { i ->
                    val c = pattern[i]
                    if (c == '.') BOUNDARY else normalizeChar(c)
                }
                // Identical patterns after normalization (e.g. ' and ’ variants) are kept once
                if (seen.add(String(chars))) grouped.getOrPut(chars.size) { StringBuilder() }.append(chars)
            }

            val byWord = LinkedHashMap<String, HyphenationException>()
            for (exc in exceptions) {
                byWord[exc.word] = exc
            }

            return HyphenationData(
                leftMin,
                rightMin,
                Collections.unmodifiableMap(grouped.mapValues { it.value.toString() }),
                Collections.unmodifiableList(byWord.values.sortedBy { it.word }),
                null,
            )
        }

        /**
         * Brings the letters of a pattern to NFC, keeping each value in the corresponding gap. Values that fall inside
         * a character (between a letter and its combining marks) are dropped: no break is allowed there anyway.
         */
        internal fun normalizePattern(pattern: String): String {
            val letters = StringBuilder(pattern.length)
            for (c in pattern) if (c !in '0'..'9') letters.append(c)
            val nfc = Nfc.of(letters.toString()) ?: return pattern

            // gaps[k] = value before the k-th letter, -1 if absent
            val gaps = IntArray(letters.length + 1) { -1 }
            var k = 0
            for (c in pattern) if (c in '0'..'9') gaps[k] = c - '0' else k++

            val text = nfc.text
            val newGaps = IntArray(text.length + 1) { -1 }
            for (i in gaps.indices) {
                if (gaps[i] < 0) continue
                val mapped = nfc.offsetToNormalized(i)
                if (mapped >= 0) newGaps[mapped] = maxOf(newGaps[mapped], gaps[i])
            }

            val sb = StringBuilder(pattern.length)
            for (i in 0..text.length) {
                if (newGaps[i] >= 0) sb.append('0' + newGaps[i])
                if (i < text.length) sb.append(text[i])
            }
            return sb.toString()
        }

        /**
         * Word boundary marker used internally by the patterns.
         */
        internal const val BOUNDARY = '_'
    }
}
