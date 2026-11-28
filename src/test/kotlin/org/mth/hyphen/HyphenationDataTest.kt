package org.mth.hyphen

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class HyphenationDataTest {

    @Test
    fun `patterns are normalized and grouped`() {
        val data = HyphenationData.of(2, 2, listOf(".A1B", "c2d", "", "1e"))
        assertEquals(3, data.patternCount)
        assertEquals(setOf("_a1b", "c2d", "1e"), data.patterns().toSet())
    }

    @Test
    fun `patterns are listed by increasing length`() {
        val data = HyphenationData.of(1, 1, listOf("abc1d", "1e", "f2g"))
        assertEquals(listOf("1e", "f2g", "abc1d"), data.patterns().toList())
    }

    @Test
    fun `exceptions are de-duplicated in favour of the last one and sorted`() {
        val data = TestPatterns.synthetic("1b", exceptions = listOf("zu-lu", "ab-c", "a-bc"))
        assertEquals(listOf("a-bc", "zu-lu"), data.exceptions.map { it.toRawString() })
        assertEquals("a-bc", data.getException("abc")?.toRawString())
        assertNull(data.getException("missing"))
    }

    @Test
    fun `patterns identical after normalization are kept once`() {
        val data = HyphenationData.of(1, 1, listOf("2b'", "2b’", "2B'", "a1b"))
        assertEquals(2, data.patternCount)
        assertEquals(setOf("2b'", "a1b"), data.patterns().toSet())
    }

    @Test
    fun `apostrophe patterns are detected`() {
        assertTrue(HyphenationData.of(2, 2, listOf("2'2")).patternsHandleApostrophe)
        assertFalse(HyphenationData.of(2, 2, listOf("a1b")).patternsHandleApostrophe)
        assertTrue(TestPatterns.italian.patternsHandleApostrophe)
        assertFalse(TestPatterns.english.patternsHandleApostrophe)
    }

    @Test
    fun `invalid data is rejected`() {
        assertThrows<IllegalArgumentException> { HyphenationData.of(2, 2, emptyList()) }
        assertThrows<IllegalArgumentException> { HyphenationData.of(2, 2, listOf("")) }
        assertThrows<IllegalArgumentException> { HyphenationData.of(0, 2, listOf("a1b")) }
        assertThrows<IllegalArgumentException> { HyphenationData.of(2, 0, listOf("a1b")) }
    }

    @Test
    fun `withMinima shares patterns, exceptions and trie`() {
        val data = TestPatterns.synthetic("1b", leftMin = 2, rightMin = 2, exceptions = listOf("a-bc"))
        assertSame(data, data.withMinima(2, 2))

        val other = data.withMinima(1, 3)
        assertEquals(1, other.leftMin)
        assertEquals(3, other.rightMin)
        assertSame(data.patternsByLength, other.patternsByLength)
        assertSame(data.exceptions, other.exceptions)
        assertSame(data.trie, other.trie)
    }
}
