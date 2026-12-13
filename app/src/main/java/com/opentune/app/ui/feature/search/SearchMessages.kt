package com.opentune.app.ui.feature.search

import android.content.res.Resources
import com.opentune.app.R

/** Something about a song chosen in Search that the user is told once. */
sealed interface SearchMessage {
    val title: String

    data class PlaysNext(override val title: String) : SearchMessage

    data class AddedToQueue(override val title: String) : SearchMessage

    /** The player couldn't be reached. Nothing changed. */
    data class NotDone(override val title: String) : SearchMessage
}

fun SearchMessage.text(resources: Resources): String = resources.getString(
    when (this) {
        is SearchMessage.PlaysNext -> R.string.message_plays_next
        is SearchMessage.AddedToQueue -> R.string.message_added_to_queue
        is SearchMessage.NotDone -> R.string.message_not_done
    },
    title,
)
