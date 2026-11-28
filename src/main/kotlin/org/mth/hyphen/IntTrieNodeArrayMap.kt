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

import org.mth.hyphen.IntTrieNodeArrayMap.Companion.DEFAULT_INITIAL_CAPACITY
import java.io.Serializable
import java.util.*

/**
 * An optimized primitive map associating integer Unicode codepoints with [TrieNode] references.
 *
 * This implementation completely eliminates primitive autoboxing overhead by maintaining
 * parallel arrays for keys and values. It leverages binary search to guarantee $O(\log N)$
 * lookup performance while keeping a highly compact memory layout suitable for large dictionary tries.
 *
 * **Note:** While lookups are exceptionally fast, mutations ([put]) require element shifting
 * and execute in $O(N)$ time.
 *
 * @param capacity The initial backing array capacity. Defaults to [DEFAULT_INITIAL_CAPACITY].
 * @author Mattia Marelli
 */
class IntTrieNodeArrayMap @JvmOverloads constructor(capacity: Int = DEFAULT_INITIAL_CAPACITY) : Serializable {

    /**
     * Sorted array containing primitive integer keys (Unicode codepoints).
     */
    private var keys = IntArray(capacity)

    /**
     * Array backing references to target [TrieNode] child instances aligned with the keys array indexes.
     */
    private var values = arrayOfNulls<TrieNode>(capacity)

    /**
     * The number of active mappings currently contained within this map structure.
     */
    var size = 0
        private set

    /**
     * Looks up a [TrieNode] associated with the given primitive integer codepoint key.
     *
     * @param key The primitive integer codepoint representing a character transition.
     * @return The matching [TrieNode] child reference, or `null` if the key is not present.
     */
    fun get(key: Int): TrieNode? {
        val idx = Arrays.binarySearch(keys, 0, size, key)
        return if (idx >= 0) values[idx] else null
    }

    /**
     * Associates the specified [TrieNode] with the given codepoint key.
     *
     * Maintains strict sequential sorting order across internal primitive structures to preserve
     * binary search capabilities for subsequent operations. If the mapping already exists,
     * the value is overwritten inline.
     *
     * @param key The primitive integer key to map.
     * @param node The [TrieNode] instance to attach to this character route.
     * @return The previous [TrieNode] value mapped to this key, or `null` if the key is newly bound.
     */
    fun put(key: Int, node: TrieNode?): TrieNode? {
        val idx = Arrays.binarySearch(keys, 0, size, key)

        // Case 1: Key already exists, perform inplace overwrite
        if (idx >= 0) {
            val oldValue = values[idx]
            values[idx] = node
            return oldValue
        }

        // Case 2: Inverted insertion index pointing to the right structural sorting slot
        val insertionPoint = -(idx + 1)

        // Expand structures simultaneously if size capacity limits are encountered
        if (size == keys.size) {
            val newCapacity = if (size == 0) DEFAULT_INITIAL_CAPACITY else size * 2

            keys = keys.copyOf(newCapacity)
            values = values.copyOf(newCapacity)
        }

        // Shift existing tail data elements to make room for sorted insertion
        if (insertionPoint < size) {
            System.arraycopy(keys, insertionPoint, keys, insertionPoint + 1, size - insertionPoint)
            System.arraycopy(values, insertionPoint, values, insertionPoint + 1, size - insertionPoint)
        }

        keys[insertionPoint] = key
        values[insertionPoint] = node
        size++

        return null
    }

    companion object {
        /**
         * The default initial memory allocation threshold for backing array instances.
         */
        const val DEFAULT_INITIAL_CAPACITY: Int = 16
    }
}