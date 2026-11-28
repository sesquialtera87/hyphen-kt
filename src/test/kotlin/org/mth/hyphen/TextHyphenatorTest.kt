package org.mth.hyphen

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Random

class TextHyphenatorTest {

    private val italian = Hyphenator.of(TestPatterns.italian)
    private val english = Hyphenator.of(TestPatterns.english)

    private fun TextHyphenator.dashed(text: String) = hyphenate(text, "-")

    @Test
    fun `running text`() {
        assertEquals(
            "Nel mez-zo del cam-min di no-stra vi-ta, mi ri-tro-vai per una sel-va oscu-ra.",
            TextHyphenator(italian).dashed("Nel mezzo del cammin di nostra vita, mi ritrovai per una selva oscura.")
        )
    }

    @Test
    fun `apostrophes follow the patterns by default`() {
        // Italian patterns handle elision: the word is hyphenated as a whole
        assertEquals("Del-l'a-ni-ma e del-l’a-ni-ma", TextHyphenator(italian).dashed("Dell'anima e dell’anima"))
        // English patterns do not: the apostrophe ends the hyphenatable part
        assertEquals("Shouldn't the chil-dren's", TextHyphenator(english).dashed("Shouldn't the children's"))
    }

    @Test
    fun `apostrophe mode can be forced`() {
        val split = TextHyphenator(italian, TextHyphenationOptions(apostrophe = ApostropheMode.SPLIT))
        assertEquals("dell'ani-ma all'im-prov-vi-so", split.dashed("dell'anima all'improvviso"))

        val whole = TextHyphenator(english, TextHyphenationOptions(apostrophe = ApostropheMode.PART_OF_WORD))
        assertEquals(english.hyphenate("children's", "-"), whole.dashed("children's"))
    }

    @Test
    fun `compounds are hyphenated part by part unless disabled`() {
        assertEquals("so-cio-eco-no-mi-co", TextHyphenator(italian).dashed("socio-economico"))

        val off = TextHyphenator(italian, TextHyphenationOptions(hyphenateCompounds = false))
        assertEquals("socio-economico ma eco-no-mi-co", off.dashed("socio-economico ma economico"))
    }

    @Test
    fun `numbers, identifiers, URLs and e-mail addresses are skipped`() {
        val th = TextHyphenator(italian)
        for (text in listOf(
            "mp3 h2o 2026",
            "config_utente getElementById",
            "https://esempio.it/percorso/lungo?x=1",
            "(www.sillabazione.it)",
            "«mario.rossi@esempio.it»",
            "MAILTO:mario@esempio.it",
        )) {
            assertEquals(text, th.dashed(text))
        }
        assertEquals("chioc-cio-la@pa-ro-la", th.dashed("chiocciola@parola"))
    }

    @Test
    fun `optional skips`() {
        val caps = TextHyphenator(english, TextHyphenationOptions(skipAllCaps = true))
        assertEquals("NASA PRESENTATION to-day", caps.dashed("NASA PRESENTATION today"))

        val camel = TextHyphenator(italian, TextHyphenationOptions(skipCamelCase = false))
        assertTrue(camel.dashed("getElementById").contains('-'))

        val short = TextHyphenator(italian, TextHyphenationOptions(minWordLength = 8))
        assertEquals("canzone im-prov-vi-so", short.dashed("canzone improvviso"))
    }

    @Test
    fun `soft hyphens already in the text are the only break points`() {
        val th = TextHyphenator(italian)
        assertEquals("pa-ro-la", th.dashed("pa­ro­la"))
        assertEquals("par-ola", th.dashed("par­ola"))
        // leading, trailing and repeated soft hyphens are dropped
        assertEquals("strana", th.dashed("­strana­­"))
    }

    @Test
    fun `the hyphenation sign is configurable`() {
        val text = "canzone"
        assertEquals("can­zo­ne", TextHyphenator(italian).hyphenate(text))
        assertEquals("can|zo|ne", TextHyphenator(italian, TextHyphenationOptions(hyphenationSign = "|")).hyphenate(text))
        assertEquals("can = zo = ne", TextHyphenator(italian, TextHyphenationOptions(hyphenationSign = "|")).hyphenate(text, " = "))
        assertEquals("can‧zo‧ne", italian.hyphenateText(text, "‧"))
        assertEquals("can·zo·ne", italian.hyphenateText(text, TextHyphenationOptions(hyphenationSign = "·")))
    }

    @Test
    fun `tokens and break offsets`() {
        val th = TextHyphenator(italian)
        val tokens = th.tokenize("dell'anima, x-ray3")

        assertEquals(3, tokens.size)
        val word = tokens[0] as TextToken.Word
        assertEquals(WordKind.HYPHENATED, word.kind)
        assertEquals(listOf("del", "l'a", "ni", "ma"), word.syllables)
        assertEquals(TextToken.Other(10, 12, ", "), tokens[1])
        assertEquals(WordKind.SKIPPED, (tokens[2] as TextToken.Word).kind)

        assertArrayEquals(intArrayOf(6, 8), th.breakOffsets("la canzone"))
    }

    @Test
    fun `zero width space separates words`() {
        assertEquals("can-zo-ne​can-zo-ne", TextHyphenator(italian).dashed("canzone​canzone"))
    }

    @Test
    fun `empty and non-word text`() {
        val th = TextHyphenator(italian)
        assertEquals("", th.hyphenate(""))
        assertEquals(" ,;: — ", th.dashed(" ,;: — "))
        assertTrue(th.tokenize("").isEmpty())
    }

    @Test
    fun `tokenization is lossless and hyphenation is reversible and idempotent`() {
        val words = ("Nel mezzo del cammin di nostra vita mi ritrovai per una selva oscura ché la diritta via era smarrita " +
                "dell'anima all’improvviso socio-economico https://esempio.it mario@esempio.it mp3 getElementById " +
                "İstanbul café café 𝔞𝔟𝔠 हिन्दी καλημέρα").split(" ")
        val separators = listOf(" ", " ", ", ", ". ", "; ", " — ", "\n", "(", ") ", "'", "-", "«", "» ")
        val random = Random(42)
        val text = buildString {
            repeat(5000) {
                append(words[random.nextInt(words.size)])
                append(separators[random.nextInt(separators.size)])
            }
        }

        val th = TextHyphenator(italian)
        assertEquals(text, th.tokenize(text).joinToString("") { it.value })

        val once = th.hyphenate(text)
        assertEquals(text, once.replace(SOFT_HYPHEN, ""))
        assertEquals(once, th.hyphenate(once))
    }
}
