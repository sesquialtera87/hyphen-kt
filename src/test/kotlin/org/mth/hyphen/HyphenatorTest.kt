package org.mth.hyphen

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/**
 * Mechanics of the Liang algorithm, on small synthetic pattern sets whose result can be computed by hand.
 */
class HyphenatorTest {

    private fun hyphenator(vararg patterns: String, leftMin: Int = 1, rightMin: Int = 1) =
        Hyphenator.of(TestPatterns.synthetic(*patterns, leftMin = leftMin, rightMin = rightMin))

    @Test
    fun `an odd value allows a break`() {
        val h = hyphenator("a1b")
        assertEquals(listOf("a", "b"), h.hyphenate("ab"))
        assertEquals(listOf("aa", "b"), h.hyphenate("aab"))
        assertEquals(listOf("ba"), h.hyphenate("ba"))
    }

    @Test
    fun `the highest value wins, even values forbid`() {
        assertEquals(listOf("xab"), hyphenator("a1b", "2b").hyphenate("xab"))
        assertEquals(listOf("xa", "b"), hyphenator("a1b", "2b", "xa3b").hyphenate("xab"))
    }

    @Test
    fun `dots match word boundaries only`() {
        val h = hyphenator(".a1")
        assertEquals(listOf("a", "b"), h.hyphenate("ab"))
        assertEquals(listOf("ba"), h.hyphenate("ba"))

        val end = hyphenator("1b.")
        assertEquals(listOf("a", "b"), end.hyphenate("ab"))
        assertEquals(listOf("ba"), end.hyphenate("ba"))
    }

    @Test
    fun `a value after the last letter never produces a break at the end`() {
        assertEquals(listOf("ab"), hyphenator("b1.").hyphenate("ab"))
        assertEquals(listOf("ab"), hyphenator("b1").hyphenate("ab"))
    }

    @Test
    fun `minima limit the breaks`() {
        val data = TestPatterns.synthetic("1b", "1c", "1d")
        assertEquals(listOf("a", "b", "c", "d"), Hyphenator.of(data).hyphenate("abcd"))
        assertEquals(listOf("ab", "cd"), Hyphenator.builder(data).minima(2, 2).build().hyphenate("abcd"))
        assertEquals(listOf("a", "bcd"), Hyphenator.builder(data).minima(1, 3).build().hyphenate("abcd"))
        assertEquals(listOf("abc"), Hyphenator.builder(data).minima(2, 2).build().hyphenate("abc"))
    }

    @Test
    fun `the minima of the data are used by default`() {
        val h = hyphenator("1b", "1c", "1d", leftMin = 2, rightMin = 2)
        assertEquals(listOf("ab", "cd"), h.hyphenate("abcd"))
        assertEquals(2, h.data.leftMin)
    }

    @Test
    fun `never breaks before a combining mark`() {
        // "q" + COMBINING ACUTE has no precomposed form, so the mark stays a separate char
        assertEquals(listOf("q\u0301x"), hyphenator("q1").hyphenate("q\u0301x"))
        assertEquals(listOf("q\u0301", "x"), hyphenator("1x").hyphenate("q\u0301x"))
    }

    @Test
    fun `never splits a surrogate pair`() {
        // A pattern ending with a lone high surrogate would allow a break between the two halves of "𝔞"
        val h = Hyphenator.of(HyphenationData.of(1, 1, listOf("\uD8351")))
        assertEquals(listOf("x𝔞y"), h.hyphenate("x𝔞y"))
    }

    @Test
    fun `capitalization is preserved`() {
        assertEquals(listOf("A", "B", "C", "D"), hyphenator("1b", "1c", "1d").hyphenate("ABCD"))
    }

