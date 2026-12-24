package com.opentune.app

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * Takes a link shared from another app and hands it to the one [MainActivity], in Melofy's own task.
 * Without it Android would open a second Melofy inside the app the link came from. It shows nothing.
 */
class ShareActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = intent.takeIf { it.action == Intent.ACTION_SEND }?.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
        if (!text.isNullOrBlank()) {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .setAction(Intent.ACTION_SEND)
                    .putExtra(Intent.EXTRA_TEXT, text.take(LONGEST))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            )
        }
        finish()
    }

    internal companion object {
        const val LONGEST = 4_000
    }
}
