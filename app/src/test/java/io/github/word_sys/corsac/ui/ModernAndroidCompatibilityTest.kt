// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui

import android.Manifest
import android.content.Context
import android.os.Build
import android.view.WindowManager
import androidx.preference.PreferenceManager
import io.github.word_sys.corsac.engine.FullscreenManager
import io.github.word_sys.corsac.tabs.PrivateBrowsingNotification
import io.github.word_sys.corsac.util.NotificationPermissionHelper
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class ModernAndroidCompatibilityTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit()
    }

    @Test
    fun allManifestComponentsDeclareExplicitExportedAttribute() {
        val candidates = listOf(
            File("src/main/AndroidManifest.xml"),
            File("app/src/main/AndroidManifest.xml"),
        )
        val manifestFile = candidates.firstOrNull { it.isFile }
            ?: error("Could not locate AndroidManifest.xml")

        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val doc = factory.newDocumentBuilder().parse(manifestFile)
        val androidNs = "http://schemas.android.com/apk/res/android"
        val tags = listOf("activity", "service", "receiver", "provider")

        var count = 0
        for (tag in tags) {
            val nodes = doc.getElementsByTagName(tag)
            for (i in 0 until nodes.length) {
                val elem = nodes.item(i)
                val name = elem.attributes.getNamedItemNS(androidNs, "name")?.nodeValue
                val exported = elem.attributes.getNamedItemNS(androidNs, "exported")?.nodeValue
                assertNotNull("Component <$tag name='$name'> missing android:exported", exported)
                assertTrue(
                    "Component <$tag name='$name'> invalid android:exported='$exported'",
                    exported == "true" || exported == "false",
                )
                count++
            }
        }
        assertTrue("Expected manifest components to be checked", count >= 8)
    }

    @Test
    fun notificationPermissionHelperRespectsApi23DefaultGrant() {
        assertTrue(NotificationPermissionHelper.isGranted(context, sdkInt = Build.VERSION_CODES.M))
        assertFalse(NotificationPermissionHelper.shouldRequest(context, sdkInt = Build.VERSION_CODES.M))
    }

    @Test
    @Config(sdk = [33])
    fun notificationPermissionHelperPromptsOnceOnApi33WhenDenied() {
        assertFalse(NotificationPermissionHelper.isGranted(context, sdkInt = Build.VERSION_CODES.TIRAMISU))
        assertTrue(NotificationPermissionHelper.shouldRequest(context, sdkInt = Build.VERSION_CODES.TIRAMISU))
        NotificationPermissionHelper.markRequested(context)
        assertTrue(NotificationPermissionHelper.hasRequestedBefore(context))
        assertFalse(NotificationPermissionHelper.shouldRequest(context, sdkInt = Build.VERSION_CODES.TIRAMISU))
    }

    @Test
    fun fullscreenManagerHandlesApi23SafelyWithoutCutoutApi() {
        val controller = Robolectric.buildActivity(androidx.appcompat.app.AppCompatActivity::class.java).setup()
        val activity = controller.get()
        val manager = FullscreenManager(activity)

        manager.onFullScreenChanged(true)
        assertTrue(manager.isFullscreen)
        manager.onFullScreenChanged(false)
        assertFalse(manager.isFullscreen)
        controller.pause().stop().destroy()
    }

    @Test
    @Config(sdk = [28])
    fun fullscreenManagerAppliesAndRestoresShortEdgesCutoutModeOnApi28Plus() {
        val controller = Robolectric.buildActivity(androidx.appcompat.app.AppCompatActivity::class.java).setup()
        val activity = controller.get()
        val initialMode = activity.window.attributes.layoutInDisplayCutoutMode
        val manager = FullscreenManager(activity)

        manager.onFullScreenChanged(true)
        assertEquals(
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES,
            activity.window.attributes.layoutInDisplayCutoutMode,
        )

        manager.onFullScreenChanged(false)
        assertEquals(initialMode, activity.window.attributes.layoutInDisplayCutoutMode)
        controller.pause().stop().destroy()
    }

    @Test
    @Config(sdk = [31])
    fun privateBrowsingNotificationUsesImmutablePendingIntentOnApi31Plus() {
        PrivateBrowsingNotification.show(context, privateTabCount = 1)
        PrivateBrowsingNotification.cancel(context)
    }

    @Test
    @Config(sdk = [33])
    fun notificationPermissionConstantMatchesPostNotificationsOnApi33() {
        assertEquals("android.permission.POST_NOTIFICATIONS", Manifest.permission.POST_NOTIFICATIONS)
        assertFalse(NotificationPermissionHelper.isGranted(context, sdkInt = Build.VERSION_CODES.TIRAMISU))
    }
}
