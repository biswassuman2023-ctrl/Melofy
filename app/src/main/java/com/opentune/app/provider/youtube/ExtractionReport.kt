package com.opentune.app.provider.youtube

import com.metrolist.innertubex.InnerTubeHttpException
import com.metrolist.innertubex.extraction.StreamResolveException

/**
 * One line for the log on why YouTube gave no stream: the library's reason and what each of its
 * attempts ended in. Never an exception's message, a video's id or an address, which can hold a
 * signed link.
 */
internal fun Throwable.describeExtractionFailure(): String = when (this) {
    is StreamResolveException -> buildList {
        add("reason=$reason")
        cause?.let { add("cause=${it.javaClass.simpleName}") }
        val attempts = diagnostics?.attempts.orEmpty()
        add("attempts=${attempts.size}")
        attempts.takeLast(MOST_ATTEMPTS).forEach { add("${it.clientName.safe()}: ${it.outcome.safe()}") }
    }.joinToString("; ")
    is InnerTubeHttpException -> "HTTP $status"
    else -> javaClass.simpleName
}

/** Why Melofy can't play what was found, or null when it can. */
internal fun YouTubeAudioStream?.whyUnplayable(): String? = when {
    this == null -> "nothing found"
    isSabr -> "$clientName: SABR only"
    requiresBoundedRange -> "$clientName: bounded ranges only"
    mimeType?.startsWith("audio/") == false -> "$clientName: ${mimeType.substringBefore(';')}"
    else -> null
}

/** Free text from the library, short and without anything that looks like an address. */
private fun String.safe(): String =
    split(Regex("\\s+")).joinToString(" ") { if ("://" in it || it.length > LONGEST_WORD) "(left out)" else it }.take(LONGEST_OUTCOME)

private const val MOST_ATTEMPTS = 12
private const val LONGEST_WORD = 60
private const val LONGEST_OUTCOME = 120
