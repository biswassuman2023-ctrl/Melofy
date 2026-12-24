package com.opentune.app.provider.opensubsonic

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.core.secret.KeystoreSecretBox
import java.security.GeneralSecurityException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith

/** The real lock, with the phone's own key store. */
@RunWith(AndroidJUnit4::class)
class KeystoreSecretBoxTest {

    private val secret = "a password".toByteArray()

    @Test
    fun whatIsLockedCanBeUnlockedByAnotherBoxButNotRead() {
        val locked = KeystoreSecretBox().lock(secret)
        assertArrayEquals(secret, KeystoreSecretBox().unlock(locked))
        assertFalse("a password" in locked.toString(Charsets.ISO_8859_1))
        assertFalse("never the same twice", locked.contentEquals(KeystoreSecretBox().lock(secret)))
    }

    @Test
    fun aChangedOrForeignFileIsRefused() {
        val box = KeystoreSecretBox()
        val changed = box.lock(secret).also { it[it.lastIndex] = (it.last() + 1).toByte() }
        listOf(changed, ByteArray(0), byteArrayOf(5), "nonsense".toByteArray()).forEach {
            assertThrows(GeneralSecurityException::class.java) { box.unlock(it) }
        }
    }
}
