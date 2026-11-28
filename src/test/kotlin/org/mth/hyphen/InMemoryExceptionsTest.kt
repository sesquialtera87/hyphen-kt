package org.mth.hyphen

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class InMemoryExceptionsTest {

    @Test
    fun `add reports whether the exceptions changed`() {
        val exceptions = InMemoryExceptions()
        assertTrue(exceptions.add("al-le-gro"))
        assertFalse(exceptions.add("Al-le-gro"))
        assertTrue(exceptions.add("all-e-gro"))
        assertEquals(1, exceptions.size)
        assertEquals("all-e-gro", exceptions.find("allegro")?.toRawString())
    }

    @Test
    fun `lookups and removal are case-insensitive and ignore hyphens`() {
        val exceptions = InMemoryExceptions()
        exceptions.add("Pa-le-stri-na")

        assertTrue("PALESTRINA" in exceptions)
        assertTrue("pa-le-stri-na" in exceptions)
        assertFalse(exceptions.remove("Bach"))
        assertTrue(exceptions.remove("PA-LESTRINA"))
        assertNull(exceptions.find("palestrina"))
    }

    @Test
    fun `invalid input is rejected`() {
        val exceptions = InMemoryExceptions()
        assertThrows<IllegalArgumentException> { exceptions.add("a--b") }
        assertEquals(0, exceptions.size)
    }

    @Test
    fun `addAll adds nothing if an entry is invalid`() {
        val exceptions = InMemoryExceptions()
        assertThrows<IllegalArgumentException> { exceptions.addAll(listOf("ok-ay", "-bad")) }
        assertEquals(0, exceptions.size)

        exceptions.addAll(listOf("ok-ay", "ta-ble"))
        assertEquals(2, exceptions.size)
    }

    @Test
    fun `raw strings round-trip, sorted by word`() {
        val exceptions = InMemoryExceptions()
        exceptions.addAll(listOf("zu-lu", "Al-le-gro", "bach"))
        assertEquals(listOf("al-le-gro", "bach", "zu-lu"), exceptions.toRawStrings())

        val copy = InMemoryExceptions()
        copy.addAll(exceptions.toRawStrings())
        assertEquals(exceptions.toList(), copy.toList())

        exceptions.clear()
        assertEquals(0, exceptions.size)
    }

    @Test
    fun `concurrent additions are all kept`() {
        val exceptions = InMemoryExceptions()
        val pool = Executors.newFixedThreadPool(8)
        repeat(8) { t ->
            pool.execute { repeat(1000) { i -> exceptions.add("w$t-x$i") } }
        }
        pool.shutdown()
        assertTrue(pool.awaitTermination(30, TimeUnit.SECONDS))
        assertEquals(8000, exceptions.size)
    }

    @Test
    fun `NONE finds nothing`() {
        assertNull(HyphenationExceptions.NONE.find("anything"))
    }
}
