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
 * Each node maps character transitions via Unicode codepoints to subsequent child nodes
 * and stores primitive hyphenation point sequences evaluated during pattern matching.
 *
 * @property codePoint An optimized primitive map of child character transitions linked to subsequent [TrieNode] entries.
 * @property points A primitive integer array tracking hyphenation penalty and breaking point values.
 * @author Mattia Marelli
 */
class TrieNode {
    val codePoint: IntTrieNodeArrayMap = IntTrieNodeArrayMap()
    var points: IntArray = IntArray(0)
}