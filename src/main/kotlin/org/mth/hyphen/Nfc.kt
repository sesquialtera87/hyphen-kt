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

import java.text.Normalizer

/**
 * The NFC form of a string, with the correspondence between offsets in the original and in the normalized text.
 *
 * The original is split into clusters, each made of a character and the combining marks that follow it. Clusters
 * are normalized one by one, so their boundaries correspond exactly; offsets inside a cluster have no counterpart.
 * Since a break is never allowed inside a cluster, this is all the hyphenator needs.
 *
 * @author Mattia Marelli
 */
internal class Nfc private constructor(
    val original: String,
    /** The NFC form of [original]. */
    val text: String,
    /** For each offset in [text], the offset in [original], or -1 inside a cluster. Size `text.length + 1`. */
    private val toOriginal: IntArray,
    /** For each offset in [original], the offset in [text], or -1 inside a cluster. Size `original.length + 1`. */
    private val fromOriginal: IntArray,
) {
    /**
     * Maps strictly increasing offsets in [text] to [original]. Offsets with no counterpart, and those that would
     * fall at the ends of the original, are dropped.
     */
    fun offsetsToOriginal(offsets: IntArray): IntArray {
        val result = IntArrayList(offsets.size)
        for (offset in offsets) {
            val mapped = toOriginal[offset]
            if (mapped > 0 && mapped < original.length) result.add(mapped)
        }
        return result.toArray()
    }

    /**
     * The offset in [text] corresponding to [offset] in [original], or -1 if it falls inside a cluster.
     */
    fun offsetToNormalized(offset: Int): Int = fromOriginal[offset]

    companion object {
        private val FORM = Normalizer.Form.NFC

        /**
         * Fast check: characters below U+0300 are always in NFC and never combine with what precedes them.
         */
        fun isNormalized(s: CharSequence): Boolean {
            for (c in s) {
                if (c >= '̀') return Normalizer.isNormalized(s, FORM)
            }
            return true
        }

        /**
         * [s] in NFC.
         */
        fun normalize(s: String): String = if (isNormalized(s)) s else Normalizer.normalize(s, FORM)

        /**
         * Normalizes [s] with offset maps. Returns `null` if [s] is already in NFC, or in the rare cases where
         * normalizing cluster by cluster differs from normalizing the whole string (e.g. conjoining Hangul jamo):
         * the original string must then be used as it is.
         */
        fun of(s: String): Nfc? {
            if (isNormalized(s)) return null

            val sb = StringBuilder(s.length)
            val toOriginal = IntArrayList(s.length + 1)
            val fromOriginal = IntArray(s.length + 1) { -1 }

            var start = 0
            while (start < s.length) {
                var end = start + Character.charCount(s.codePointAt(start))
                while (end < s.length && isMark(s.codePointAt(end))) {
                    end += Character.charCount(s.codePointAt(end))
                }

                val cluster = Normalizer.normalize(s.subSequence(start, end), FORM)
                fromOriginal[start] = sb.length
                toOriginal.add(start)
                repeat(cluster.length - 1) { toOriginal.add(-1) }
                sb.append(cluster)
                start = end
            }
            fromOriginal[s.length] = sb.length
            toOriginal.add(s.length)

            val text = sb.toString()
            if (text != Normalizer.normalize(s, FORM)) return null

            return Nfc(s, text, toOriginal.toArray(), fromOriginal)
        }

        private fun isMark(codePoint: Int): Boolean = when (Character.getType(codePoint).toByte()) {
            Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK -> true
            else -> false
        }
    }
}
