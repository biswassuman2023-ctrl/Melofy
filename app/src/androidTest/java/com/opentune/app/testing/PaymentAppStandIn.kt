package com.opentune.app.testing

import android.app.Activity
import android.os.Bundle
import android.widget.TextView

/** Shows what a payment app would be asked, and does nothing with it. It runs in the test APK's own process. */
class PaymentAppStandIn : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val asked = intent.data
        setContentView(
            TextView(this).apply {
                textSize = 20f
                setPadding(60, 300, 60, 60)
                // No Kotlin library here: in the test APK it is left out, because the app has it.
                text = StringBuilder()
                    .append("pa = ").append(asked?.getQueryParameter("pa"))
                    .append("\npn = ").append(asked?.getQueryParameter("pn"))
                    .append("\ncu = ").append(asked?.getQueryParameter("cu"))
                    .append("\nam = ").append(asked?.getQueryParameter("am"))
            },
        )
    }
}
