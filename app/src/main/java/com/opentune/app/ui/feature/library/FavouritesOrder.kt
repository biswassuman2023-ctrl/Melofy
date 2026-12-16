package com.opentune.app.ui.feature.library

import com.opentune.app.domain.model.FavouriteSong
import com.opentune.app.domain.model.FavouritesSort
import com.opentune.app.domain.model.artistLine
import java.text.CollationKey
import java.text.Collator
import java.util.Locale

/**
 * The favourites in the order [sort] asks for. Names are put in order by the rules of [locale]'s
 * language, so "Émile" comes with the Es; a song without an artist comes last. Equal ones keep the
 * order they came in, the newest first. Not for the main thread: a long list takes a while.
 */
internal fun List<FavouriteSong>.sortedFor(sort: FavouritesSort, locale: Locale = Locale.getDefault()): List<FavouriteSong> = when (sort) {
    FavouritesSort.RECENTLY_ADDED -> sortedByDescending { it.addedAt }
    FavouritesSort.MOST_PLAYED -> sortedByDescending { it.playCount }
    FavouritesSort.TITLE -> byNames(locale) { listOf(it.song.title, it.song.artistLine) }
    FavouritesSort.ARTIST -> byNames(locale) { listOf(it.song.artistLine, it.song.title) }
}

/** Each name's key is worked out once, which is what makes comparing thousands of them quick. */
private fun List<FavouriteSong>.byNames(locale: Locale, names: (FavouriteSong) -> List<String?>): List<FavouriteSong> {
    val collator = Collator.getInstance(locale)
    val order = compareBy<Pair<FavouriteSong, List<CollationKey?>>, CollationKey?>(nullsLast()) { (_, keys) -> keys[0] }
        .thenBy(nullsLast()) { (_, keys) -> keys[1] }
    return map { song -> song to names(song).map { name -> name?.let(collator::getCollationKey) } }
        .sortedWith(order)
        .map { (song, _) -> song }
}
