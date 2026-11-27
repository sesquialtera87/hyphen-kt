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
 * Represents a single node within the prefix lookup Trie tree structure.
 *
 * @property codePoint Child transitions keyed by UTF-16 char code.
 * @property points TeX inter-letter values (0–9) of the pattern ending at this node; `points[k]` is the
 * value *before* the k-th letter of the pattern. Empty if no pattern ends here.
 * @author Mattia Marelli
 */
class TrieNode {
    val codePoint: IntTrieNodeArrayMap = IntTrieNodeArrayMap()
    var points: ByteArray = NO_POINTS

    internal companion object {
        val NO_POINTS = ByteArray(0)
    }
}
