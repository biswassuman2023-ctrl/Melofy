package com.opentune.app.ui.feature.about

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

/** What About asks other apps to do. Each says whether an app took it; none says how it ended there. */
interface OtherApps {
    fun open(address: String): Boolean
    fun write(subject: String, body: String): Boolean
    fun pay(): Boolean
    fun share(title: String, text: String): Boolean
}

class AndroidOtherApps(private val context: Context) : OtherApps {
    override fun open(address: String) = start(webIntent(address))
    override fun write(subject: String, body: String) = start(mailIntent(subject, body))
    override fun pay() = start(upiIntent())
    override fun share(title: String, text: String) = start(Intent.createChooser(shareIntent(title, text), null))

    /** A phone without such an app, or one whose app refuses, answers with an exception. */
    private fun start(intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}

internal fun webIntent(address: String) = Intent(Intent.ACTION_VIEW, Uri.parse(address)).addCategory(Intent.CATEGORY_BROWSABLE)

/** Only email apps answer `mailto:`. The words are in the address, because some of them read nothing else. */
internal fun mailIntent(subject: String, body: String) =
    Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${MelofyLinks.EMAIL}?subject=${Uri.encode(subject)}&body=${Uri.encode(body)}"))

/**
 * Opens a payment app at Melofy's UPI ID, with no amount: the user types it and confirms there. What
 * the app answers isn't asked for, so nothing here may ever say that a payment was made. The @ stays
 * as it is, because not every payment app reads it encoded.
 */
internal fun upiIntent() =
    Intent(Intent.ACTION_VIEW, Uri.parse("upi://pay?pa=${MelofyLinks.UPI_ID}&pn=${Uri.encode(MelofyLinks.DEVELOPER)}&cu=INR"))

internal fun shareIntent(title: String, text: String) =
    Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, title).putExtra(Intent.EXTRA_TEXT, text)
