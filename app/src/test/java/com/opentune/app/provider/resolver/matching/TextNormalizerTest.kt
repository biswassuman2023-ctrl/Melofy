package com.opentune.app.provider.resolver.matching

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextNormalizerTest {

    @Test
    fun `text folds case, accents, ampersands and punctuation`() {
        assertEquals("beyonce", TextNormalizer.text("Beyoncé"))
        assertEquals("rock and roll", TextNormalizer.text("Rock & Roll!"))
        assertEquals("dont stop me now", TextNormalizer.text("Don't Stop Me Now"))
        assertEquals("motley crue", TextNormalizer.text("Mötley Crüe"))
    }

    @Test
    fun `text folds full-width and compatibility characters`() {
        assertEquals("abc 123", TextNormalizer.text("ＡＢＣ　１２３"))
    }

    @Test
    fun `text keeps other scripts and never transliterates them`() {
        assertEquals("мумий тролль", TextNormalizer.text("Мумий Тролль"))
        assertNotEquals(TextNormalizer.text("Мумий Тролль"), TextNormalizer.text("Mumiy Troll"))
        assertEquals("夜に駆ける", TextNormalizer.text("夜に駆ける"))
    }

    @Test
    fun `marks that make a different letter outside Latin are kept`() {
        assertNotEquals(TextNormalizer.text("ガ"), TextNormalizer.text("カ"))
        assertNotEquals(TextNormalizer.text("й"), TextNormalizer.text("и"))
        assertEquals("ガ", TextNormalizer.text("ｶﾞ"))
    }

    @Test
    fun `artist names split credits on the usual separators`() {
        assertEquals(
            setOf("luis fonsi", "daddy yankee"),
            TextNormalizer.artistNames(listOf("Luis Fonsi & Daddy Yankee")),
        )
        assertEquals(setOf("a", "b", "c"), TextNormalizer.artistNames(listOf("A feat. B, C")))
        assertEquals(setOf("a", "b"), TextNormalizer.artistNames(listOf("A x B")))
        assertEquals(setOf("a", "b"), TextNormalizer.artistNames(listOf("A ft. B")))
        assertEquals(setOf("a", "b"), TextNormalizer.artistNames(listOf("A / B")))
    }

    @Test
    fun `artist names drop a leading the and YouTube channel suffixes`() {
        assertEquals(setOf("beatles"), TextNormalizer.artistNames(listOf("The Beatles")))
        assertEquals(setOf("queen"), TextNormalizer.artistNames(listOf("Queen - Topic")))
        assertEquals(setOf("queen"), TextNormalizer.artistNames(listOf("QueenVEVO")))
        assertEquals(setOf("queen"), TextNormalizer.artistNames(listOf("Queen Official")))
    }

    @Test
    fun `band names containing and compare equal to themselves`() {
        assertEquals(
            TextNormalizer.artistNames(listOf("Earth, Wind & Fire")),
            TextNormalizer.artistNames(listOf("Earth, Wind and Fire")),
        )
    }

    @Test
    fun `a tribute band is not the band`() {
        val band = TextNormalizer.artistNames(listOf("Queen"))
        val tribute = TextNormalizer.artistNames(listOf("Queen Tribute Band"))
        assertTrue((band intersect tribute).isEmpty())
    }

    @Test
    fun `similarity is one for equal text and falls with edits`() {
        assertEquals(1.0, TextNormalizer.similarity("hello", "hello"), 0.0)
        assertEquals(0.8, TextNormalizer.similarity("hello", "hallo"), 1e-9)
        assertTrue(TextNormalizer.similarity("bohemian rhapsody", "bohemian rapsody") > 0.9)
        assertEquals(0.0, TextNormalizer.similarity("abc", "xyz"), 0.0)
    }

    @Test
    fun `isrc is normalised and rejected unless well formed`() {
        assertEquals("GBUM71029604", Isrc.normalize("gb-um7-10-29604"))
        assertEquals("USRC17607839", Isrc.normalize(" USRC17607839 "))
        assertNull(Isrc.normalize("not-an-isrc"))
        assertNull(Isrc.normalize(""))
        assertNull(Isrc.normalize(null))
    }
}
