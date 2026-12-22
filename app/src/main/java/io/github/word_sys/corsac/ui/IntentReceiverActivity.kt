// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import io.github.word_sys.corsac.ui.customtabs.CustomTabActivity

class IntentReceiverActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val incoming = intent
        if (incoming != null) {
            val target = Intent(incoming)
            if (CustomTabActivity.isCustomTabIntent(incoming)) {
                target.setClass(this, CustomTabActivity::class.java)
            } else {
                target.setClass(this, BrowserActivity::class.java)
                target.flags = (incoming.flags and Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS.inv()) or
                    Intent.FLAG_ACTIVITY_NEW_TASK
            }
            startActivity(target)
        }
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}
