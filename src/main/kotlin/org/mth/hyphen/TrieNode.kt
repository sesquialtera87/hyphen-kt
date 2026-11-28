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
 * A node of the pattern trie.
 *
 * @property children Child transitions keyed by UTF-16 char code.
 * @property points TeX inter-letter values (0–9) of the pattern ending at this node; `points[k]` is the
 * value *before* the k-th letter of the pattern. Empty if no pattern ends here.
 * @author Mattia Marelli
 */
internal class TrieNode {
    val children: IntTrieNodeArrayMap = IntTrieNodeArrayMap()
    var points: ByteArray = NO_POINTS

    companion object {
        val NO_POINTS = ByteArray(0)

        /**
         * Builds the trie from a map of pattern length → concatenated patterns.
         */
        fun build(patternsByLength: Map<Int, String>): TrieNode {
            val root = TrieNode()

            for ((length, value) in patternsByLength) {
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
                            node = node.children.getOrPut(c.code)
                            letters++
                        }
                    }

                    // Trailing zeros carry no information
                    node.points = if (lastGap < 0) NO_POINTS else gaps.copyOf(lastGap + 1)
                    start += length
                }
            }

            trim(root)
            return root
        }

        private fun trim(node: TrieNode) {
            node.children.trimToSize()
            node.children.forEachValue(::trim)
        }
    }
}
