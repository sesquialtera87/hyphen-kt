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

import org.jetbrains.annotations.NonNls
import java.util.concurrent.ConcurrentHashMap

/**
 * Main coordinator for algorithmic text hyphenation backed by an optimized Trie tree framework.
 *
 * This component is a standalone implementation of the Liang hyphenation algorithm used by TeX.
 * Runtime user exceptions ([UserExceptionManager]) take priority over the language's static exceptions,
 * which take priority over the patterns.
 *
 * Instances are immutable after construction and thread-safe.
 *
 * @author Mattia Marelli
 */
class Hyphenator private constructor(
    val language: HyphenationLanguage,
    /**
     * The data this instance was built from (snapshot of [HyphenationLanguage.data]).
     */
    val data: HyphenationData,
) {

    private val trie: TrieNode = createTrie(data.patternsByLength)
    private val leftMin: Int = data.leftMin
    private val rightMin: Int = data.rightMin

    /**
     * See [HyphenationData.patternsHandleApostrophe].
     */
    val patternsHandleApostrophe: Boolean get() = data.patternsHandleApostrophe

    /**
     * Cache of pattern results (break offsets) keyed by lower-cased word. When it exceeds [CACHE_SIZE] it is
     * simply cleared: cheaper than an LRU, lock-free, and effective on real text where few words dominate.
     * Exceptions are not cached: they can change at runtime and their lookup is already a hash map access.
     */
    private val cache = ConcurrentHashMap<String, IntArray>()

    /**
     * Segments [word] into syllables.
     *
     * @param word A single word, without surrounding punctuation or spaces.
     * @return The syllables, preserving the original capitalization; an empty list for an empty word.
     */
    fun hyphenate(@NonNls word: String): List<String> {
        if (word.isEmpty()) return emptyList()
        return splitAt(word, points(word))
    }

    /**
     * Returns [word] with [hyphenationSign] inserted at every break point, e.g. `"al-le-gro"` with `"-"`.
     *
     * @param word A single word, without surrounding punctuation or spaces (for running text use [TextHyphenator]).
     */
    fun hyphenate(@NonNls word: String, hyphenationSign: String): String {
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
    fun hyphenationPoints(@NonNls word: String): IntArray {
        if (word.isEmpty()) return EMPTY
        // The internal arrays are shared (cache, exceptions): never expose them
        return points(word).copyOf()
    }

    /**
     * Returns a possibly shared array: callers must not modify it.
     */
    private fun points(word: String): IntArray {
        val len = word.length

        // Lower-case once, already wrapped in the '_' boundary markers used by the patterns
        val chars = CharArray(len + 2)
        chars[0] = BOUNDARY
        chars[len + 1] = BOUNDARY
        for (i in 0 until len) chars[i + 1] = normalizeChar(word[i])
        val key = String(chars, 1, len) // same as hyphenationKey(word)

        // 1. Exceptions: user-defined first, then the language dictionary
        val exception = UserExceptionManager.find(language, key) ?: data.getException(key)
        if (exception != null) return exception.locations

        // Too short to be broken anyway
        if (len < leftMin + rightMin) return EMPTY

        // 2. Patterns
        cache[key]?.let { return it }

        val computed = computePoints(chars)
        if (cache.size >= CACHE_SIZE) cache.clear()
        cache[key] = computed
        return computed
    }

    /**
     * Standard Liang algorithm on the lower-cased word wrapped in `'_'` markers.
     */
    private fun computePoints(chars: CharArray): IntArray {
        val n = chars.size

        // points[i] = value of the gap before chars[i]; +1 so that a pattern ending at the last char is safe
        val points = IntArray(n + 1)

        for (i in 0 until n) {
            var node: TrieNode = trie

            for (j in i until n) {
                node = node.codePoint.get(chars[j].code) ?: break

                val nodePoints = node.points
                for (k in nodePoints.indices) {
                    val p = nodePoints[k].toInt()
                    if (p > points[i + k]) points[i + k] = p
                }
            }
        }

        // The gap before chars[i] is word offset i - 1. Offsets 0 and len are never valid, whatever the minima.
        val from = maxOf(leftMin, 1) + 1
        val to = n - 1 - maxOf(rightMin, 1)

        var count = 0
        for (i in from..to) if (points[i] and 1 == 1) count++
        if (count == 0) return EMPTY

        val result = IntArray(count)
        var r = 0
        for (i in from..to) if (points[i] and 1 == 1) result[r++] = i - 1
        return result
    }

    companion object {
        private const val BOUNDARY = '_'
        private const val CACHE_SIZE = 4096
        private val EMPTY = IntArray(0)

        private data class CacheKey(val code: String, val leftMin: Int, val rightMin: Int)

        /**
         * One shared instance per (code, minima).
         */
        private val cached = ConcurrentHashMap<CacheKey, Hyphenator>()

        /**
         * Retrieves the shared [Hyphenator] for [language], building it on first use.
         *
         * Instances are cached by code and minima, so a language and its [HyphenationLanguage.withMinima] variants
         * coexist. If the language returns a *different* [HyphenationData] than the cached instance was built from
         * (e.g. a [TexHyphenationLanguage] reloaded from disk with the same code), the instance is rebuilt.
         *
         * @throws IllegalStateException if the language data cannot be loaded.
         */
        @JvmStatic
        fun getInstance(language: HyphenationLanguage): Hyphenator {
            val data = language.data
            val key = CacheKey(language.code, data.leftMin, data.rightMin)

            cached[key]?.let { if (it.data === data) return it }
            return cached.compute(key) { _, current ->
                if (current != null && current.data === data) current else Hyphenator(language, data)
            }!!
        }

        /**
         * Drops every cached instance for the code of [language] (all minima).
         */
        @JvmStatic
        fun invalidate(language: HyphenationLanguage) {
            cached.keys.removeIf { it.code == language.code }
        }

        /**
         * Builds the trie from a map of token length → concatenated patterns.
         */
        private fun createTrie(patternObject: Map<Int, String>): TrieNode {
            val root = TrieNode()

            for ((length, value) in patternObject) {
                var start = 0

                while (start + length <= value.length) {
                    var node = root
                    // A pattern has at most `length` letters, hence at most length + 1 gaps
                    val gaps = ByteArray(length + 1)
                    var letters = 0
                    var lastGap = -1

                    for (idx in start until start + length) {
                        val c = value[idx]
                        if (c in '0'..'9') {
                            gaps[letters] = (c - '0').toByte()
                            lastGap = letters
                        } else {
                            node = node.codePoint.getOrPut(c.code)
                            letters++
                        }
                    }

                    // Trailing zeros carry no information
                    node.points = if (lastGap < 0) TrieNode.NO_POINTS else gaps.copyOf(lastGap + 1)
                    start += length
                }
            }

            trim(root)
            return root
        }

        private fun trim(node: TrieNode) {
            node.codePoint.trimToSize()
            node.codePoint.forEachValue(::trim)
        }
    }
}
