// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.util

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent

object DeviceLockHelper {
    fun isDeviceSecure(context: Context): Boolean {
        val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        return keyguard?.isDeviceSecure == true
    }

    @Suppress("DEPRECATION")
    fun createConfirmCredentialIntent(
        context: Context,
        title: CharSequence,
        description: CharSequence? = null,
    ): Intent? {
        val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            ?: return null
        if (!keyguard.isDeviceSecure) return null
        // Using API-23 KeyguardManager avoids adding androidx.biometric / Play dependencies.
        return keyguard.createConfirmDeviceCredentialIntent(title, description)
    }

    fun shouldRequireUnlock(
        lockPrefEnabled: Boolean,
        isDeviceSecure: Boolean,
        isUnlockedInSession: Boolean,
    ): Boolean = lockPrefEnabled && isDeviceSecure && !isUnlockedInSession
}

class PrivateLockGate(
    private val lockEnabledProvider: () -> Boolean,
    private val isDeviceSecureProvider: () -> Boolean,
) {
    @Volatile
    private var unlocked: Boolean = false

    fun needsUnlock(): Boolean = DeviceLockHelper.shouldRequireUnlock(
        lockPrefEnabled = lockEnabledProvider(),
        isDeviceSecure = isDeviceSecureProvider(),
        isUnlockedInSession = unlocked,
    )

    fun markUnlocked() {
        unlocked = true
    }

    fun lock() {
        unlocked = false
    }
}
