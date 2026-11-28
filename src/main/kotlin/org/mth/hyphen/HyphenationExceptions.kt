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
 * A source of hyphenation exceptions supplied by the caller, e.g. words added by the user of an editor.
 *
 * Injected exceptions take priority over the exceptions of the pattern file, which take priority over the patterns.
 * They are looked up on every call and never cached by [Hyphenator], so changes are visible immediately.
 *
 * Implementations are called concurrently if the [Hyphenator] is shared between threads, and on every word:
 * they must be thread-safe and fast (a hash lookup).
 *
 * @author Mattia Marelli
 */
fun interface HyphenationExceptions {

    /**
     * Returns the exception for [key], or `null`.
     *
     * @param key The normalized word: in Unicode NFC, then lower-cased with [hyphenationKey]. Implementations should
     * store their words normalized in the same way, which [HyphenationException] already does.
     */
    fun find(key: String): HyphenationException?

    companion object {
        /**
         * No exceptions.
         */
        @JvmField
        val NONE: HyphenationExceptions = HyphenationExceptions { null }
    }
}

/**
 * A thread-safe, mutable, in-memory set of exceptions, one entry per word.
 *
 * Persistence is left to the caller: [toRawStrings] and [addAll] convert to and from the hyphen-delimited form
 * (`"al-le-gro"`), which can be stored in any format.
 *
 * ```kotlin
 * val exceptions = InMemoryExceptions()
 * exceptions.add("Pa-le-stri-na")
 * val hyphenator = Hyphenator.builder(data).exceptions(exceptions).build()
 * ```
 *
 * @author Mattia Marelli
 */
class InMemoryExceptions : HyphenationExceptions {

    private val map = ConcurrentHashMap<String, HyphenationException>()

    override fun find(key: String): HyphenationException? = map[key]

    /**
     * Adds or replaces the exception for its word.
     *
     * @return `true` if the stored exceptions changed.
     */
    fun add(exception: HyphenationException): Boolean = map.put(exception.word, exception) != exception

    /**
     * Parses and adds or replaces a hyphen-delimited word (e.g. `"uni-ver-si-ty"`). A word without hyphens
     * forbids any break in that word.
     *
     * @return `true` if the stored exceptions changed.
     * @throws IllegalArgumentException if [raw] is not a valid exception (see [HyphenationException.parse]).
     */
    fun add(raw: String): Boolean = add(HyphenationException.parse(raw))

    /**
     * Parses and adds several hyphen-delimited words. The input is validated first: if any entry is invalid,
     * nothing is added.
     *
     * @throws IllegalArgumentException if an entry is not a valid exception.
     */
    fun addAll(raw: Iterable<String>) {
        val parsed = raw.map { HyphenationException.parse(it) }
        parsed.forEach { map[it.word] = it }
    }

    /**
     * Removes the exception for [word] (case-insensitive, any Unicode form; hyphens are ignored).
     *
     * @return `true` if an exception was removed.
     */
    fun remove(word: String): Boolean = map.remove(keyOf(word)) != null

    /**
     * Whether an exception exists for [word] (case-insensitive, any Unicode form; hyphens are ignored).
     */
    operator fun contains(word: String): Boolean = map.containsKey(keyOf(word))

    private fun keyOf(word: String) = hyphenationKey(Nfc.normalize(word.replace("-", "")))

    /**
     * Removes all exceptions.
     */
    fun clear() = map.clear()

    /**
     * Number of exceptions.
     */
    val size: Int get() = map.size

    /**
     * A snapshot of the exceptions, sorted by word.
     */
    fun toList(): List<HyphenationException> = map.values.sortedBy { it.word }

    /**
     * A snapshot in hyphen-delimited form (e.g. `"al-le-gro"`), sorted by word, suitable for persistence.
     */
    fun toRawStrings(): List<String> = toList().map { it.toRawString() }
}
