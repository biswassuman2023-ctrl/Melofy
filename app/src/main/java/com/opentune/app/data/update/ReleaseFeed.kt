package com.opentune.app.data.update

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Where Melofy's releases are. The names of tags and files are promises: see docs/release/RELEASING.md. */
internal object ReleaseFeed {
    const val PROJECT = "https://github.com/biswassuman2023-ctrl/Melofy"
    const val LATEST = "https://api.github.com/repos/biswassuman2023-ctrl/Melofy/releases/latest"

    /** An update is only ever fetched from here. */
    const val FILES = "$PROJECT/releases/download/"
}

/** What GitHub says about a release, as far as Melofy reads it. */
@Serializable
internal data class GitHubRelease(
    @SerialName("tag_name") val tag: String,
    val body: String? = null,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val assets: List<GitHubFile> = emptyList(),
)

@Serializable
internal data class GitHubFile(
    val name: String,
    val size: Long = 0,
    @SerialName("browser_download_url") val url: String,
    /** "sha256:…" */
    val digest: String? = null,
)

/** A release that is newer than this app, as it is remembered on the phone. */
@Serializable
internal data class FoundRelease(
    val version: String,
    val notes: List<String>,
    val size: Long,
    val url: String,
    val sha256: String? = null,
)

/** The release as an update for the app of [version], or null if it isn't one. */
internal fun GitHubRelease.newerThan(version: String): FoundRelease? {
    val number = tag.removePrefix("v").removePrefix("V")
    if (draft || prerelease || !isNewer(number, version)) return null
    val file = assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) && it.url.startsWith(ReleaseFeed.FILES) && it.size in 1..MOST_BYTES }
        ?: return null
    val sha256 = file.digest?.takeIf { it.startsWith(SHA256) }?.removePrefix(SHA256)?.lowercase()
    return FoundRelease(number, notesOf(body.orEmpty()), file.size, file.url, sha256)
}

/** "1.10" is newer than "1.9". Anything that isn't numbers and dots is never newer. */
internal fun isNewer(version: String, than: String): Boolean {
    val new = numbersOf(version) ?: return false
    val old = numbersOf(than) ?: return false
    for (at in 0 until maxOf(new.size, old.size)) {
        val difference = new.getOrElse(at) { 0 } - old.getOrElse(at) { 0 }
        if (difference != 0) return difference > 0
    }
    return false
}

private fun numbersOf(version: String): List<Int>? =
    version.split('.').map { part -> part.toIntOrNull()?.takeIf { it in 0..99_999 } ?: return null }

/** The points under "What's new" in a release's text, or its first ones, without their Markdown. */
internal fun notesOf(body: String): List<String> {
    val lines = body.lines().map { it.trim() }
    val heading = lines.indexOfFirst { it.startsWith("#") && it.contains("new", ignoreCase = true) }
    val part = if (heading < 0) lines else lines.drop(heading + 1).takeWhile { !it.startsWith("#") }
    return part.filter { it.startsWith("- ") || it.startsWith("* ") }
        .map { it.drop(2).replace(LINK, "$1").replace(MARKS, "").trim() }
        .filter { it.isNotEmpty() }
        .take(MOST_NOTES)
        .map { if (it.length > LONGEST_NOTE) it.take(LONGEST_NOTE).trimEnd() + "…" else it }
}

private const val SHA256 = "sha256:"
private const val MOST_BYTES = 200L * 1024 * 1024
private const val MOST_NOTES = 6
private const val LONGEST_NOTE = 160
private val LINK = Regex("""\[([^\]]*)]\([^)]*\)""")
private val MARKS = Regex("""\*\*|__|`""")
