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
 * Built-in languages, backed by JSON resources in the `org/mth/hyphen` package.
 *
 * The resource of each constant is named after it with underscores replaced by dashes (e.g. `EN-US.json` for
 * [EN_US]) and is loaded lazily, in a thread-safe way, on the first access to [data]. Its format is the one
 * produced by [HyphenationData.toJson].
 *
 * @author Mattia Marelli
 */
enum class HyphenationPattern : HyphenationLanguage {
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
     * The code of this language, equal to the enum [name].
     */
    override val code: String get() = name

    /**
     * Name of the JSON resource, relative to this package.
     */
    val resourceName: String get() = name.replace('_', '-') + ".json"

    /**
     * Loaded on first access. If loading fails, the [IllegalStateException] is thrown at every access
     * (the load is retried each time).
     */
    override val data: HyphenationData by lazy { HyphenationData.fromResource(resourceName) }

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
