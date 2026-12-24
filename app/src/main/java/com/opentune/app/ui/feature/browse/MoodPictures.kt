package com.opentune.app.ui.feature.browse

import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.BrowseShelf
import com.opentune.app.domain.model.CollectionRef
import com.opentune.app.domain.model.MoodCategory
import com.opentune.app.domain.model.MoodGroup
import com.opentune.app.domain.repository.BrowseRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * The picture on each mood of Home and Explore: the cover of a playlist from that mood's own page. The
 * catalogue gives a mood no picture itself, so its page is asked for once (the repository keeps it,
 * and pressing the mood then opens it at once), a few at a time and in the grid's order. A mood
 * whose page fails or has no cover stays without a picture. What is found is kept here.
 */
internal class MoodPictures(private val browse: BrowseRepository) {
    private var found = emptyMap<CollectionRef, String>()

    fun of(moods: List<MoodCategory>): Flow<Map<CollectionRef, String>> = channelFlow {
        send(found)
        val turns = Semaphore(AT_ONCE)
        moods.filter { it.group == MoodGroup.MOOD && it.ref !in found }
            .map { mood -> mood to async { turns.withPermit { browse.mood(mood.ref) } } }
            .forEach { (mood, page) ->
                val shelves = (page.await() as? AppResult.Success)?.value ?: return@forEach
                moodPicture(shelves, found.values)?.let {
                    found = found + (mood.ref to it)
                    send(found)
                }
            }
    }

    private companion object {
        const val AT_ONCE = 4
    }
}

/** The first cover on a mood's page that no other mood shows yet ([taken]), else the first there is. */
internal fun moodPicture(shelves: List<BrowseShelf>, taken: Collection<String>): String? {
    val covers = shelves.asSequence().flatMap { it.collections }.mapNotNull { it.artwork?.url }
    return covers.firstOrNull { it !in taken } ?: covers.firstOrNull()
}
