// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.util

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.preference.PreferenceManager

object NotificationPermissionHelper {
    const val KEY_REQUESTED = "pref_notification_permission_requested"

    fun isGranted(
        context: Context,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): Boolean {
        if (sdkInt < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasRequestedBefore(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context.applicationContext)
            .getBoolean(KEY_REQUESTED, false)

    fun markRequested(context: Context) {
        PreferenceManager.getDefaultSharedPreferences(context.applicationContext)
            .edit()
            .putBoolean(KEY_REQUESTED, true)
            .apply()
    }

    fun shouldRequest(
        context: Context,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): Boolean = sdkInt >= Build.VERSION_CODES.TIRAMISU &&
        !isGranted(context, sdkInt) &&
        !hasRequestedBefore(context)
}
