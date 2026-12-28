package com.opentune.app.ui.feature.about

import androidx.annotation.StringRes
import com.opentune.app.BuildConfig

/**
 * Every place About leads to, in one file.
 *
 * **To publish a privacy policy or terms of use:** put its https address in [PRIVACY_POLICY] or
 * [TERMS_OF_USE]. Until then About has no row for it.
 */
object MelofyLinks {
    const val WEBSITE = "https://melofy-two.vercel.app/"
    const val SOURCE_CODE = "https://github.com/biswassuman2023-ctrl/Melofy"
    /** The licence of Melofy itself, in the repository. The branch must be the one Melofy is published from. */
    const val LICENCE = "$SOURCE_CODE/blob/feature/playback/LICENSE"
    const val DISCORD = "https://discord.com/invite/PHuCt2A6j9"
    const val INSTAGRAM = "https://www.instagram.com/suman_x99?hvrq=aWxhMmpxbmV2cTRy"
    const val COFFEE = "https://buymeacoffee.com/sumanbiswas"

    val PRIVACY_POLICY: String? = null
    val TERMS_OF_USE: String? = null

    const val DEVELOPER = "Suman Biswas"
    const val EMAIL = "contact.melofy.app@gmail.com"
    const val UPI_ID = "biswassuman8597@okaxis"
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
