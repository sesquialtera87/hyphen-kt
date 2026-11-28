package org.mth.hyphen

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class HyphenationExceptionTest {

    @Test
    fun `parse extracts the word and the break offsets`() {
        val exc = HyphenationException.parse("al-le-gro")
        assertEquals("allegro", exc.word)
        assertArrayEquals(intArrayOf(2, 4), exc.locations)
    }

    @Test
    fun `parse normalizes case and typographic apostrophes`() {
        val exc = HyphenationException.parse("Del-l’A-ni-ma")
        assertEquals("dell'anima", exc.word)
        assertArrayEquals(intArrayOf(3, 6, 8), exc.locations)
    }

    @Test
    fun `parse trims surrounding whitespace`() {
        assertEquals("ta-ble", HyphenationException.parse("  ta-ble \n").toRawString())
    }

    @Test
    fun `a word without hyphens forbids every break`() {
        val exc = HyphenationException.parse("Bach")
        assertEquals("bach", exc.word)
        assertEquals(0, exc.locations.size)
        assertEquals(listOf("bach"), exc.hyphenate())
    }

    @ParameterizedTest
    @ValueSource(strings = ["", "   ", "-", "---", "-ab", "ab-", "a--b", "a-b-"])
    fun `parse rejects malformed input`(raw: String) {
        assertThrows<IllegalArgumentException> { HyphenationException.parse(raw) }
    }

    @Test
    fun `constructor normalizes the word and validates the offsets`() {
        assertEquals("allegro", HyphenationException("ALLEGRO", intArrayOf(2, 4)).word)

        assertThrows<IllegalArgumentException> { HyphenationException("", intArrayOf()) }
        assertThrows<IllegalArgumentException> { HyphenationException("abc", intArrayOf(0)) }
        assertThrows<IllegalArgumentException> { HyphenationException("abc", intArrayOf(3)) }
        assertThrows<IllegalArgumentException> { HyphenationException("abcd", intArrayOf(2, 2)) }
        assertThrows<IllegalArgumentException> { HyphenationException("abcd", intArrayOf(3, 1)) }
    }

    @Test
    fun `breaks inside a character are rejected`() {
        assertThrows<IllegalArgumentException> { HyphenationException("q\u0301x", intArrayOf(1)) }
        assertThrows<IllegalArgumentException> { HyphenationException.parse("q-\u0301x") }
        assertThrows<IllegalArgumentException> { HyphenationException("x𝔞", intArrayOf(2)) }
        assertEquals(listOf("q\u0301", "x"), HyphenationException.parse("q\u0301-x").split("Q\u0301X").map { it.lowercase() })
    }

    @Test
    fun `toRawString is the inverse of parse`() {
        for (raw in listOf("al-le-gro", "a-b", "bach", "pa-le-stri-na")) {
            assertEquals(raw, HyphenationException.parse(raw).toRawString())
        }
    }

    @Test
    fun `split applies the offsets to the original capitalization`() {
        val exc = HyphenationException.parse("al-le-gro")
        assertEquals(listOf("AL", "LE", "GRO"), exc.split("ALLEGRO"))
        assertThrows<IllegalArgumentException> { exc.split("Allegretto") }
    }

    @Test
    fun `locations is a defensive copy`() {
        val source = intArrayOf(2, 4)
        val exc = HyphenationException("allegro", source)
        source[0] = 1
        exc.locations[1] = 5
        assertArrayEquals(intArrayOf(2, 4), exc.locations)
    }

    @Test
    fun `equality compares word and offsets`() {
        val a = HyphenationException.parse("al-le-gro")
        assertEquals(a, HyphenationException.parse("Al-le-gro"))
        assertEquals(a.hashCode(), HyphenationException.parse("Al-le-gro").hashCode())
        assertNotEquals(a, HyphenationException.parse("all-e-gro"))
    }

    @Test
    fun `hyphenationKey preserves the length and ignores the default locale`() {
        assertEquals(1, hyphenationKey("İ").length)
        assertEquals("i", hyphenationKey("I"))
        assertEquals("l'anima", hyphenationKey("L’Anima"))
    }
}
