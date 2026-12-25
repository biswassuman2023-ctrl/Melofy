package com.opentune.app.core.secret

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject

/** Locks and unlocks what must not be readable on disk. Both throw [GeneralSecurityException] when they can't. */
internal interface SecretBox {
    fun lock(plain: ByteArray): ByteArray
    fun unlock(locked: ByteArray): ByteArray
}

/**
 * AES-GCM with a key that Android keeps in its own key store: it never leaves the phone, not even
 * in a backup, so a copied file is of no use elsewhere.
 */
internal class KeystoreSecretBox @Inject constructor() : SecretBox {

    override fun lock(plain: ByteArray): ByteArray = withKeystore {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        byteArrayOf(cipher.iv.size.toByte()) + cipher.iv + cipher.doFinal(plain)
    }

    override fun unlock(locked: ByteArray): ByteArray = withKeystore {
        val ivSize = locked.firstOrNull()?.toInt() ?: 0
        if (ivSize !in 1 until locked.size) throw GeneralSecurityException("Not locked by this box")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, locked, 1, ivSize))
        cipher.doFinal(locked, 1 + ivSize, locked.size - 1 - ivSize)
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(STORE).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).run {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
            generateKey()
        }
    }

    private companion object {
        const val STORE = "AndroidKeyStore"
        /** Named for its first use. Another name would make saved sign-ins unreadable. */
        const val ALIAS = "melofy-music-server"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val TAG_BITS = 128
    }
}

/** Some phones' key stores fail with a [ProviderException], which nobody expects of a lock; it is told like any other failure. */
internal inline fun <T> withKeystore(work: () -> T): T = try {
    work()
} catch (e: ProviderException) {
    throw GeneralSecurityException("The phone's key store failed", e)
}
