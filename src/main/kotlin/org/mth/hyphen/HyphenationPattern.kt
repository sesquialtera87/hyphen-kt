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

import org.tinylog.Logger
import java.util.*

/**
 * Predefined supported language profiles containing core TeX hyphenation rule configurations.
 *
 * Each enum constant implements the [HyphenationLanguage] contract and represents a localized
 * dictionary configuration containing left/right character thresholds, pre-compiled patterns,
 * and static language-specific typographic exceptions.
 *
 * @property leftMin The minimum number of characters that must remain at the end of a line before a hyphenation break. Defaults to `2`.
 * @property rightMin The minimum number of characters that must be carried over to the next line after a hyphenation break. Defaults to `2`.
 * @property patterns A structural mapping of token lengths to their concatenated flattened TeX state rules. `null` if uninitialized.
 * @author Mattia Marelli
 */
enum class HyphenationPattern(
    override var leftMin: Int = 2,
    override var rightMin: Int = 2,
    override var patterns: Map<Int, String>? = null,
) : HyphenationLanguage {
    CA,
    CS,
    DA,
    EN_GB,
    EN_US,
    EO,
    ES,
    FI,
    FR,
    HI,
    IT,
    LA,
    LA_CL,
    LA_LIT,
    PT,
    SV,
    TA,
    TR,
    UK;

    /**
     * The unique ISO/custom string code representing this language profile, mapping directly to the enum entry [name].
     */
    override val code: String get() = name

    /**
     * A list of language-specific static dictionary exception rules.
     * This list must be kept in alphabetical order to satisfy binary lookup constraints.
     */
    override var exceptions: List<HyphenationException> = emptyList()

    /**
     * Indicates whether this language profile's rules have been parsed and loaded into memory from their JSON asset.
     */
    override val isInitialized: Boolean
        get() = patterns?.isNotEmpty() == true

    /**
     * Looks up a static dictionary exception entry using an optimized binary search approach.
     *
     * @param word The unhyphenated, clean string representation of the word to look up.
     * @return The matching [HyphenationException] if defined in the core dictionary; `null` otherwise.
     */
    fun getException(word: String): HyphenationException? {
        val index = exceptions.binarySearch(
            HyphenationException(word, ByteArray(0)),
            EXCEPTION_COMPARATOR
        )
        return if (index >= 0) exceptions[index] else null
    }

    companion object {
        /**
         * Reusable internal comparator to enforce alphabetical sorting on exception lookups by word text.
         */
        private val EXCEPTION_COMPARATOR: Comparator<HyphenationException> =
            Comparator.comparing(HyphenationException::word)

        /**
         * Resolves a string tag into its corresponding [HyphenationPattern] instance.
         *
         * This resolution is entirely safe against runtime [IllegalArgumentException] drops and is
         * insulated from the host OS system [Locale] environment by forcing [Locale.ROOT] transitions.
         * Hyphens are automatically normalized into internal underscores (e.g., `"en-US"` becomes [EN_US]).
         *
         * @param lang The raw language code descriptor string.
         * @return The matching [HyphenationPattern] entry, or `null` if the language identifier is unrecognized.
         */
        @JvmStatic
        fun lookup(lang: String): HyphenationPattern? {
            return try {
                valueOf(lang.uppercase(Locale.ROOT).replace("-", "_"))
            } catch (_: IllegalArgumentException) {
                Logger.info { "Unknown language: $lang" } //NON-NLS
                null
            }
        }
    }
}