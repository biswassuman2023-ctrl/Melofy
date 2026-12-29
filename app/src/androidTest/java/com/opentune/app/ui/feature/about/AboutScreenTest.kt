package com.opentune.app.ui.feature.about

import android.app.Instrumentation
import android.content.ClipboardManager
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.then
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.BuildConfig
import com.opentune.app.R
import com.opentune.app.ui.theme.EffectsPolicy
import com.opentune.app.ui.theme.OpenTuneTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** About: every row asks Android for the right thing. What is asked is caught on its way, so no other app opens. */
class AboutScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val asked = mutableListOf<Intent>()
    private var licences = 0
    private var catcher: Instrumentation.ActivityMonitor? = null

    @After
    fun tearDown() {
        catcher?.let(instrumentation::removeMonitor)
    }

    @Test
    fun itSaysWhatMelofyIsAndWhichBuildThisIs() {
        show()
        listOf(text(R.string.app_name), "Developed by Suman Biswas", text(R.string.about_tagline), text(R.string.about_description)).forEach {
            composeRule.onAllNodesWithText(it)[0].performScrollTo().assertIsDisplayed()
        }
        for (value in listOf(BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE.toString(), BuildConfig.RELEASE_CHANNEL)) {
            composeRule.onNodeWithText(value).performScrollTo().assertIsDisplayed()
        }
        composeRule.onNodeWithText(text(R.string.about_whats_new)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.notes_1_1_updates)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun everyLinkOpensItsOwnAddress() {
        show()
        listOf(
            R.string.about_discord to "https://discord.com/invite/PHuCt2A6j9",
            R.string.about_instagram to "https://www.instagram.com/suman_x99?hvrq=aWxhMmpxbmV2cTRy",
            R.string.about_coffee to "https://buymeacoffee.com/sumanbiswas",
            R.string.about_website to "https://melofy-website.vercel.app",
            R.string.about_source to "https://github.com/biswassuman2023-ctrl/Melofy",
            R.string.about_licence to "https://github.com/biswassuman2023-ctrl/Melofy/blob/v1.0/LICENSE",
        ).forEach { (row, address) ->
            press(row)
            assertEquals(Intent.ACTION_VIEW, asked.last().action)
            assertEquals(address, asked.last().dataString)
        }
        press(R.string.about_licences)
        assertEquals(1, licences)
    }

    @Test
    fun emailsAreAddressedAndABugReportNamesThisBuild() {
        show()
        for (row in listOf(R.string.about_bug, R.string.about_feedback, R.string.about_help)) {
            press(row)
            assertEquals(Intent.ACTION_SENDTO, asked.last().action)
            assertTrue(asked.last().dataString!!.startsWith("mailto:contact.melofy.app@gmail.com?subject=Melofy%3A%20"))
        }
        assertTrue(android.net.Uri.decode(asked.first().dataString).contains("Melofy ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}, "))
    }

    @Test
    fun sharingSendsMelofysNameWordsAndWebsite() {
        show()
        press(R.string.about_share)
        assertEquals(Intent.ACTION_CHOOSER, asked.last().action)
        @Suppress("DEPRECATION") val sent = asked.last().getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        val words = sent.getStringExtra(Intent.EXTRA_TEXT)!!
        assertEquals("text/plain", sent.type)
        assertTrue(words, words.startsWith("Melofy\nImmersive Music. Limitless Experience.\n") && words.endsWith("\n${MelofyLinks.WEBSITE}"))
    }

    @Test
    fun upiOpensWithoutAnAmountAndTheIdCanBeCopied() {
        show()
        press(R.string.about_upi_open)
        val upi = asked.single().data!!
        assertEquals("upi://pay?pa=biswassuman8597@okaxis&pn=Suman%20Biswas&cu=INR", upi.toString())
        assertEquals(null, upi.getQueryParameter("am"))
        composeRule.onNode(hasContentDescription(text(R.string.about_upi_copy_spoken))).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.about_copied)).assertIsDisplayed()
        composeRule.runOnUiThread {
            val clip = composeRule.activity.getSystemService(ClipboardManager::class.java).primaryClip
            assertEquals("biswassuman8597@okaxis", clip!!.getItemAt(0).text.toString())
        }
    }

    @Test
    fun aPhoneWithoutTheRightAppsIsTold() {
        show(apps = Nobody)
        for ((row, words) in listOf(
            R.string.about_discord to text(R.string.about_cannot_open),
            R.string.about_upi_open to text(R.string.about_no_upi),
            R.string.about_bug to composeRule.activity.getString(R.string.about_no_mail, MelofyLinks.EMAIL),
        )) {
            press(row)
            composeRule.onNodeWithText(words).assertIsDisplayed()
        }
    }

    @Test
    fun theLegalPagesAreThereOnceTheyArePublished() {
        show()
        composeRule.onNodeWithText(text(R.string.about_licences)).performScrollTo().assertIsDisplayed()
        for ((row, page) in listOf(R.string.about_privacy to MelofyLinks.PRIVACY_POLICY, R.string.about_terms to MelofyLinks.TERMS_OF_USE)) {
            if (page == null) {
                composeRule.onAllNodesWithText(text(row)).assertCountEquals(0)
            } else {
                press(row)
                assertEquals(page, asked.last().dataString)
            }
        }
    }

    @Test
    fun withVeryLargeTextAndOnItsSideEverythingCanStillBeReached() {
        show(
            size = DeviceConfigurationOverride.FontScale(2f) then DeviceConfigurationOverride.ForcedSize(DpSize(780.dp, 360.dp)),
            effects = EffectsPolicy(lessMotion = true, solidPanels = true),
            dark = false,
        )
        for (row in listOf(R.string.about_discord, R.string.about_coffee, R.string.about_upi_open, R.string.about_bug, R.string.about_share, R.string.about_licences)) {
            composeRule.onNodeWithText(text(row)).performScrollTo().assertIsDisplayed().assertHasClickAction()
        }
    }

    @Test
    fun aLicenceCanBeReadOrSaysThatItCannot() {
        val part = OpenSourceParts.first { it.id == "innertubex" }
        val words = composeRule.activity.assets.open("licences/${part.licence.file}").bufferedReader().use { it.readText() }
        composeRule.setContent { OpenTuneTheme { LicenceContent(part, words, PaddingValues(), {}, Nobody) } }
        composeRule.onNodeWithText("Everyone is permitted to copy and distribute verbatim copies", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun theNoticesInsideGooglesLibrariesCanBeReadToTheirEnd() {
        val part = OpenSourceParts.first { it.id == "play-services" }
        val words = composeRule.activity.assets.open("licences/${part.licence.file}").bufferedReader().use { it.readText() }
        composeRule.setContent { OpenTuneTheme { LicenceContent(part, words, PaddingValues(), {}, Nobody) } }
        val last = paragraphsOf(words).last()
        composeRule.waitUntil(20_000) { composeRule.onAllNodesWithText(last).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onAllNodesWithText(last)[0].performScrollTo().assertIsDisplayed()
    }

    private object Nobody : OtherApps {
        override fun open(address: String) = false
        override fun write(subject: String, body: String) = false
        override fun pay() = false
        override fun share(title: String, text: String) = false
    }

    private fun show(
        apps: OtherApps = AndroidOtherApps(composeRule.activity),
        size: DeviceConfigurationOverride? = null,
        effects: EffectsPolicy = EffectsPolicy(),
        dark: Boolean = true,
    ) {
        catcher = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult {
                asked += intent
                return Instrumentation.ActivityResult(0, null)
            }
        }.also(instrumentation::addMonitor)
        composeRule.setContent {
            OpenTuneTheme(darkTheme = dark, effects = effects) {
                val page = @androidx.compose.runtime.Composable { AboutContent(MelofyBuild(), PaddingValues(), {}, { licences++ }, apps) }
                if (size == null) page() else DeviceConfigurationOverride(size) { page() }
            }
        }
    }

    private fun press(id: Int) {
        composeRule.onNodeWithText(text(id)).performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    private fun text(id: Int) = composeRule.activity.getString(id)
}
