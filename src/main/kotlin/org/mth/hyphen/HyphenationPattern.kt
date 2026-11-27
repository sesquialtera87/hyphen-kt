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
 * Each constant is lazily initialized from its JSON asset (see [initializePattern]) the first time
 * a [Hyphenator] is requested for it.
 *
 * @property leftMin Minimum characters before a break. Defaults to `2`, may be overridden by the JSON asset.
 * @property rightMin Minimum characters after a break. Defaults to `2`, may be overridden by the JSON asset.
 * @property patterns Token length → concatenated TeX patterns. `null` until initialized.
 * @author Mattia Marelli
 */
enum class HyphenationPattern(
    @Volatile override var leftMin: Int = 2,
    @Volatile override var rightMin: Int = 2,
    @Volatile override var patterns: Map<Int, String>? = null,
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
     * The unique code representing this language profile, equal to the enum [name].
     */
    override val code: String get() = name

    /**
     * Static dictionary exceptions, lower-cased and sorted by word.
     */
    @Volatile
    override var exceptions: List<HyphenationException> = emptyList()

    override val isInitialized: Boolean
        get() = patterns?.isNotEmpty() == true

    companion object {
        /**
         * Resolves a language tag (e.g. `"en-US"`, `"it"`) into its [HyphenationPattern], independently of the
         * default [Locale].
         *
         * @return The matching entry, or `null` if the identifier is unknown.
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
