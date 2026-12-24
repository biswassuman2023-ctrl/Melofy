package com.opentune.app.ui.feature.account

import android.app.Activity
import com.opentune.app.domain.model.AccountProblem
import com.opentune.app.domain.model.AccountState
import com.opentune.app.testing.FakeAccounts
import com.opentune.app.testing.FakeAccounts.Companion.ROBIN
import com.opentune.app.testing.FakeAccounts.Companion.SAM
import com.opentune.app.testing.FakeGoogleSignIn
import com.opentune.app.testing.FakeLibrarySync
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AccountViewModelTest {

    private val accounts = FakeAccounts(AccountState.SignedOut())
    private val google = FakeGoogleSignIn()
    private val sync = FakeLibrarySync()

    /** Only passed on to the fake. Android's own can't be made in a JVM test. */
    private val activity: Activity = Class.forName("sun.misc.Unsafe").let { type ->
        val unsafe = type.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
        type.getMethod("allocateInstance", Class::class.java).invoke(unsafe, Activity::class.java) as Activity
    }

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.model() = AccountViewModel(accounts, google, sync).also { model ->
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.ui.collect { } }
    }

    @Test
    fun `signing in goes from Google to the server, one press at a time`() = runTest {
        val model = model()
        accounts.wait = CompletableDeferred()
        model.signIn(activity)
        assertEquals(AccountTask.SIGNING_IN, model.ui.value.task)
        model.signIn(activity)
        model.deleteAccount()
        accounts.wait?.complete(Unit)
        assertEquals(listOf("sign in google-token"), accounts.asked)
        assertEquals(AccountUi(AccountState.SignedIn(SAM, true)), model.ui.value)
    }

    @Test
    fun `closing Google's sheet is no error, and the server isn't asked`() = runTest {
        val model = model()
        val notes = mapOf(
            GoogleAnswer.Cancelled to null,
            GoogleAnswer.NotOnThisPhone to AccountNote.NO_PLAY_SERVICES,
            GoogleAnswer.NoAccount to AccountNote.NO_GOOGLE_ACCOUNT,
            GoogleAnswer.Failed to AccountNote.GOOGLE_FAILED,
        )
        notes.forEach { (answer, note) ->
            google.answer = answer
            model.signIn(activity)
            assertEquals(AccountUi(AccountState.SignedOut(), note = note), model.ui.value)
        }
        assertEquals(emptyList<String>(), accounts.asked)
    }

    @Test
    fun `cancelling a change of account keeps the one there is`() = runTest {
        accounts.state.value = AccountState.SignedIn(SAM, true)
        val model = model()
        google.answer = GoogleAnswer.Cancelled
        model.signIn(activity)
        assertEquals(AccountState.SignedIn(SAM, true), model.ui.value.state)
        google.answer = FakeGoogleSignIn().answer
        accounts.next = ROBIN
        model.signIn(activity)
        assertEquals(AccountState.SignedIn(ROBIN, true), model.ui.value.state)
    }

    @Test
    fun `a deletion that failed is told as such, and only a real one as done`() = runTest {
        accounts.state.value = AccountState.SignedIn(SAM, true)
        val model = model()
        for (problem in listOf(AccountProblem.NOT_DELETED, AccountProblem.OFFLINE, AccountProblem.UNSURE_DELETED)) {
            accounts.problem = problem
            model.deleteAccount()
            assertEquals(problem.name, model.ui.value.note?.name)
            assertEquals(AccountState.SignedIn(SAM, true), model.ui.value.state)
        }
        assertEquals(0, google.forgotten)
        accounts.problem = null
        model.deleteAccount()
        assertEquals(AccountUi(AccountState.SignedOut(), note = AccountNote.DELETED), model.ui.value)
        assertEquals(1, google.forgotten)
    }

    @Test
    fun `opening the panel asks quietly, and signing out forgets Google's choice`() = runTest {
        accounts.state.value = AccountState.SignedIn(SAM, false)
        accounts.problem = AccountProblem.OFFLINE
        val model = model()
        model.opened()
        assertEquals(listOf("check"), accounts.asked)
        assertEquals("and looks for news of the library", 1, sync.asked)
        assertNull(model.ui.value.note)
        accounts.problem = null
        model.signOut()
        assertEquals(AccountUi(AccountState.SignedOut()), model.ui.value)
        assertEquals(1, google.forgotten)
    }

    @Test
    fun `the nonce is hashed the way the server compares it`() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", CredentialManagerGoogleSignIn.hashed("abc"))
    }
}
