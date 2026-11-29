package org.mth.hyphen

/**
 * Pattern data used by the tests: real hyph-utf8 files from `src/test/resources/patterns` and small synthetic sets.
 */
internal object TestPatterns {

    fun load(name: String, leftMin: Int? = null, rightMin: Int? = null): HyphenationData {
        val stream = requireNotNull(TestPatterns::class.java.getResourceAsStream("/patterns/$name")) { "Missing $name" }
        return PatternLoader.loadTex(stream, leftMin, rightMin)
    }

    /** hyph-it.tex, minima 2/2 from the file. */
    val italian: HyphenationData by lazy { load("hyph-it.tex") }

    /** hyph-en-us.tex, minima 2/3 from the file, 14 exceptions. */
    val english: HyphenationData by lazy { load("hyph-en-us.tex") }

    /** hyph-la-x-liturgic.tex with minima 1/1, as used for sung lyrics. */
    val liturgicalLatin: HyphenationData by lazy { load("hyph-la-x-liturgic.tex", 1, 1) }

    /** Synthetic patterns in TeX syntax. */
    fun synthetic(vararg patterns: String, leftMin: Int = 1, rightMin: Int = 1, exceptions: List<String> = emptyList()) =
        HyphenationData.of(leftMin, rightMin, patterns.toList(), exceptions.map { HyphenationException.parse(it) })
}