    @Test
    fun `results do not depend on the default locale`() {
        val saved = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"))
            // With the Turkish locale "I".lowercase() would be "ı" and the pattern would not match
            assertEquals(listOf("B", "IG"), hyphenator("1i").hyphenate("BIG"))
        } finally {
            Locale.setDefault(saved)
        }
    }

    @Test
    fun `characters whose lower case is longer do not shift the offsets`() {
        // "İ".lowercase() has two chars; the offsets must still refer to the original word
        assertEquals(listOf("İ", "bi"), hyphenator("1b").hyphenate("İbi"))
    }

    @Test
    fun `empty words`() {
        val h = hyphenator("1b")
        assertEquals(emptyList<String>(), h.hyphenate(""))
        assertEquals("", h.hyphenate("", "-"))
        assertEquals(0, h.hyphenationPoints("").size)
    }

    @Test
    fun `hyphenation sign and points`() {
        val h = hyphenator("1b", "1c", "1d")
        assertEquals("a·b·c·d", h.hyphenate("abcd", "·"))
        assertEquals("xyz", h.hyphenate("xyz", "·"))
        assertArrayEquals(intArrayOf(1, 2, 3), h.hyphenationPoints("abcd"))
    }

    @Test
    fun `hyphenationPoints returns a copy`() {
        val h = Hyphenator.builder(TestPatterns.synthetic("1b", exceptions = listOf("x-yz"))).build()
        h.hyphenationPoints("ab")[0] = 9
        h.hyphenationPoints("xyz")[0] = 9
        assertArrayEquals(intArrayOf(1), h.hyphenationPoints("ab"))
        assertArrayEquals(intArrayOf(1), h.hyphenationPoints("xyz"))
    }

    @Test
    fun `injected exceptions win over file exceptions, which win over patterns`() {
        val data = TestPatterns.synthetic("1b", "1c", "1d", exceptions = listOf("ab-cd"))
        val injected = InMemoryExceptions()
        val h = Hyphenator.builder(data).exceptions(injected).build()

        assertEquals(listOf("ab", "cd"), h.hyphenate("abcd"))
        injected.add("a-bcd")
        assertEquals(listOf("A", "BCD"), h.hyphenate("ABCD"))
        injected.remove("abcd")
        assertEquals(listOf("ab", "cd"), h.hyphenate("abcd"))
        // A word without exceptions falls back to the patterns
        assertEquals(listOf("a", "b", "c", "de"), h.hyphenate("abcde"))
    }

    @Test
    fun `exceptions added later override cached pattern results`() {
        val injected = InMemoryExceptions()
        val h = Hyphenator.builder(TestPatterns.synthetic("1b", "1c")).exceptions(injected).build()

        assertEquals(listOf("a", "b", "c"), h.hyphenate("abc"))
        injected.add("abc")
        assertEquals(listOf("abc"), h.hyphenate("abc"))
    }

    @Test
    fun `exceptions ignore the minima`() {
        val data = TestPatterns.synthetic("1b", exceptions = listOf("a-bcd"))
        assertEquals(listOf("a", "bcd"), Hyphenator.builder(data).minima(2, 2).build().hyphenate("abcd"))
    }

    @Test
    fun `lambda exceptions receive the normalized word`() {
        val keys = mutableListOf<String>()
        val h = Hyphenator.builder(TestPatterns.synthetic("1b"))
            .exceptions { key -> keys += key; null }
            .build()
        h.hyphenate("L’AB")
        assertEquals(listOf("l'ab"), keys)
    }

    @Test
    fun `the cache does not change the results`() {
        val data = TestPatterns.italian
        val cached = Hyphenator.builder(data).cacheSize(4).build()
        val uncached = Hyphenator.builder(data).cacheSize(0).build()
        val words = listOf("allegro", "andante", "adagio", "presto", "vivace", "largo", "allegro", "moderato", "adagio")
        repeat(3) {
            for (w in words) assertEquals(uncached.hyphenate(w), cached.hyphenate(w), w)
        }
    }

    @Test
    fun `builder validates its arguments`() {
        val data = TestPatterns.synthetic("1b")
        assertThrows<IllegalArgumentException> { Hyphenator.builder(data).minima(0, 1) }
        assertThrows<IllegalArgumentException> { Hyphenator.builder(data).minima(1, 0) }
        assertThrows<IllegalArgumentException> { Hyphenator.builder(data).cacheSize(-1) }
    }

    @Test
    fun `hyphenators on the same data share the trie`() {
        val data = TestPatterns.italian
        val a = Hyphenator.of(data)
        val b = Hyphenator.builder(data).minima(1, 1).build()
        assertSame(a.data.trie, b.data.trie)
    }

    @Test
    fun `a shared instance gives the same results from several threads`() {
        val h = Hyphenator.builder(TestPatterns.italian).cacheSize(16).build()
        val words = ("allegro andante adagio presto vivace largo moderato improvviso intervento economico canzone " +
                "straordinario sinfonia concerto sonata fuga preludio toccata passacaglia ciaccona madrigale mottetto " +
                "cantata oratorio melodramma recitativo arioso cabaletta").split(" ")
        val expected = words.map { Hyphenator.of(TestPatterns.italian).hyphenate(it) }

        val pool = Executors.newFixedThreadPool(8)
        try {
            val results = (1..8).map {
                pool.submit(Callable { (1..20).flatMap { words.map { w -> h.hyphenate(w) } } })
            }.map { it.get() }
            for (r in results) assertEquals(List(20) { expected }.flatten(), r)
        } finally {
            pool.shutdown()
        }
    }
}
