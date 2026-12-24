package com.opentune.app.ui.feature.account

import android.app.Activity
import android.content.Context
import android.util.Base64
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.ClearCredentialException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.opentune.app.core.config.AccountConfig
import com.opentune.app.domain.model.GoogleIdentity
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.MessageDigest
import java.security.SecureRandom
import javax.inject.Inject

/** Google's own sheet, where the user picks an account. Melofy never sees a password. */
interface GoogleSignIn {
    suspend fun ask(activity: Activity): GoogleAnswer

    /** So that Google asks again next time instead of going on with the last account. */
    suspend fun forget()
}

sealed interface GoogleAnswer {
    class Chosen(val identity: GoogleIdentity) : GoogleAnswer
    data object Cancelled : GoogleAnswer

    /** This phone has no Google Play services, or ones that are switched off or too old. */
    data object NotOnThisPhone : GoogleAnswer

    /** No Google account could be used. */
    data object NoAccount : GoogleAnswer
    data object Failed : GoogleAnswer
}

/** Android's Credential Manager, with Google's option for a "Continue with Google" button. */
class CredentialManagerGoogleSignIn @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val config: AccountConfig,
) : GoogleSignIn {

    override suspend fun ask(activity: Activity): GoogleAnswer {
        // Google signs the hash into its answer; only the server is told what it is the hash of.
        val nonce = Base64.encodeToString(ByteArray(NONCE_BYTES).also { SecureRandom().nextBytes(it) }, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val option = GetSignInWithGoogleOption.Builder(config.googleClientId).setNonce(hashed(nonce)).build()
        return try {
            val credential = CredentialManager.create(activity)
                .getCredential(activity, GetCredentialRequest.Builder().addCredentialOption(option).build())
                .credential
            if (credential is CustomCredential && credential.type in GOOGLE_TYPES) {
                GoogleAnswer.Chosen(GoogleIdentity(GoogleIdTokenCredential.createFrom(credential.data).idToken, nonce))
            } else {
                GoogleAnswer.Failed
            }
        } catch (_: GetCredentialCancellationException) {
            GoogleAnswer.Cancelled
        } catch (_: GetCredentialProviderConfigurationException) {
            GoogleAnswer.NotOnThisPhone
        } catch (_: GetCredentialUnsupportedException) {
            GoogleAnswer.NotOnThisPhone
        } catch (_: NoCredentialException) {
            GoogleAnswer.NoAccount
        } catch (_: GetCredentialException) {
            GoogleAnswer.Failed
        } catch (_: GoogleIdTokenParsingException) {
            GoogleAnswer.Failed
        }
    }

    override suspend fun forget() {
        try {
            CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
        } catch (_: ClearCredentialException) {
            // Nothing of Google's is kept by Melofy, so there is nothing more to do.
        }
    }

    internal companion object {
        private const val NONCE_BYTES = 32
        private val GOOGLE_TYPES = setOf(
            GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL,
            GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_SIWG_CREDENTIAL,
        )

        /** SHA-256 in lower-case hexadecimal, as Supabase compares it. */
        fun hashed(nonce: String): String =
            MessageDigest.getInstance("SHA-256").digest(nonce.toByteArray()).joinToString("") { "%02x".format(it) }
    }
}
