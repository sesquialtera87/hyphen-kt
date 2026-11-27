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
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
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
     * It is also the key under which [Hyphenator] instances are cached.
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
     * Language-specific exceptions. Words must be lower-case (see [hyphenationKey]) and the list
     * must be sorted by [HyphenationException.word] for [getException] to work.
     */
    var exceptions: List<HyphenationException>

    /**
     * Indicates whether this profile's rules have been parsed and loaded into memory.
     */
    val isInitialized: Boolean

    /**
     * Looks up a static exception by binary search.
     *
     * @param key The lower-cased word (see [hyphenationKey]).
     * @return The matching exception, or `null`.
     */
    fun getException(key: String): HyphenationException? {
        val list = exceptions
        val index = list.binarySearch { it.word.compareTo(key) }
        return if (index >= 0) list[index] else null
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
    '\u2019', '\u02BC' -> '\''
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
 * Reads and bootstraps the pattern and exception definitions from a matching JSON asset file.
 *
 * The asset is resolved relative to the `org/mth/hyphen` package and must be named after the enum
 * constant with underscores replaced by dashes (e.g. `EN-US.json` for [HyphenationPattern.EN_US]).
 * It must contain a `"patterns"` string array and may define `"leftMin"`, `"rightMin"` and an
 * `"exceptions"` string array.
 *
 * Any failure (missing asset, malformed JSON) is logged and leaves the language uninitialized.
 *
 * @param pattern The targeted [HyphenationLanguage] container instance to initialize.
 */
@Suppress("HardCodedStringLiteral")
internal fun initializePattern(pattern: HyphenationLanguage) {
    if (pattern !is HyphenationPattern) return

    val patternJSON = "%s.json".format(pattern.name.replace('_', '-'))
    val stream = HyphenationPattern::class.java.getResourceAsStream(patternJSON)

    if (stream == null) {
        Logger.error { "Hyphenation resource not found: $patternJSON" }
        return
    }

    try {
        val json = InputStreamReader(stream, StandardCharsets.UTF_8).use { Json.parse(it).asObject() }

        val patternMap = mutableMapOf<Int, StringBuilder>()
        val patternArray = checkNotNull(json.get("patterns")) { "Missing 'patterns' array in $patternJSON" }.asArray()
        for (value in patternArray) {
            val token = value.asString()
            patternMap.getOrPut(token.length) { StringBuilder() }.append(token)
        }

        val exceptions = json.get("exceptions")?.asArray()
            ?.mapNotNull { value ->
                try {
                    HyphenationException.parse(value.asString())
                } catch (e: IllegalArgumentException) {
                    Logger.warn { "Skipping invalid exception in $patternJSON: ${e.message}" }
                    null
                }
            }
            ?.distinctBy { it.word }
            ?.sortedBy { it.word }
            ?: emptyList()

        pattern.leftMin = json.getInt("leftMin", pattern.leftMin)
        pattern.rightMin = json.getInt("rightMin", pattern.rightMin)
        pattern.exceptions = exceptions
        // Assigned last: isInitialized depends on it
        pattern.patterns = patternMap.mapValues { it.value.toString() }
    } catch (e: Exception) {
        Logger.error(e, "Unable to load hyphenation resource $patternJSON")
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
