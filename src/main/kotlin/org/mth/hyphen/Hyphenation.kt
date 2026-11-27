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
import com.eclipsesource.json.JsonArray
import com.eclipsesource.json.JsonObject
import com.eclipsesource.json.WriterConfig
import org.tinylog.Logger
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.*

/**
 * A hyphenation language: an identifier plus its immutable [HyphenationData].
 *
 * Implementations may load [data] lazily (as [HyphenationPattern] does), but must always return the same
 * instance once loaded.
 *
 * @author Mattia Marelli
 */
interface HyphenationLanguage {
    /**
     * The language identifier (e.g. `"IT"`, `"EN_US"`, `"DE"`). It is also the key of the runtime user exceptions
     * in [UserExceptionManager].
     */
    val code: String

    /**
     * Minima, patterns and static exceptions of this language.
     *
     * @throws IllegalStateException if the data cannot be loaded.
     */
    val data: HyphenationData

    /**
     * Returns a language with the same [code], patterns and exceptions but different minima, e.g. `withMinima(1, 1)`
     * to split every syllable of sung lyrics. The patterns are shared, not copied, and user exceptions still apply
     * because the code is the same.
     */
    fun withMinima(leftMin: Int, rightMin: Int): HyphenationLanguage {
        val base = data
        if (base.leftMin == leftMin && base.rightMin == rightMin) return this
        return DerivedLanguage(code, base.withMinima(leftMin, rightMin))
    }
}

/**
 * A [HyphenationLanguage] backed by already available data, e.g. built at runtime.
 */
data class SimpleHyphenationLanguage(override val code: String, override val data: HyphenationData) : HyphenationLanguage

private class DerivedLanguage(override val code: String, override val data: HyphenationData) : HyphenationLanguage {
    override fun toString() = "$code[${data.leftMin},${data.rightMin}]"
}

/**
 * Immutable hyphenation rules of a language.
 *
 * Patterns are stored grouped by length and concatenated (`3 → "a1bc2d..."`), which is far more compact than one
 * `String` per pattern. Exceptions are normalized (lower-case, see [hyphenationKey]), de-duplicated (the last
 * occurrence wins) and sorted, so that [getException] is a binary search.
 *
 * @property leftMin Minimum number of characters before a break (≥ 1).
 * @property rightMin Minimum number of characters after a break (≥ 1).
 * @property exceptions The static exceptions, sorted by word.
 * @author Mattia Marelli
 */
