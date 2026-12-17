package com.opentune.app.provider.resolver.matching

import java.text.Normalizer
import java.util.Locale

/**
 * Text normalisation shared by the matcher. Pure Kotlin/JVM, no Android.
 *
 * [text] makes two spellings of the same words compare equal: Unicode compatibility forms folded
 * (NFKD), accents removed from Latin letters only ("Beyoncé" → "beyonce"; "й" and "が" stay as
 * they are, because there the mark makes a different letter), lower case, "&" read as "and", apostrophes
 * dropped ("Don't" → "dont"), every other non letter-or-digit run turned into one space. Letters of
 * any script are kept; nothing is transliterated, so "Мумий Тролль" never equals "Mumiy Troll".
 */
object TextNormalizer {

    private val APOSTROPHES = Regex("['’`´]")
    private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")

    /** Separators between several artists in one credit string. Applied to normalised text. */
    private val ARTIST_SEPARATORS = Regex(
        "\\s*(?:,|;|/|\\+|\\band\\b|\\bx\\b|\\bvs\\b|\\bversus\\b|\\bfeat\\b|\\bft\\b|\\bfeaturing\\b|\\bwith\\b)\\s*",
    )
    private val LEADING_THE = Regex("^the\\s+")
    private val CHANNEL_SUFFIXES = Regex("\\s*(?:-\\s*topic|\\btopic|vevo|\\bofficial)$")

    fun text(value: String): String {
        val decomposed = fold(value)
        return decomposed.lowercase(Locale.ROOT)
            .replace("&", " and ")
            .replace(APOSTROPHES, "")
            .replace(NON_WORD, " ")
            .trim()
    }

    /** Compatibility forms folded, Latin accents removed, everything else recomposed (NFC). */
    private fun fold(value: String): String = Normalizer.normalize(
        Normalizer.normalize(value, Normalizer.Form.NFKD).withoutLatinAccents(),
        Normalizer.Form.NFC,
    )

    /**
     * Accents on Latin letters only; marks that are part of other scripts' letters (й, が) stay.
     * Not a pattern, because Android 8 refuses `\p{IsLatin}` and the whole matcher with it.
     */
    private fun String.withoutLatinAccents(): String = buildString(length) {
        var afterLatin = false
        var at = 0
        while (at < this@withoutLatinAccents.length) {
            val point = this@withoutLatinAccents.codePointAt(at)
            at += Character.charCount(point)
            val isMark = when (Character.getType(point).toByte()) {
                Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK -> true
                else -> false
            }
            if (isMark && afterLatin) continue
            afterLatin = Character.UnicodeScript.of(point) == Character.UnicodeScript.LATIN
            appendCodePoint(point)
        }
    }

    /**
     * Every artist name in [credits], normalised and split on the usual separators ("A & B",
     * "A feat. B", "A, B", "A x B"), without a leading "The" and without YouTube channel suffixes
     * ("Queen - Topic", "QueenVEVO", "Queen Official"). Both sides of a comparison are split the
     * same way, so a band name that contains "and" still compares equal to itself.
     */
    fun artistNames(credits: Collection<String>): Set<String> = credits
        .flatMap { credit -> artistParts(credit) }
        .toSet()

    private fun artistParts(credit: String): List<String> {
        val cleaned = fold(credit)
            .lowercase(Locale.ROOT)
            .replace("&", " and ")
            .replace(APOSTROPHES, "")
            .replace(Regex("[^\\p{L}\\p{N},;/+]+"), " ")
            .trim()
            .replace(CHANNEL_SUFFIXES, "")
        return cleaned.split(ARTIST_SEPARATORS)
            .map { it.replace(NON_WORD, " ").trim().replace(LEADING_THE, "").replace(CHANNEL_SUFFIXES, "").trim() }
            .filter { it.isNotEmpty() }
    }

    /** 1.0 for equal strings, down to 0.0: one minus the edit distance over the longer length. */
    fun similarity(a: String, b: String): Double {
        if (a == b) return 1.0
        val longest = maxOf(a.length, b.length)
        if (longest == 0) return 1.0
        return 1.0 - editDistance(a, b).toDouble() / longest
    }

    private fun editDistance(a: String, b: String): Int {
        var previous = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val current = IntArray(b.length + 1)
            current[0] = i
            for (j in 1..b.length) {
                val substitution = previous[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(previous[j] + 1, current[j - 1] + 1, substitution)
            }
            previous = current
        }
        return previous[b.length]
    }
}
