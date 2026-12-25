package com.opentune.app.ui.feature.account

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.activity.compose.setContent
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.waitUntilDoesNotExist
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.MainActivity
import com.opentune.app.R
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.AccountProblem
import com.opentune.app.domain.model.AccountState
import com.opentune.app.domain.model.ThemeChoice
import com.opentune.app.data.sync.FakeCloud
import com.opentune.app.data.sync.SyncPhone
import com.opentune.app.domain.model.SyncState
import com.opentune.app.domain.model.SyncStatus
import com.opentune.app.domain.repository.AppearanceRepository
import com.opentune.app.domain.repository.LibrarySync
import com.opentune.app.domain.repository.UserPlaylistRepository
import com.opentune.app.testing.FakeAccounts
import com.opentune.app.testing.FakeAccounts.Companion.ROBIN
import com.opentune.app.testing.FakeAccounts.Companion.SAM
import com.opentune.app.testing.FakeGoogleSignIn
import com.opentune.app.testing.TestImageModule
import com.opentune.app.ui.openSettings
import com.opentune.app.ui.checkScreenAccessibility
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.enableScreenAccessibilityChecks
import com.opentune.app.ui.pauseScreenAccessibilityChecks
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import java.io.File
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import javax.inject.Inject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isToggleable
import com.opentune.app.domain.repository.PlayHistoryRepository
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The account in the real app's Your Melofy, over [FakeAccounts] and [FakeGoogleSignIn]. With
 * `-e melofyCapture true` (and `-e melofyTheme DARK|LIGHT`) it saves pictures to `files/captures/`.
 */
