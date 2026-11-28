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
 * A minimal resizable list of primitive `Int`s, avoiding the boxing of `ArrayList<Int>`.
 *
 * **Note:** not thread-safe; meant for short-lived, thread-local accumulation.
 *
 * @param capacity The initial capacity of the backing array.
 * @author Mattia Marelli
 */
internal class IntArrayList(capacity: Int = DEFAULT_INITIAL_CAPACITY) {

    private var values = IntArray(capacity)

    /**
     * The number of elements currently stored.
     */
    var size = 0
        private set

    /**
     * Appends [i] to the end of the list (amortized $O(1)$).
     */
    fun add(i: Int) {
        if (size == values.size) {
            values = values.copyOf(maxOf(DEFAULT_INITIAL_CAPACITY, size * 2))
        }
        values[size++] = i
    }

    /**
     * The last element, or [default] if the list is empty.
     */
    fun lastOr(default: Int): Int = if (size == 0) default else values[size - 1]

    /**
     * Returns a trimmed copy of the elements.
     */
    fun toArray(): IntArray = values.copyOf(size)

    companion object {
        const val DEFAULT_INITIAL_CAPACITY = 8
    }
}