class HyphenationData private constructor(
    val leftMin: Int,
    val rightMin: Int,
    internal val patternsByLength: Map<Int, String>,
    val exceptions: List<HyphenationException>,
) {
    init {
        require(leftMin >= 1 && rightMin >= 1) { "Minima must be >= 1 (left=$leftMin, right=$rightMin)" } // NON-NLS
        require(patternsByLength.isNotEmpty()) { "No hyphenation patterns" } // NON-NLS
    }

    /**
     * Number of patterns.
     */
    val patternCount: Int = patternsByLength.entries.sumOf { (length, s) -> s.length / length }

    /**
     * `true` if some pattern involves the apostrophe (e.g. Italian `2'2`, `2d'`): words with elision such as
     * `dell'anima` must then be hyphenated as a whole.
     */
    val patternsHandleApostrophe: Boolean = patternsByLength.values.any { '\'' in it }

    /**
     * The patterns, with `_` as word boundary (e.g. `"_ab3c"`), ordered by length.
     */
    fun patterns(): Sequence<String> = patternsByLength.toSortedMap().asSequence().flatMap { (length, s) ->
        (0 until s.length / length).asSequence().map { s.substring(it * length, (it + 1) * length) }
    }

    /**
     * Looks up a static exception by binary search.
     *
     * @param key The lower-cased word (see [hyphenationKey]).
     */
    fun getException(key: String): HyphenationException? {
        val index = exceptions.binarySearch { it.word.compareTo(key) }
        return if (index >= 0) exceptions[index] else null
    }

    /**
     * Same patterns and exceptions (shared), different minima.
     */
    fun withMinima(leftMin: Int, rightMin: Int) = HyphenationData(leftMin, rightMin, patternsByLength, exceptions)

    /**
     * Serializes in the JSON format read by [HyphenationPattern] resources:
     * `{"leftMin": 2, "rightMin": 2, "patterns": [...], "exceptions": [...]}`.
     */
    @JvmOverloads
    fun toJson(pretty: Boolean = false): String {
        val json = JsonObject()
        json.add("leftMin", leftMin) // NON-NLS
        json.add("rightMin", rightMin) // NON-NLS

        val patternArray = JsonArray()
        patterns().forEach { patternArray.add(it) }
        json.add("patterns", patternArray) // NON-NLS

        if (exceptions.isNotEmpty()) {
            val exceptionArray = JsonArray()
            exceptions.forEach { exceptionArray.add(it.toRawString()) }
            json.add("exceptions", exceptionArray) // NON-NLS
        }

        return if (pretty) json.toString(WriterConfig.PRETTY_PRINT) else json.toString()
    }

    override fun toString() = "HyphenationData(leftMin=$leftMin, rightMin=$rightMin, patterns=$patternCount, exceptions=${exceptions.size})"

    companion object {
        /**
         * Builds the data from patterns and exceptions.
         *
         * @param patterns Liang patterns with `_` as word boundary (TeX's `.` is also accepted and converted).
         * They are normalized like the words to hyphenate (see [hyphenationKey]).
         * @param exceptions Parsed exceptions; duplicates are resolved in favour of the last one.
         * @throws IllegalArgumentException if there are no patterns or the minima are < 1.
         */
        @JvmStatic
        @JvmOverloads
        fun of(
            leftMin: Int,
            rightMin: Int,
            patterns: Iterable<String>,
            exceptions: Iterable<HyphenationException> = emptyList(),
        ): HyphenationData {
            val grouped = HashMap<Int, StringBuilder>()
            for (pattern in patterns) {
                if (pattern.isEmpty()) continue
                val chars = CharArray(pattern.length) { i ->
                    val c = pattern[i]
                    if (c == '.') '_' else normalizeChar(c)
                }
                grouped.getOrPut(chars.size) { StringBuilder() }.append(chars)
            }

            val byWord = LinkedHashMap<String, HyphenationException>()
            for (exc in exceptions) {
                val key = hyphenationKey(exc.word)
                byWord[key] = if (key == exc.word) exc else HyphenationException(key, exc.locations)
            }

            return HyphenationData(
                leftMin,
                rightMin,
                Collections.unmodifiableMap(grouped.mapValues { it.value.toString() }),
                Collections.unmodifiableList(byWord.values.sortedBy { it.word }),
            )
        }

        /**
         * Like [of], parsing hyphen-delimited exception strings (e.g. `"ta-ble"`); invalid ones are logged and skipped.
         */
        @JvmStatic
        fun ofRaw(leftMin: Int, rightMin: Int, patterns: Iterable<String>, exceptions: Iterable<String>): HyphenationData =
            of(leftMin, rightMin, patterns, exceptions.mapNotNull { raw ->
                try {
                    HyphenationException.parse(raw)
                } catch (e: IllegalArgumentException) {
                    Logger.warn { "Skipping invalid exception: ${e.message}" } // NON-NLS
                    null
                }
            })

        /**
         * Parses the JSON format produced by [toJson]. `leftMin`/`rightMin` default to 2.
         *
         * @throws IllegalArgumentException if the JSON has no `"patterns"` array.
         */
        @JvmStatic
        fun fromJson(json: String): HyphenationData = fromJson(Json.parse(json).asObject())

        internal fun fromJson(json: JsonObject): HyphenationData {
            val patterns = requireNotNull(json.get("patterns")) { "Missing 'patterns' array" } // NON-NLS
                .asArray().map { it.asString() }
            val exceptions = json.get("exceptions")?.asArray()?.map { it.asString() } ?: emptyList() // NON-NLS

            return ofRaw(json.getInt("leftMin", 2), json.getInt("rightMin", 2), patterns, exceptions) // NON-NLS
        }

        /**
         * Loads a JSON resource located relative to the `org/mth/hyphen` package.
         *
         * @throws IllegalStateException if the resource is missing or invalid.
         */
        internal fun fromResource(name: String): HyphenationData {
            val stream = HyphenationData::class.java.getResourceAsStream(name)
                ?: throw IllegalStateException("Hyphenation resource not found: $name") // NON-NLS

            return try {
                InputStreamReader(stream, StandardCharsets.UTF_8).use { fromJson(Json.parse(it).asObject()) }
            } catch (e: Exception) {
                throw IllegalStateException("Unable to load hyphenation resource $name", e) // NON-NLS
            }
        }
    }
}