@OptIn(ExperimentalTestApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class AccountInAppTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject lateinit var accounts: FakeAccounts
    @Inject lateinit var sync: LibrarySync
    @Inject internal lateinit var cloud: FakeCloud
    @Inject lateinit var google: FakeGoogleSignIn
    @Inject lateinit var playlists: UserPlaylistRepository
    @Inject lateinit var appearance: AppearanceRepository
    @Inject lateinit var history: PlayHistoryRepository

    private val device = InstrumentationRegistry.getInstrumentation()
    private val arguments = InstrumentationRegistry.getArguments()

    @Before
    fun setUp() {
        hilt.inject()
        val theme = ThemeChoice.entries.firstOrNull { it.name == arguments.getString("melofyTheme") } ?: ThemeChoice.DARK
        runBlocking {
            appearance.update { it.copy(theme = theme) }
            playlists.create("Night Drive")
        }
        accounts.state.value = AccountState.SignedOut()
    }

    @Test
    fun signingInAndOutLeavesTheLibraryAsItWas() {
        openPanel()
        await(R.string.account_google)
        shoot("1-signed-out")
        accounts.wait = CompletableDeferred()
        press(R.string.account_google)
        await(R.string.account_signing_in)
        composeRule.onNode(hasText(string(R.string.account_signing_in)) and hasClickAction()).assertIsNotEnabled()
        shoot("2-signing-in", still = false)
        accounts.wait?.complete(Unit)
        await("Sam Rivera")
        shoot("3-signed-in")
        press("Sam Rivera")
        await(R.string.account_signed_in)
        await("Since December 2026")
        shoot("4-account")
        // Another account: Google's sheet is closed first, then used.
        google.answer = GoogleAnswer.Cancelled
        press(R.string.account_switch)
        await("sam@melofy.test")
        google.answer = FakeGoogleSignIn().answer
        accounts.next = ROBIN
        press(R.string.account_switch)
        await("robin@melofy.test")
        press(R.string.account_sign_out)
        await(R.string.account_google)
        assertEquals("only the account was touched", listOf("Night Drive"), names())
        composeRule.onNode(hasText("1 playlist", substring = true)).assertExists()
    }

    /** Settings leads to the same account: signing in, asking before deleting, Back, and signing out. */
    @Test
    fun settingsLeadsToTheAccount() {
        composeRule.openSettings(::string)
        await(R.string.account_heading)
        press(R.string.account_heading)
        await(R.string.account_google)
        press(R.string.account_google)
        await("sam@melofy.test")
        shoot("40-settings-account")
        press(R.string.account_delete)
        await(R.string.account_delete_confirm)
        Espresso.pressBack()
        await(R.string.account_sign_out)
        press(R.string.account_sign_out)
        await(R.string.account_google)
        assertEquals("only the account was touched", listOf("Night Drive"), names())
    }

    /** Home's button is the user: their picture, else their letter, else a figure. */
    @Test
    fun homeShowsWhoIsSignedIn() {
        val button = hasContentDescription(string(R.string.your_melofy)) and hasClickAction()
        composeRule.waitUntilAtLeastOneExists(button, TIMEOUT)
        shoot("30-home-signed-out")
        composeRule.runOnIdle { accounts.state.value = AccountState.SignedIn(SAM, true) }
        val named = button and hasStateDescription(composeRule.activity.getString(R.string.account_signed_in_as, "Sam Rivera"))
        composeRule.waitUntilAtLeastOneExists(named, TIMEOUT)
        shoot("31-home-letter")
        val asked = CopyOnWriteArrayList<String>()
        TestImageModule.standIn = { asked += it; portrait().path }
        try {
            composeRule.runOnIdle { accounts.state.value = AccountState.SignedIn(SAM.copy(pictureUrl = "https://lh3.googleusercontent.com/a/sam=s96-c"), true) }
            composeRule.waitUntil(TIMEOUT) { asked.isNotEmpty() }
            assertEquals("https://lh3.googleusercontent.com/a/sam=s384-c", asked.first())
            shoot("32-home-picture")
            openPanel()
            shoot("33-panel-picture")
            check()
        } finally {
            TestImageModule.standIn = { null }
        }
    }

    /** A drawn stand-in for a photograph. */
    private fun portrait() = File(device.targetContext.cacheDir, "portrait.png").also { file ->
        if (file.exists()) return@also
        val bitmap = Bitmap.createBitmap(384, 384, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        Canvas(bitmap).run {
            drawColor(0xFFE8B65A.toInt())
            drawCircle(192f, 420f, 170f, paint.apply { color = 0xFF2F5D62.toInt() })
            drawCircle(192f, 150f, 92f, paint.apply { color = 0xFF3A2A24.toInt() })
            drawCircle(192f, 172f, 74f, paint.apply { color = 0xFFC98A63.toInt() })
        }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun deletingAsksFirstAndTellsTheTruth() {
        accounts.state.value = AccountState.SignedIn(SAM, true)
        openPanel()
        press("Sam Rivera")
        await(R.string.account_signed_in)
        press(R.string.account_delete)
        await(R.string.account_delete_goes)
        shoot("5-delete")
        press(R.string.account_delete_keep)
        await(R.string.account_signed_in)
        press(R.string.account_delete)
        await(R.string.account_delete_goes)
        accounts.problem = AccountProblem.NOT_DELETED
        press(R.string.account_delete_confirm)
        await(R.string.account_note_not_deleted)
        composeRule.onNode(hasText(string(R.string.account_delete_confirm)) and hasClickAction()).assertIsEnabled()
        shoot("6-not-deleted")
        accounts.problem = null
        accounts.wait = CompletableDeferred()
        press(R.string.account_delete_confirm)
        await(R.string.account_deleting)
        // Nothing leads away while it isn't decided.
        Espresso.pressBack()
        press(R.string.dialog_close)
        await(R.string.account_deleting)
        accounts.wait?.complete(Unit)
        await(R.string.account_note_deleted)
        shoot("7-deleted")
        assertEquals(listOf("check", "delete", "delete"), accounts.asked)
        assertEquals(listOf("Night Drive"), names())
    }

    @Test
    fun whatGoesWrongIsSaidInItsPlace() {
        openPanel()
        for ((answer, note) in listOf(
            GoogleAnswer.NotOnThisPhone to R.string.account_note_play_services,
            GoogleAnswer.NoAccount to R.string.account_note_no_google,
            GoogleAnswer.Failed to R.string.account_note_google_failed,
        )) {
            google.answer = answer
            press(R.string.account_google)
            await(note)
        }
        google.answer = FakeGoogleSignIn().answer
        accounts.problem = AccountProblem.OFFLINE
        press(R.string.account_google)
        await(R.string.account_note_offline)
        shoot("8-offline")
        accounts.problem = null
        accounts.state.value = AccountState.SignedOut(ended = true)
        press(R.string.dialog_close)
        composeRule.waitUntilDoesNotExist(hasText(string(R.string.account_invite)), TIMEOUT)
        openPanel()
        await(R.string.account_ended)
        shoot("9-ended")
    }

    @Test
    fun backLeadsThroughThePanelStepByStep() {
        accounts.state.value = AccountState.SignedIn(SAM, false)
        openPanel()
        press("Sam Rivera")
        await(R.string.account_signed_in_offline)
        press(R.string.account_delete)
        await(R.string.account_delete_goes)
        Espresso.pressBack()
        await(R.string.account_signed_in_offline)
        Espresso.pressBack()
        await(R.string.your_melofy_files)
        Espresso.pressBack()
        composeRule.waitUntilDoesNotExist(hasText(string(R.string.your_melofy_files)), TIMEOUT)
    }

    /** The real synchronising over a stand-in for the cloud: what another phone saved appears, and the panel says how things stand. */
    @Test
    fun theLibraryIsSavedAndThePanelSaysSo() {
        val other = SyncPhone(device.targetContext, cloud, SAM.id, System.currentTimeMillis())
        other.create("From my tablet", "a", "b")
        other.sync()
        sync.start()
        openPanel()
        press(R.string.account_google)
        await(R.string.sync_done)
        shoot("10-saved")
        assertEquals(setOf("From my tablet", "Night Drive"), names().toSet())
        other.sync()
        assertEquals(listOf("From my tablet", "Night Drive"), other.names())
        press("Sam Rivera")
        await(R.string.sync_heading)
        await("Last saved just now")
        shoot("11-saved-account")
        other.create("Later on the tablet")
        other.sync()
        press(R.string.sync_button)
        composeRule.waitUntil(TIMEOUT) { "Later on the tablet" in names() }
        press(R.string.account_sign_out)
        await(R.string.account_google)
        assertEquals("signing out takes nothing away", 3, names().size)
        other.close()
    }

    /** Both are off until pressed; then what this phone holds is in the account, and what another one played appears. */
    @Test
    fun settingsAndHistoryAreKeptOnceTheUserSaysSo() {
        val other = SyncPhone(device.targetContext, cloud, SAM.id, System.currentTimeMillis())
        other.sync()
        other.keep(history = true)
        other.play("a", 2)
        other.sync()
        sync.start()
        openPanel()
        press(R.string.account_google)
        await(R.string.sync_done)
        press("Sam Rivera")
        await(R.string.sync_extras)
        val switch = { name: Int -> composeRule.onNode(hasText(string(name)) and isToggleable()) }
        switch(R.string.sync_history).performScrollTo().assertIsOff()
        shoot("12-extras-off")
        switch(R.string.sync_settings).performClick()
        switch(R.string.sync_history).performClick()
        composeRule.waitUntil(TIMEOUT) { cloud.setting(SAM.id, "theme") != null }
        composeRule.waitUntil(TIMEOUT) { runBlocking { history.recentlyPlayed().first().let { it is AppResult.Success && it.value.singleOrNull()?.playCount == 2 } } }
        await(R.string.sync_done)
        switch(R.string.sync_settings).assertIsOn()
        switch(R.string.sync_history).performScrollTo().assertIsOn()
        shoot("13-extras-on")
        assertEquals(runBlocking { appearance.appearance.first() }.theme.name, cloud.setting(SAM.id, "theme"))
        other.close()
    }

    @Test
    fun everyStateOfSavingHasItsWords() {
        accounts.state.value = AccountState.SignedIn(SAM, true)
        val states = listOf(
            SyncStatus(SyncState.RUNNING),
            SyncStatus(SyncState.OFFLINE, waiting = 3, lastSynced = Instant.now().minusSeconds(7_200)),
            SyncStatus(SyncState.PROBLEM, waiting = 1, lastSynced = Instant.now().minusSeconds(600)),
            SyncStatus(SyncState.PROBLEM, waiting = 1, refused = 1, lastSynced = Instant.now()),
            SyncStatus(SyncState.SYNCED, sameName = 1, othersAside = true, lastSynced = Instant.now()),
        )
        val words = listOf(R.string.sync_first, R.string.sync_offline_detail, R.string.sync_problem_detail, null, R.string.sync_aside)
        var shown by mutableStateOf(states.first())
        val theme = arguments.getString("melofyTheme")
        composeRule.activity.runOnUiThread {
            composeRule.activity.setContent {
                OpenTuneTheme(darkTheme = theme != "LIGHT") {
                    Column(Modifier.fillMaxSize().background(OpenTuneTheme.colors.solid).systemBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        SyncLine(shown)
                        SyncCard(shown, enabled = true) { }
                    }
                }
            }
        }
        states.forEachIndexed { i, state ->
            composeRule.runOnIdle { shown = state }
            words[i]?.let(::await)
            shoot("2$i-state", still = i > 0)
            if (i > 0) check()
        }
    }

    @Test
    fun everyViewPassesTheAccessibilityChecks() {
        openPanel()
        await(R.string.account_google)
        check()
        composeRule.runOnIdle { accounts.state.value = AccountState.SignedIn(SAM, true) }
        await("Sam Rivera")
        check()
        press("Sam Rivera")
        await(R.string.account_signed_in)
        check()
        press(R.string.account_delete)
        await(R.string.account_delete_goes)
        accounts.problem = AccountProblem.NOT_DELETED
        press(R.string.account_delete_confirm)
        await(R.string.account_note_not_deleted)
        check()
    }

    private fun check() {
        composeRule.waitForIdle()
        composeRule.enableScreenAccessibilityChecks()
        composeRule.checkScreenAccessibility()
        composeRule.pauseScreenAccessibilityChecks()
    }

    private fun openPanel() {
        val button = hasContentDescription(string(R.string.your_melofy)) and hasClickAction()
        composeRule.waitUntilAtLeastOneExists(button, TIMEOUT)
        composeRule.onNode(button).performClick()
        await(R.string.your_melofy_files)
    }

    private fun names() = runBlocking { (playlists.playlists().first() as AppResult.Success).value.map { it.name } }
    private fun string(@StringRes id: Int) = composeRule.activity.getString(id)
    private fun await(@StringRes id: Int) = await(string(id))
    private fun await(words: String) = composeRule.waitUntilAtLeastOneExists(hasText(words), TIMEOUT)
    private fun press(@StringRes id: Int) = if (id == R.string.dialog_close) composeRule.onNode(hasContentDescription(string(id))).performClick() else press(string(id))
    private fun press(words: String) = composeRule.onNode(hasText(words) and hasClickAction()).performScrollTo().performClick()

    private fun shoot(name: String, still: Boolean = true) {
        if (arguments.getString("melofyCapture") != "true") return
        if (still) composeRule.waitForIdle()
        Thread.sleep(700)
        val tag = arguments.getString("melofyTheme")?.lowercase() ?: "dark"
        val folder = File(device.targetContext.filesDir, "captures").apply { mkdirs() }
        File(folder, "account-$tag-$name.png").outputStream().use { device.uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    private companion object {
        const val TIMEOUT = 15_000L
    }
}
