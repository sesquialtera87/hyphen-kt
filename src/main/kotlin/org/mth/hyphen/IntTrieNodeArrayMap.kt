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
 * An optimized primitive map associating integer keys (UTF-16 char codes) with [TrieNode] references.
 *
 * Keys and values are kept in parallel sorted arrays, so lookups are a binary search in $O(\log N)$
 * without any boxing. Most trie nodes are leaves, so the backing arrays are allocated lazily
 * (initial capacity `0`) and grow geometrically starting from 2 slots.
 *
 * **Note:** mutations ([put], [getOrPut]) shift elements and run in $O(N)$; they are only used
 * while building the trie.
 *
 * @param capacity The initial backing array capacity. Defaults to `0` (no allocation until the first insertion).
 * @author Mattia Marelli
 */
class IntTrieNodeArrayMap @JvmOverloads constructor(capacity: Int = 0) {

    private var keys = if (capacity == 0) EMPTY_KEYS else IntArray(capacity)
    private var values: Array<TrieNode?> = if (capacity == 0) EMPTY_VALUES else arrayOfNulls(capacity)

    /**
     * The number of active mappings currently contained within this map structure.
     */
    var size = 0
        private set

    /**
     * Looks up the [TrieNode] associated with [key].
     *
     * @return The matching child, or `null` if the key is not present.
     */
    fun get(key: Int): TrieNode? {
        if (size == 0) return null
        val idx = Arrays.binarySearch(keys, 0, size, key)
        return if (idx >= 0) values[idx] else null
    }

    /**
     * Associates [node] with [key], overwriting any previous mapping.
     *
     * @return The previous value mapped to [key], or `null` if the key is newly bound.
     */
    fun put(key: Int, node: TrieNode?): TrieNode? {
        val idx = Arrays.binarySearch(keys, 0, size, key)

        if (idx >= 0) {
            val oldValue = values[idx]
            values[idx] = node
            return oldValue
        }

        insertAt(-(idx + 1), key, node)
        return null
    }

    /**
     * Returns the child mapped to [key], creating and inserting a new [TrieNode] if absent.
     * Performs a single binary search.
     */
    fun getOrPut(key: Int): TrieNode {
        val idx = Arrays.binarySearch(keys, 0, size, key)
        if (idx >= 0) return values[idx]!!

        val node = TrieNode()
        insertAt(-(idx + 1), key, node)
        return node
    }

    private fun insertAt(insertionPoint: Int, key: Int, node: TrieNode?) {
        if (size == keys.size) {
            val newCapacity = maxOf(2, size * 2)
            keys = keys.copyOf(newCapacity)
            values = values.copyOf(newCapacity)
        }

        if (insertionPoint < size) {
            System.arraycopy(keys, insertionPoint, keys, insertionPoint + 1, size - insertionPoint)
            System.arraycopy(values, insertionPoint, values, insertionPoint + 1, size - insertionPoint)
        }

        keys[insertionPoint] = key
        values[insertionPoint] = node
        size++
    }

    /**
     * Shrinks the backing arrays to the exact number of mappings. Useful once the trie is complete.
     */
    fun trimToSize() {
        if (size == keys.size) return
        if (size == 0) {
            keys = EMPTY_KEYS
            values = EMPTY_VALUES
        } else {
            keys = keys.copyOf(size)
            values = values.copyOf(size)
        }
    }

    /**
     * Applies [action] to every child node.
     */
    internal inline fun forEachValue(action: (TrieNode) -> Unit) {
        for (i in 0 until size) values[i]?.let(action)
    }

    private companion object {
        val EMPTY_KEYS = IntArray(0)
        val EMPTY_VALUES = arrayOfNulls<TrieNode>(0)
    }
}
