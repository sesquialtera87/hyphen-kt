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

import java.util.concurrent.ConcurrentHashMap

/**
 * Hyphenates single words with the Liang algorithm used by TeX.
 *
 * Break points are taken, in order of priority, from:
 * 1. the injected [exceptions] (see [HyphenationExceptions]);
 * 2. the exceptions of the pattern file ([HyphenationData.exceptions]);
 * 3. the patterns.
 *
 * Words are normalized to Unicode NFC before matching, so text in decomposed form (a letter followed by a combining
 * accent) is hyphenated like its precomposed equivalent; offsets always refer to the word as it was passed.
 *
 * Instances are immutable (apart from an internal result cache) and thread-safe: create one per language and
 * configuration and share it. Creating several instances on the same [HyphenationData] is cheap, because the
 * pattern trie is built once and shared.
 *
 * ```kotlin
 * val hyphenator = Hyphenator.builder(PatternLoader.loadTex(Path.of("hyph-it.tex")))
 *     .exceptions(myExceptions)
 *     .build()
 * hyphenator.hyphenate("allegro")   // [al, le, gro]
 * ```
 *
 * For running text, see [TextHyphenator].
 *
 * @author Mattia Marelli
 */
class Hyphenator private constructor(
    /**
     * The patterns and minima in use (already adjusted with [Builder.minima]).
     */
    val data: HyphenationData,
    /**
     * The injected exceptions.
     */
    val exceptions: HyphenationExceptions,
    cacheSize: Int,
) {
    private val trie: TrieNode = data.trie.value
    private val leftMin = data.leftMin
    private val rightMin = data.rightMin

    private val cacheSize = cacheSize
    private val cache: ConcurrentHashMap<String, IntArray>? = if (cacheSize > 0) ConcurrentHashMap() else null

    /**
     * Segments [word] into syllables.
     *
     * @param word A single word, without surrounding punctuation or spaces.
     * @return The syllables, preserving the original capitalization; an empty list for an empty word.
     */
    fun hyphenate(word: String): List<String> {
        if (word.isEmpty()) return emptyList()
        return splitAt(word, points(word))
    }

    /**
     * Returns [word] with [hyphenationSign] inserted at every break point, e.g. `"al-le-gro"` with `"-"`.
     *
     * @param word A single word, without surrounding punctuation or spaces (for running text use [TextHyphenator]).
     */
    fun hyphenate(word: String, hyphenationSign: String): String {
        val points = points(word)
        if (points.isEmpty()) return word

        val sb = StringBuilder(word.length + points.size * hyphenationSign.length)
        var start = 0
        for (p in points) {
            sb.append(word, start, p).append(hyphenationSign)
            start = p
        }
        return sb.append(word, start, word.length).toString()
    }

    /**
     * Computes the offsets in [word] where a break is allowed, without allocating the syllable strings.
     *
     * For example, for `"allegro"` in Italian the result is `[2, 4]` (`al-le-gro`).
     *
     * @return Strictly increasing offsets in `1 until word.length`; an empty array if no break is allowed.
     */
    fun hyphenationPoints(word: String): IntArray {
        if (word.isEmpty()) return EMPTY
        // The internal arrays are shared (cache, exceptions): never expose them
        return points(word).copyOf()
    }

    /**
     * Returns a possibly shared array: callers must not modify it.
     *
     * Words not in NFC (e.g. `e` + combining accent instead of `è`) are normalized first, and the resulting
     * offsets are mapped back to the original word.
     */
    internal fun points(word: String): IntArray {
        if (word.isEmpty()) return EMPTY
        val nfc = Nfc.of(word) ?: return normalizedPoints(word)
        val points = normalizedPoints(nfc.text)
        return if (points.isEmpty()) points else nfc.offsetsToOriginal(points)
    }

    /**
     * [points] for a word in NFC.
     */
    private fun normalizedPoints(word: String): IntArray {
        val len = word.length

        // Normalize once, already wrapped in the boundary markers used by the patterns
        val chars = CharArray(len + 2)
        chars[0] = HyphenationData.BOUNDARY
        chars[len + 1] = HyphenationData.BOUNDARY
        for (i in 0 until len) chars[i + 1] = normalizeChar(word[i])
        val key = String(chars, 1, len) // same as hyphenationKey(word)

        // 1-2. Exceptions: injected first, then the pattern file
        val exception = exceptions.find(key) ?: data.getException(key)
        if (exception != null) return exception.rawLocations

        // Too short to be broken anyway
        if (len < leftMin + rightMin) return EMPTY

        // 3. Patterns
        val cache = cache ?: return computePoints(chars)
        cache[key]?.let { return it }

        val computed = computePoints(chars)
        // Cleared when full: cheaper than an LRU, lock-free, and effective on real text where few words dominate
        if (cache.size >= cacheSize) cache.clear()
        cache[key] = computed
        return computed
    }

    /**
     * Standard Liang algorithm on the normalized word wrapped in boundary markers.
     */
    private fun computePoints(chars: CharArray): IntArray {
        val n = chars.size

        // points[i] = value of the gap before chars[i]; +1 so that a pattern ending at the last char is safe
        val points = IntArray(n + 1)

        for (i in 0 until n) {
            var node: TrieNode = trie

            for (j in i until n) {
                node = node.children.get(chars[j].code) ?: break

                val nodePoints = node.points
                for (k in nodePoints.indices) {
                    val p = nodePoints[k].toInt()
                    if (p > points[i + k]) points[i + k] = p
                }
            }
        }

        // The gap before chars[i] is word offset i - 1. A break is allowed by an odd value, but never inside
        // a character: before a combining mark or between the two halves of a surrogate pair.
        val from = leftMin + 1
        val to = n - 1 - rightMin

        var count = 0
        for (i in from..to) if (points[i] and 1 == 1 && !isInsideCharacter(chars[i])) count++
        if (count == 0) return EMPTY

        val result = IntArray(count)
        var r = 0
        for (i in from..to) if (points[i] and 1 == 1 && !isInsideCharacter(chars[i])) result[r++] = i - 1
        return result
    }

    override fun toString() = "Hyphenator(leftMin=$leftMin, rightMin=$rightMin, patterns=${data.patternCount})"

    /**
     * Configures a [Hyphenator].
     */
    class Builder internal constructor(private val data: HyphenationData) {
        private var leftMin = data.leftMin
        private var rightMin = data.rightMin
        private var exceptions = HyphenationExceptions.NONE
        private var cacheSize = DEFAULT_CACHE_SIZE

        /**
         * Overrides the minima of the pattern file, e.g. `minima(1, 1)` to split every syllable of sung lyrics.
         *
         * @throws IllegalArgumentException if a value is < 1.
         */
        fun minima(leftMin: Int, rightMin: Int) = apply {
            require(leftMin >= 1 && rightMin >= 1) { "Minima must be >= 1 (left=$leftMin, right=$rightMin)" }
            this.leftMin = leftMin
            this.rightMin = rightMin
        }

        /**
         * Exceptions supplied by the caller, consulted before those of the pattern file.
         */
        fun exceptions(exceptions: HyphenationExceptions) = apply { this.exceptions = exceptions }

        /**
         * Maximum number of cached pattern results (default 4096); `0` disables the cache.
         */
        fun cacheSize(size: Int) = apply {
            require(size >= 0) { "Cache size must be >= 0" }
            this.cacheSize = size
        }

        fun build(): Hyphenator = Hyphenator(data.withMinima(leftMin, rightMin), exceptions, cacheSize)
    }

    companion object {
        private val EMPTY = IntArray(0)

        /**
         * Default maximum number of cached pattern results.
         */
        const val DEFAULT_CACHE_SIZE = 4096

        /**
         * Starts configuring a hyphenator for [data].
         */
        @JvmStatic
        fun builder(data: HyphenationData) = Builder(data)

        /**
         * A hyphenator with the minima of [data], no injected exceptions and the default cache.
         */
        @JvmStatic
        fun of(data: HyphenationData): Hyphenator = Builder(data).build()
    }
}
