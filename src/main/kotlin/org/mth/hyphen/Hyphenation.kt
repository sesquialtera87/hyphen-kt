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

import com.eclipsesource.json.Json
import org.tinylog.Logger
import java.io.IOException
import java.io.InputStreamReader
import java.util.*

/**
 * Represents a generic hyphenation language profile, which can either be statically
 * compiled or dynamically generated at runtime.
 *
 * @author Mattia Marelli
 */
interface HyphenationLanguage {
    /**
     * The unique language code identifier (e.g., `"DE"`, `"FR"`, `"IT-custom"`).
     */
    val code: String

    /**
     * The minimum number of characters that must remain at the end of a line before a break.
     */
    var leftMin: Int

    /**
     * The minimum number of characters that must be carried over to the next line after a break.
     */
    var rightMin: Int

    /**
     * A structural mapping of token lengths to their concatenated flattened TeX rules.
     * `null` if the profile has not yet been initialized.
     */
    var patterns: Map<Int, String>?

    /**
     * A list of language-specific custom typographic exception rules.
     */
    var exceptions: List<HyphenationException>

    /**
     * Indicates whether this profile's rules have been parsed and loaded into memory.
     */
    val isInitialized: Boolean
}

/**
 * Stores a word paired with its pre-determined binary hyphenation break points.
 *
 * @property word The clean, unhyphenated text string belonging to the exception list.
 * @property locations An array of byte offsets indicating the structural insertion points for hyphens.
 * @author Mattia Marelli
 */
data class HyphenationException(val word: String, val locations: ByteArray) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as HyphenationException

        if (word != other.word) return false
        if (!locations.contentEquals(other.locations)) return false

        return true
    }

    override fun hashCode(): Int {
        var result = word.hashCode()
        result = 31 * result + locations.contentHashCode()
        return result
    }

    /**
     * Slices the underlying [word] into individual syllable tokens based on the hardcoded
     * character cutting markers tracked within [locations].
     *
     * This method evaluates three structural layout branches to maximize performance:
     * 1. If no locations are defined, the word is treated as indivisible and returned as a single-element list.
     * 2. If exactly one break point exists, a high-performance twin substring slice is performed.
     * 3. For multiple split points, a continuous range-based loop reconstructs the sequential syllable segments.
     *
     * @return An ordered list of string slices representing the segmented components of the word.
     */
    fun hyphenate(): List<String> {
        if (locations.isEmpty()) {
            return listOf(word)
        } else if (locations.size == 1) {
            return listOf(
                word.substring(0, locations[0].toInt()),
                word.substring(locations[0].toInt())
            )
        }

        val tokens = ArrayList<String>(locations.size + 1)
        tokens.add(word.substring(0, locations[0].toInt()))

        for (i in 0 until locations.size - 1) {
            tokens.add(word.substring(locations[i].toInt(), locations[i + 1].toInt()))
        }

        tokens.add(word.substring(locations[locations.size - 1].toInt()))

        return tokens
    }
}

/**
 * An internal Java-interoperable record container tracking a collection of exception models
 * along with their filesystem metadata timestamp.
 *
 * @property exceptions The list of grouped [HyphenationException] entries.
 * @property lastModified The epoch millisecond timestamp indicating when the underlying file was last modified.
 */
@JvmRecord
internal data class HyphenationExceptions(val exceptions: List<HyphenationException>, val lastModified: Long)

/**
 * Reads and bootstraps the pattern and exception definitions from a matching JSON asset file.
 *
 * The asset must be named `XXX.json` where `XXX` represents the language code normalized
 * to use dashes instead of underscores (e.g., `en-US.json`). The target JSON file must contain a
 * mandatory `"patterns"` string array property, and can optionally define an `"exceptions"` string array.
 *
 * @param pattern The targeted [HyphenationLanguage] container instance to initialize.
 */
@Suppress("HardCodedStringLiteral")
internal fun initializePattern(pattern: HyphenationLanguage) {
    if (pattern !is HyphenationPattern) return

    val patternJSON: String = "%s.json".format(pattern.name.replace('_', '-'))
    val patternMap = mutableMapOf<Int, StringBuilder>()

    try {
        HyphenationPattern::class.java.getResourceAsStream(patternJSON).use { inputStream ->
            val reader = InputStreamReader(inputStream!!)
            val json = Json.parse(reader).asObject()

            json.get("patterns").asArray()
                .map { it.asString() }
                .forEach { token ->
                    patternMap.computeIfAbsent(token.length) { StringBuilder() }.append(token)
                }

            pattern.run {
                leftMin = json.getInt("leftMin", 2)
                rightMin = json.getInt("rightMin", 2)
                patterns = patternMap.mapValues { it.value.toString() }
            }

            if (json.contains("exceptions")) {
                val exceptions = mutableListOf<HyphenationException>()
                val tempBuffer = ByteArray(16)

                json.get("exceptions").asArray()
                    .map { it.asString() }
                    .forEach { word ->
                        var locIdx = 0
                        var charIdx = 0

                        while (charIdx < word.length) {
                            if (word[charIdx] == '-') {
                                tempBuffer[locIdx++] = (charIdx - locIdx + 1).toByte()
                            }
                            charIdx++
                        }

                        val exactLocations = tempBuffer.copyOf(locIdx)

                        exceptions.add(
                            HyphenationException(
                                word.replace("-", ""),
                                exactLocations
                            )
                        )
                    }

                // Le eccezioni sono mantenute in ordine ascendente
                exceptions.sortBy { it.word }
                pattern.exceptions = exceptions
            }
        }
    } catch (exc: IOException) {
        Logger.error(exc)
    }
}

/**
 * Groups properties into hierarchical sub-maps based on their first period-delimited segment
 * without requiring any prior knowledge of prefixes.
 *
 * For example, a key named `"IT.0"` is split into a group map under `"IT"` containing the child key `"0"`.
 * Any keys lacking a valid period delimiter or ending with a trailing period are funneled into a fallback
 * section keyed by `"§"`.
 *
 * @param removePrefix If `true`, truncates the resolved prefix segment from the inner child map keys.
 * Defaults to `true`.
 * @return A mapped structure where the root keys represent dynamic prefixes (e.g., `"IT"`, `"DE"`)
 * and values represent sub-maps containing their associated property entries.
 */
fun Properties.groupByFirstSegment(removePrefix: Boolean = true): Map<String, Map<String, String>> {
    val result = mutableMapOf<String, MutableMap<String, String>>()

    for (key in this.stringPropertyNames()) {
        val value = this.getProperty(key)

        // Trova la posizione del primo punto
        val dotIndex = key.indexOf('.')

        if (dotIndex > 0 && dotIndex < key.length - 1) {
            // Estrae il primo segmento (es. "IT" da "IT.eccezioni.parola")
            val prefix = key.substring(0, dotIndex)

            // Determina la nuova chiave da inserire nella sottomappa
            val subKey = if (removePrefix) key.substring(dotIndex + 1) else key

            // Recupera o crea la sottomappa per questo prefisso
            val subMap = result.computeIfAbsent(prefix) { mutableMapOf() }
            subMap[subKey] = value
        } else {
            // Caso limite: la chiave non contiene punti o finisce con un punto.
            // Possiamo decidere di metterla in una sezione "root" o ignorarla.
            val subMap = result.computeIfAbsent("§") { mutableMapOf() }
            subMap[key] = value
        }
    }

    return result
}