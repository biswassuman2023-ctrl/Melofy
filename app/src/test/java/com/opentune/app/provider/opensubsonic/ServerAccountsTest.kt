package com.opentune.app.provider.opensubsonic

import com.opentune.app.core.secret.SecretBox
import java.io.File
import java.security.GeneralSecurityException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Not encryption: only enough to see that the file isn't what went in. */
internal class FlippingBox : SecretBox {
    var broken = false

    override fun lock(plain: ByteArray) = flip(plain)
    override fun unlock(locked: ByteArray) = flip(locked)

    private fun flip(bytes: ByteArray): ByteArray {
        if (broken) throw GeneralSecurityException("test")
        return ByteArray(bytes.size) { (bytes[it].toInt() xor 0x5a).toByte() }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ServerAccountsTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val box = FlippingBox()
    private val file by lazy { File(folder.root, "inside/music-server") }
    private val account = ServerAccount("https://music.test", "sam", "sesame")

    private fun TestScope.accounts() = ServerAccounts(file, box, UnconfinedTestDispatcher(testScheduler))

    @Test
    fun `a saved sign-in is there again after a restart, and not readable in its file`() = runTest {
        assertNull(accounts().current())
        assertTrue(accounts().save(account))
        assertEquals(account, accounts().current())
        val text = file.readText(Charsets.ISO_8859_1)
        assertFalse(listOf("sesame", "sam", "music.test").any { it in text })
    }

    @Test
    fun `a sign-in that can't be unlocked or read is no sign-in`() = runTest {
        accounts().save(account)
        box.broken = true
        assertNull(accounts().current())
        box.broken = false
        file.writeText("nonsense")
        assertNull(accounts().current())
    }

    @Test
    fun `what can't be locked isn't kept, and the old sign-in stays`() = runTest {
        val accounts = accounts()
        accounts.save(account)
        box.broken = true
        assertFalse(accounts.save(account.copy(username = "kim")))
        assertEquals(account, accounts.account.first())
    }

    @Test
    fun `forgetting deletes the file`() = runTest {
        val accounts = accounts()
        accounts.save(account)
        accounts.forget()
        assertNull(accounts.current())
        assertFalse(file.exists())
    }

    @Test
    fun `the key names the server and the user, and printing never shows the password`() {
        assertEquals(account.key, account.copy(password = "other").key)
        assertNotEquals(account.key, account.copy(username = "kim").key)
        assertNotEquals(account.key, account.copy(address = "https://other.test").key)
        assertFalse("sesame" in account.toString())
    }

    @Test
    fun `addresses are read as people write them`() {
        fun good(typed: String) = (readServerAddress(typed) as ServerAddress.Good).address
        assertEquals("https://music.test", good(" Music.test/ "))
        assertEquals("https://music.test:4533/navidrome", good("https://music.test:4533/navidrome/"))
        assertEquals("https://music.test", good("https://music.test:443"))
        assertEquals("https://192.168.1.4:4533", good("192.168.1.4:4533"))
        assertEquals(ServerAddress.NotSecure, readServerAddress("http://music.test"))
        listOf("", "  ", "two words", "ftp://music.test", "https://", "https://me:secret@music.test", "https://music.test/?a=b", "https://music.test/#x")
            .forEach { assertEquals(it, ServerAddress.Bad, readServerAddress(it)) }
    }
}
