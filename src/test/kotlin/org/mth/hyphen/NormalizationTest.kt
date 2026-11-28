package org.mth.hyphen

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.text.Normalizer

/**
 * Unicode normalization: text, patterns and exceptions in decomposed form (a letter followed by a combining mark)
 * behave like their precomposed equivalents, and offsets always refer to the text as it was passed.
 */
class NormalizationTest {

    private fun nfd(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD)

    private val acute = "́"

    @Test
    fun `decomposed words match precomposed patterns`() {
        val h = Hyphenator.of(HyphenationData.of(1, 1, listOf("1é")))
        assertEquals(listOf("a", "é"), h.hyphenate("aé"))
        // Without normalization "e" + accent would not match "é"
        assertEquals(listOf("a", "e$acute"), h.hyphenate("ae$acute"))
    }

    @Test
    fun `offsets refer to the original decomposed word`() {
        val h = Hyphenator.of(HyphenationData.of(1, 1, listOf("1b", "1c")))
        // "é" takes two chars in NFD: the break before "b" is at 2, not 1
        assertArrayEquals(intArrayOf(2, 3), h.hyphenationPoints("e${acute}bc"))
        assertEquals("e$acute-b-c", h.hyphenate("e${acute}bc", "-"))
    }

    @Test
    fun `minima count characters, not combining marks`() {
        val h = Hyphenator.of(HyphenationData.of(2, 2, listOf("1b")))
        // "éb" has two characters: no break with minima 2/2, whatever the form
        assertEquals(listOf("éb"), h.hyphenate("éb"))
        assertEquals(listOf("e${acute}b"), h.hyphenate("e${acute}b"))
        assertEquals(listOf("xé", "bé"), h.hyphenate("xébé"))
        assertEquals(listOf("xe$acute", "be$acute"), h.hyphenate(nfd("xébé")))
    }

    @Test
    fun `decomposed patterns are normalized`() {
        val data = HyphenationData.of(1, 1, listOf("1e$acute"))
        assertEquals(listOf("1é"), data.patterns().toList())
        assertEquals(listOf("a", "é"), Hyphenator.of(data).hyphenate("aé"))
    }

    @Test
    fun `pattern letters with a canonical singleton are normalized`() {
        // U+1F77 GREEK SMALL LETTER IOTA WITH OXIA is canonically equivalent to U+03AF ... WITH TONOS,
        // which is what Greek keyboards produce; hyph-el-monoton.tex uses the former in some patterns
        val data = HyphenationData.of(1, 1, listOf("1ί"))
        assertEquals(listOf("1ί"), data.patterns().toList())
        assertEquals(listOf("α", "ί"), Hyphenator.of(data).hyphenate("αί"))
    }

    @Test
    fun `values inside a composed character are dropped`() {
        // "ē2" + COMBINING ACUTE (from hyph-la-x-classic.tex): the value sits between a letter and its accent,
        // which become a single character in NFC
        val data = HyphenationData.of(1, 1, listOf("ē2$acute", "2ō2$acute"))
        assertEquals(setOf("ḗ", "2ṓ"), data.patterns().toSet())
    }

    @Test
    fun `exceptions match in any form`() {
        val injected = InMemoryExceptions()
        injected.add("ca-fe$acute")
        assertEquals("ca-fé", injected.toRawStrings().single())
        assertTrue("CAFÉ" in injected)
        assertTrue("cafe$acute" in injected)

        val h = Hyphenator.builder(HyphenationData.of(1, 1, listOf("1z"))).exceptions(injected).build()
        assertEquals(listOf("Ca", "fé"), h.hyphenate("Café"))
        assertEquals(listOf("Ca", "fe$acute"), h.hyphenate("Cafe$acute"))

        assertTrue(injected.remove("cafe$acute"))
        assertNull(injected.find("café"))
    }

    @Test
    fun `exceptions built from decomposed words`() {
        val exc = HyphenationException("cafe${acute}x", intArrayOf(2, 5))
        assertEquals("caféx", exc.word)
        assertArrayEquals(intArrayOf(2, 4), exc.locations)
        assertEquals(listOf("CA", "FE$acute", "X"), exc.split("CAFE${acute}X"))
        assertEquals(listOf("CA", "FÉ", "X"), exc.split("CAFÉX"))

        // offset 4 would separate "e" from its accent
        assertThrows<IllegalArgumentException> { HyphenationException("cafe${acute}x", intArrayOf(4)) }
    }

    @Test
    fun `text in decomposed form is hyphenated like precomposed text`() {
        val text = "L'università, perché la città è più bella così. Ventitré caffè!"
        val th = TextHyphenator(Hyphenator.of(TestPatterns.italian))

        val composed = th.hyphenate(text, "-")
        val decomposed = th.hyphenate(nfd(text), "-")
        assertEquals(composed, Normalizer.normalize(decomposed, Normalizer.Form.NFC))

        // Lossless and reversible on the decomposed text as well
        assertEquals(nfd(text), th.tokenize(nfd(text)).joinToString("") { it.value })
        assertEquals(nfd(text), th.hyphenate(nfd(text)).replace(SOFT_HYPHEN, ""))
    }

    @Test
    fun `decomposed Greek keeps accents on their letters`() {
        val greek = Hyphenator.of(TestPatterns.load("hyph-el-monoton.tex"))
        val words = listOf("είναι", "παιδί", "πρωί", "τσάι", "καΐκι", "αϊτός", "βοηθεία", "ευχαριστίες")
        for (word in words) {
            val composed = greek.hyphenate(word)
            val decomposed = greek.hyphenate(nfd(word))
            assertEquals(composed, decomposed.map { Normalizer.normalize(it, Normalizer.Form.NFC) }, word)
            // no syllable starts with a combining mark
            assertTrue(decomposed.none { Character.getType(it[0]) == Character.NON_SPACING_MARK.toInt() }, word)
        }
        assertEquals("εί-ναι", greek.hyphenate(nfd("είναι"), "-").let { Normalizer.normalize(it, Normalizer.Form.NFC) })
    }

    @Test
    fun `break offsets of decomposed text point into the original text`() {
        val th = TextHyphenator(Hyphenator.of(TestPatterns.italian))
        val text = nfd("città")
        val offsets = th.breakOffsets(text)
        assertEquals(listOf("cit", nfd("tà")), splitAt(text, offsets))
    }
}
