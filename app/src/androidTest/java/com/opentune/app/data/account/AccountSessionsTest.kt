package com.opentune.app.data.account

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.core.secret.KeystoreSecretBox
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The sign-in on a real disk, locked with the phone's real key store. */
@RunWith(AndroidJUnit4::class)
class AccountSessionsTest {

    private val folder = File(InstrumentationRegistry.getInstrumentation().targetContext.noBackupFilesDir, "test-${UUID.randomUUID()}")
    private val file = File(folder, "account")
    private fun sessions() = AccountSessions(file, KeystoreSecretBox(), Dispatchers.IO)

    @After
    fun tearDown() {
        folder.deleteRecursively()
    }

    @Test
    fun aSignInIsThereAfterARestartAndUnreadableInItsFile() = runBlocking {
        assertNull(sessions().read())
        assertTrue(sessions().save(AccountSession("https://p.test", "the-access", "the-refresh", 42, SavedUser("id", "Sam Rivera", "sam@melofy.test"))))
        val back = checkNotNull(sessions().read())
        assertEquals(listOf("the-access", "the-refresh", "id", "Sam Rivera"), listOf(back.accessToken, back.refreshToken, back.user.id, back.user.name))
        val text = file.readText(Charsets.ISO_8859_1)
        listOf("the-access", "the-refresh", "Sam", "melofy.test").forEach { assertFalse(it, it in text) }
        assertEquals("no copy is left beside it", listOf("account"), folder.list()?.toList())
        sessions().forget()
        assertNull(sessions().read())
        assertFalse(file.exists())
    }

    @Test
    fun aFileThatWasChangedCountsAsNoSignIn() = runBlocking {
        sessions().save(AccountSession("https://p.test", "a", "r", 42, SavedUser("id")))
        file.writeBytes(file.readBytes().also { it[it.lastIndex] = (it.last() + 1).toByte() })
        assertNull(sessions().read())
        file.writeText("nonsense")
        assertNull(sessions().read())
    }
}