/**
 * Stores a word paired with its pre-determined hyphenation break points.
 *
 * An exception with no [locations] is valid and means "never hyphenate this word" (as in TeX's `\hyphenation`).
 *
 * @property word The lower-cased, unhyphenated word.
 * @property locations Strictly increasing offsets in `1 until word.length` where a break is allowed.
 * @author Mattia Marelli
 */
data class HyphenationException(val word: String, val locations: IntArray) {

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is HyphenationException) return false
        return word == other.word && locations.contentEquals(other.locations)
    }

    override fun hashCode(): Int = 31 * word.hashCode() + locations.contentHashCode()

    override fun toString(): String = toRawString()

    /**
     * Splits [word] into syllables.
     */
    fun hyphenate(): List<String> = split(word)

    /**
     * Splits [original] using this exception's [locations]. [original] must have the same length
     * as [word]; it is typically the same word with its original capitalization.
     */
    fun split(original: String): List<String> = splitAt(original, locations)

    /**
     * Rebuilds the hyphen-delimited form, e.g. `"al-le-gro"`.
     */
    fun toRawString(): String {
        val sb = StringBuilder(word.length + locations.size)
        var start = 0
        for (loc in locations) {
            sb.append(word, start, loc).append('-')
            start = loc
        }
        return sb.append(word, start, word.length).toString()
    }

    companion object {
        /**
         * Parses a hyphen-delimited word (e.g. `"Al-le-gro"`) into an exception with a lower-cased [word].
         * A word without hyphens produces an exception that forbids any break.
         *
         * @throws IllegalArgumentException if the word is blank or has leading, trailing or consecutive hyphens.
         */
        @JvmStatic
        fun parse(raw: String): HyphenationException {
            val trimmed = raw.trim()
            val word = StringBuilder(trimmed.length)
            val locations = IntArrayList(4)

            for (c in trimmed) {
                if (c == '-') {
                    require(word.length > locations.lastOr(0)) { "Invalid hyphen position in '$raw'" } // NON-NLS
                    locations.add(word.length)
                } else {
                    word.append(normalizeChar(c))
                }
            }

            require(word.isNotEmpty()) { "Exception word cannot be empty" } // NON-NLS
            require(locations.lastOr(0) < word.length) { "Trailing hyphen in '$raw'" } // NON-NLS

            return HyphenationException(word.toString(), locations.toArray())
        }
    }
}

/**
 * Normalizes a single UTF-16 unit for pattern matching: lower-case (locale-independent, length-preserving)
 * and typographic apostrophes (`’` U+2019, `ʼ` U+02BC) mapped to the ASCII `'` used by TeX patterns.
 */
internal fun normalizeChar(c: Char): Char = when (c) {
    '’', 'ʼ' -> '\''
    else -> Character.toLowerCase(c)
}

/**
 * Lower-cases [word] one UTF-16 unit at a time (see [normalizeChar]). Unlike [String.lowercase] this never changes the
 * length of the string (e.g. `"İ"`) and does not depend on the default locale (e.g. Turkish `"I"` → `"ı"`),
 * so offsets computed on the key are valid on the original word.
 */
fun hyphenationKey(word: String): String {
    val chars = CharArray(word.length)
    for (i in word.indices) chars[i] = normalizeChar(word[i])
    return String(chars)
}

/**
 * Splits [word] at the given strictly increasing [offsets].
 */
internal fun splitAt(word: String, offsets: IntArray): List<String> {
    if (offsets.isEmpty()) return listOf(word)

    val tokens = ArrayList<String>(offsets.size + 1)
    var start = 0
    for (offset in offsets) {
        tokens.add(word.substring(start, offset))
        start = offset
    }
    tokens.add(word.substring(start))
    return tokens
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
        val dotIndex = key.indexOf('.')

        if (dotIndex > 0 && dotIndex < key.length - 1) {
            val prefix = key.substring(0, dotIndex)
            val subKey = if (removePrefix) key.substring(dotIndex + 1) else key
            result.getOrPut(prefix) { mutableMapOf() }[subKey] = value
        } else {
            result.getOrPut("§") { mutableMapOf() }[key] = value
        }
    }

    return result
}
