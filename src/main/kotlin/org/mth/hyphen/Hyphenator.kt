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
import java.io.Serializable
import java.util.*
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max

/**
 * Main coordinator for algorithmic text hyphenation backed by an optimized Trie tree framework.
 *
 * This component acts as a high-performance, standalone adaptation of the traditional TeX/LilyPond
 * typographic hyphenation architecture. It combines static pattern-matching transitions with
 * priority-based runtime exception lookups to evaluate legal line-breaking positions.
 *
 * @author Mattia Marelli
 */
class Hyphenator private constructor(val language: HyphenationLanguage) : Serializable {

    private val trie: TrieNode
    private val leftMin: Int = language.leftMin
    private val rightMin: Int = language.rightMin

    init {
        // Inizializza il pattern se non è ancora stato fatto (valido per gli enum standard)
        if (!language.isInitialized) {
            initializePattern(language)
        }

        val patternsMap = language.patterns
            ?: throw IllegalStateException("I pattern di sillabazione per la lingua ${language.code} non possono essere nulli")

        this.trie = createTrie(patternsMap)
    }

    /**
     * Segments a given input word into a list of syllable strings suitable for layout line-breaking.
     *
     * This evaluation first prioritizes dynamic runtime user overrides and static dictionary exceptions.
     * If no exception matches, it executes the traditional TeX competitive digit pattern scoring scheme
     * by wrapping the token in boundary markers (`'_'`) and traversing the internal [TrieNode] graph.
     *
     * @param word The targeted word token to segment.
     * @return An ordered list of segmented string tokens representing the individual syllable components.
     */
    fun hyphenate(@NonNls word: String): List<String> {
        if (word.isEmpty()) return emptyList()

        // 1. Controllo prioritario delle eccezioni (Utente + Statiche)
        val tokens = hyphenateException(word)
        if (tokens != null) {
            return tokens
        }

        // 2. Algoritmo standard TeX con i marcatori di confine '_'
        val processedWord = "_${word}_"
        val lowercase = processedWord.lowercase(Locale.getDefault())

        val wordLength = lowercase.length
        val points = IntArray(wordLength)
        val characterPoints = IntArray(wordLength) { i -> lowercase.codePointAt(i) }

        var node: TrieNode?
        var nodePoints: IntArray?

        for (i in 0 until wordLength) {
            node = this.trie

            for (j in i until wordLength) {
                node = node?.codePoint?.get(characterPoints[j])

                if (node != null) {
                    nodePoints = node.points

                    if (nodePoints != null) {
                        var k = 0
                        val nodePointsLength = nodePoints.size
                        while (k < nodePointsLength) {
                            points[i + k] = max(points[i + k], nodePoints[k])
                            k++
                        }
                    }
                } else {
                    break
                }
            }
        }

        val result = mutableListOf<String>()
        var start = 1

        for (i in 1 until wordLength - 1) {
            if (i > this.leftMin && i < (wordLength - this.rightMin) && points[i] % 2 > 0) {
                result.add(processedWord.substring(start, i))
                start = i
            }
        }

        if (start < processedWord.length - 1) {
            result.add(processedWord.substring(start, processedWord.length - 1))
        }

        return result
    }

    /**
     * Inspects both dynamic user-defined repositories and static dictionaries for hardcoded exception overrides.
     *
     * @param word The clean, unhyphenated word to query.
     * @return A list of hardcoded syllable slices if an exception rule is found; `null` otherwise.
     */
    private fun hyphenateException(word: String): List<String>? {
        // RILEVANTE: Cerca prima nelle eccezioni a runtime salvate dall'utente tramite l'UserExceptionManager
        var exception = UserExceptionManager.getExceptionsFor(language).firstOrNull { it.word == word }

        // Se non c'è un'eccezione utente, controlla se la lingua ha un'eccezione nativa nel dizionario di build
        if (exception == null && language is HyphenationPattern) {
            exception = language.getException(word)
        }

        if (exception == null) return null

        return exception.hyphenate()
    }

    companion object {
        /**
         * Dynamic cache ensuring singular, thread-safe instances per loaded language rule profile.
         */
        private val cached = ConcurrentHashMap<HyphenationLanguage, Hyphenator>()

        /**
         * Retrieves a shared, thread-safe pre-compiled [Hyphenator] instance matching the specified language.
         *
         * @param language The desired hyphenation rules configuration.
         * @return A fully initialized [Hyphenator] engine.
         */
        @JvmStatic
        fun getInstance(language: HyphenationLanguage): Hyphenator {
            return cached.computeIfAbsent(language) { Hyphenator(it) }
        }

        /**
         * Constructs a compiled prefix lookup tree structure from a raw map profile.
         *
         * @param patternObject A map tracking token length boundaries to their structural flattened contents.
         * @return The root [TrieNode] governing character sequence paths.
         */
        private fun createTrie(patternObject: Map<Int, String>): TrieNode {
            var t: TrieNode
            val tree = TrieNode()

            for (entry in patternObject.entries) {
                val key: Int = entry.key
                val value: String = entry.value
                val patterns = Array(value.length / key) { "" }

                var i = 0
                while (i + key <= value.length) {
                    patterns[i / key] = value.substring(i, i + key)
                    i += key
                }

                for (pattern in patterns) {
                    t = tree

                    for ((c, element) in pattern.withIndex()) {
                        if (Character.isDigit(element)) continue

                        val codePoint = pattern.codePointAt(c)
                        if (t.codePoint.get(codePoint) == null) {
                            t.codePoint.put(codePoint, TrieNode())
                        }
                        t = t.codePoint.get(codePoint)!!
                    }

                    val list = IntArrayList()
                    var digitStart = -1

                    for ((p, element) in pattern.withIndex()) {
                        if (Character.isDigit(element)) {
                            if (digitStart < 0) {
                                digitStart = p
                            }
                            if (p == pattern.length - 1) {
                                val number = pattern.substring(digitStart)
                                list.add(number.toInt())
                            }
                        } else if (digitStart >= 0) {
                            val number = pattern.substring(digitStart, p)
                            list.add(number.toInt())
                            digitStart = -1
                        } else {
                            list.add(0)
                        }
                    }
                    t.points = list.toArray()
                }
            }
            return tree
        }
    }
}