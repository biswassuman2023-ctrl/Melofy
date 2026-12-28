package com.opentune.app.ui.feature.about

import androidx.annotation.StringRes
import com.opentune.app.BuildConfig

/**
 * Every place About leads to, in one file.
 *
 * **When the new website is live:** put its https address in [NEW_WEBSITE], and nothing else. The
 * website row and the shared text then lead there, and About shows its privacy policy and terms.
 */
object MelofyLinks {
    /** Null until the new website, which has the legal pages, is really published. */
    val NEW_WEBSITE: String? = null

    val WEBSITE: String = NEW_WEBSITE ?: "https://melofy-two.vercel.app/"
    const val SOURCE_CODE = "https://github.com/biswassuman2023-ctrl/Melofy"
    /** The licence of Melofy itself, in the repository. The branch must be the one Melofy is published from. */
    const val LICENCE = "$SOURCE_CODE/blob/feature/playback/LICENSE"
    const val DISCORD = "https://discord.com/invite/PHuCt2A6j9"
    const val INSTAGRAM = "https://www.instagram.com/suman_x99?hvrq=aWxhMmpxbmV2cTRy"
    const val COFFEE = "https://buymeacoffee.com/sumanbiswas"

    /** Null while there is no page: About then has no row for it. */
    val PRIVACY_POLICY: String? = pageOf(NEW_WEBSITE, "privacy")
    val TERMS_OF_USE: String? = pageOf(NEW_WEBSITE, "terms")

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
        val All: List<ReleaseNotes> = emptyList()

        /** The first release has nothing to be newer than. */
        private const val FIRST_WITH_NOTES = 2

        /** The notes to show in [build]; null hides the whole section. */
        fun of(build: Int, all: List<ReleaseNotes> = All): ReleaseNotes? =
            if (build < FIRST_WITH_NOTES) null else all.firstOrNull { it.build == build && it.lines.isNotEmpty() }
    }
}
