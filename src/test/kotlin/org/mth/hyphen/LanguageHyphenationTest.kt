package org.mth.hyphen

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

/**
 * Hyphenation with real hyph-utf8 pattern files. Expected values are those produced by TeX with the same patterns.
 */
class LanguageHyphenationTest {

    private val italian = Hyphenator.of(TestPatterns.italian)
    private val english = Hyphenator.of(TestPatterns.english)
    private val latin = Hyphenator.of(TestPatterns.liturgicalLatin)

    @Test
    fun `minima are read from the files`() {
        assertEquals(2 to 2, TestPatterns.italian.let { it.leftMin to it.rightMin })
        assertEquals(2 to 3, TestPatterns.english.let { it.leftMin to it.rightMin })
        assertEquals(14, TestPatterns.english.exceptions.size)
    }

    @ParameterizedTest
    @CsvSource(
        quoteCharacter = '"',
        value = [
        "allegro, al-le-gro",
        "improvviso, im-prov-vi-so",
        "intervento, in-ter-ven-to",
        "economico, eco-no-mi-co",
        "straordinario, straor-di-na-rio",
        "canzone, can-zo-ne",
        "anima, ani-ma",
        "Italia, Ita-lia",
        "dell'anima, del-l'a-ni-ma",
        "dell’anima, del-l’a-ni-ma",
        "all'improvviso, al-l'im-prov-vi-so",
        "quest'anno, que-st'an-no",
        "un'altra, un'al-tra",
        ],
    )
    fun italian(word: String, expected: String) {
        assertEquals(expected, italian.hyphenate(word, "-"))
    }

    @ParameterizedTest
    @CsvSource(
        "hyphenation, hy-phen-ation",
        "eventually, even-tu-ally",
        "dictionary, dic-tio-nary",
        "manuscript, man-u-script",
        "representative, rep-re-sen-ta-tive",
        "extraordinary, ex-tra-or-di-nary",
        "demonstration, demon-stra-tion",
        "medication, med-ica-tion",
        "inflammatory, in-flam-ma-tory",
        // exceptions of the pattern file
        "project, project",
        "Project, Project",
        "table, ta-ble",
    )
    fun english(word: String, expected: String) {
        assertEquals(expected, english.hyphenate(word, "-"))
    }

    @ParameterizedTest
    @CsvSource(
        "Kyrie, Ky-ri-e",
        "eleison, e-le-i-son",
        "Christe, Chris-te",
        "Maria, Ma-ri-a",
        "gratia, gra-ti-a",
        "Dominus, Do-mi-nus",
        "Agnus, A-gnus",
        "peccata, pec-ca-ta",
    )
    fun `liturgical Latin with minima 1-1`(word: String, expected: String) {
        assertEquals(expected, latin.hyphenate(word, "-"))
    }

    @Test
    fun `minima can be lowered for lyrics`() {
        val lyrics = Hyphenator.builder(TestPatterns.italian).minima(1, 1).build()
        assertEquals(listOf("a", "ni", "ma"), lyrics.hyphenate("anima"))
        assertEquals(listOf("a", "mo", "re"), lyrics.hyphenate("amore"))
    }

    @Test
    fun `the right minimum of English applies`() {
        val twoTwo = Hyphenator.builder(TestPatterns.english).minima(2, 2).build()
        assertEquals("even-tu-al-ly", twoTwo.hyphenate("eventually", "-"))
    }
}
