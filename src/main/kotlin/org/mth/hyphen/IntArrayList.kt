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

import org.mth.hyphen.IntArrayList.Companion.DEFAULT_INITIAL_CAPACITY


/**
 * A highly optimized, resizable array implementation specialized for primitive `Int` elements.
 *
 * This internal collection bypasses the standard object allocation and autoboxing overhead
 * typically introduced by Java's `ArrayList<Integer>`. It is designed specifically for low-level,
 * performance-critical tasks within the hyphenation engine, such as accumulating state points
 * during Trie generation.
 *
 * **Note:** This class is completely non-thread-safe and should be constrained to single-thread
 * local construction phases.
 *
 * @param capacity The initial capacity allocation of the backing primitive array. Defaults to [DEFAULT_INITIAL_CAPACITY].
 * @author Mattia Marelli
 */
internal class IntArrayList(capacity: Int = DEFAULT_INITIAL_CAPACITY) {

    /**
     * The internal backing array containing the raw primitive integer data elements.
     */
    private var values: IntArray

    /**
     * The structural number of valid elements currently stored within the list.
     */
    private var size = 0

    init {
        values = IntArray(capacity)
    }

    /**
     * Appends the specified integer to the end of this list structure.
     * * If the current backing array capacity is saturated, the list automatically triggers
     * a growth strategy, doubling its internal storage size to accommodate subsequent elements
     * in amortized $O(1)$ time complexity.
     *
     * @param i The primitive integer value to append.
     */
    fun add(i: Int) {
        if (size == values.size) {
            val newValues = IntArray(if (size == 0) DEFAULT_INITIAL_CAPACITY else size * 2)
            System.arraycopy(values, 0, newValues, 0, size)
            values = newValues
        }
        values[size] = i
        size++
    }

    /**
     * Converts the current dynamic list into a precisely trimmed, fixed-size primitive [IntArray].
     *
     * This operation copies only the active range of elements (`0 until size`), making the returned
     * array completely independent of subsequent mutations on this helper class.
     *
     * @return A newly allocated primitive integer array containing all valid elements in sequence.
     */
    fun toArray(): IntArray = values.copyOf(size)

    companion object {
        /**
         * The default baseline allocation size used when no custom capacity is explicitly provided.
         */
        const val DEFAULT_INITIAL_CAPACITY = 16
    }
}