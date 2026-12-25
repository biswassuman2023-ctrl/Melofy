package com.opentune.app.core.secret

import java.security.GeneralSecurityException
import java.security.ProviderException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class WithKeystoreTest {

    @Test
    fun `a key store that breaks is told as a failed lock, which everybody handles`() {
        assertThrows(GeneralSecurityException::class.java) { withKeystore { throw ProviderException("Keystore operation failed") } }
        assertEquals("fine", withKeystore { "fine" })
    }
}
