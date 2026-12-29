package com.opentune.app.ui.feature.about

import androidx.annotation.StringRes
import com.opentune.app.BuildConfig
import com.opentune.app.R

/**
 * Every place About leads to, in one file.
 *
 * **If the website moves:** change [WEBSITE] here and `about_website_detail` in `strings.xml`. The
 * shared text, the privacy policy and the terms follow.
 */
object MelofyLinks {
    const val WEBSITE = "https://melofy-website.vercel.app"
    const val SOURCE_CODE = "https://github.com/biswassuman2023-ctrl/Melofy"
    /** The licence of Melofy itself, at the first release's tag: it opens once `v1.0` is on GitHub. */
    const val LICENCE = "$SOURCE_CODE/blob/v1.0/LICENSE"
    const val DISCORD = "https://discord.com/invite/PHuCt2A6j9"
    const val INSTAGRAM = "https://www.instagram.com/suman_x99?hvrq=aWxhMmpxbmV2cTRy"
    const val COFFEE = "https://buymeacoffee.com/sumanbiswas"

    /** Null while there is no page: About then has no row for it. */
    val PRIVACY_POLICY: String? = pageOf(WEBSITE, "privacy")
    val TERMS_OF_USE: String? = pageOf(WEBSITE, "terms")

    const val DEVELOPER = "Suman Biswas"
    const val EMAIL = "contact.melofy.app@gmail.com"
    const val UPI_ID = "biswassuman8597@okaxis"

    internal fun pageOf(website: String?, page: String): String? = website?.let { "${it.trimEnd('/')}/$page" }
}

/** This very build, as Gradle made it. */
data class MelofyBuild(
    val version: String = BuildConfig.VERSION_NAME,
    val number: Int = BuildConfig.VERSION_CODE,
    val channel: String = BuildConfig.RELEASE_CHANNEL,
)

/**
 * What a release brought, as short lines. **For the next update:** raise `versionCode` in
 * `app/build.gradle.kts`, write the lines in `strings.xml`, and add them to [All] under that number.
 */
data class ReleaseNotes(val build: Int, @param:StringRes val lines: List<Int>) {
    companion object {
        val All: List<ReleaseNotes> = listOf(ReleaseNotes(2, listOf(R.string.notes_1_1_updates)))

        /** The first release has nothing to be newer than. */
        private const val FIRST_WITH_NOTES = 2

        /** The notes to show in [build]; null hides the whole section. */
        fun of(build: Int, all: List<ReleaseNotes> = All): ReleaseNotes? =
            if (build < FIRST_WITH_NOTES) null else all.firstOrNull { it.build == build && it.lines.isNotEmpty() }
    }
}
