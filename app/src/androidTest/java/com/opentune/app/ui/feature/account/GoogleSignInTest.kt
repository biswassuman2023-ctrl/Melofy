package com.opentune.app.ui.feature.account

import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.core.config.AccountConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeFalse
import org.junit.Test
import org.junit.runner.RunWith

/** Android's real Credential Manager on a phone without Google Play services. Skipped where they are: a sheet would open. */
@RunWith(AndroidJUnit4::class)
class GoogleSignInTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun withoutGooglePlayServicesItSaysSoAndDoesNotCrash() {
        assumeFalse("needs a phone without Google Play services", hasPlayServices())
        val google = CredentialManagerGoogleSignIn(context, AccountConfig("https://p.test", "k", "client.apps.googleusercontent.com"))
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            lateinit var activity: ComponentActivity
            scenario.onActivity { activity = it }
            val answer = runBlocking { withTimeout(20_000) { async(Dispatchers.Main) { google.ask(activity) }.await() } }
            assertEquals(GoogleAnswer.NotOnThisPhone, answer)
            runBlocking { withTimeout(20_000) { google.forget() } }
        }
    }

    private fun hasPlayServices() = try {
        context.packageManager.getPackageInfo("com.google.android.gms", 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }
}
