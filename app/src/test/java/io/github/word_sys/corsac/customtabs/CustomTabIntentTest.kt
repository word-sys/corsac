// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.customtabs

import android.app.Application
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.os.Parcel
import android.util.SparseArray
import androidx.core.graphics.ColorUtils
import io.github.word_sys.corsac.ui.customtabs.CustomTabActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23], application = Application::class)
class CustomTabIntentTest {
    @Test
    fun detectsCustomTabIntentOnlyForSessionExtraWithValidHttpOrHttpsUri() {
        val token = Binder()
        val withToken = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/path")).apply {
            putExtras(Bundle().apply { putBinder(CustomTabActivity.EXTRA_SESSION, token) })
        }
        val withNullToken = Intent(Intent.ACTION_VIEW, Uri.parse("http://example.org/")).apply {
            putExtras(Bundle().apply { putBinder(CustomTabActivity.EXTRA_SESSION, null) })
        }
        val withoutSession = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/"))

        assertTrue(CustomTabActivity.isCustomTabIntent(withToken))
        val parsedWithToken = CustomTabActivity.parseCustomTabIntent(withToken, isDarkMode = false)
        assertNotNull(parsedWithToken)
        assertEquals("https://example.com/path", parsedWithToken?.url)
        assertEquals(token, parsedWithToken?.sessionToken)

        assertTrue(CustomTabActivity.isCustomTabIntent(withNullToken))
        val parsedNullToken = CustomTabActivity.parseCustomTabIntent(withNullToken, isDarkMode = false)
        assertNotNull(parsedNullToken)
        assertEquals("http://example.org/", parsedNullToken?.url)
        assertNull(parsedNullToken?.sessionToken)

        assertFalse(CustomTabActivity.isCustomTabIntent(withoutSession))
    }

    @Test
    fun ignoresMalformedNonHttpAndHistoryCustomTabIntents() {
        val badUris = listOf(
            "javascript:alert(1)",
            "file:///sdcard/page.html",
            "content://io.example.provider/1",
            "about:config",
            "https:///no-host",
            "https://example.com/\r\nbad",
        )
        for (raw in badUris) {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(raw)).apply {
                putExtras(Bundle().apply { putBinder(CustomTabActivity.EXTRA_SESSION, Binder()) })
            }
            assertFalse("Expected rejection for $raw", CustomTabActivity.isCustomTabIntent(intent))
            assertNull(
                "Expected null parse for $raw",
                CustomTabActivity.parseCustomTabIntent(intent, isDarkMode = false),
            )
        }

        val wrongAction = Intent(Intent.ACTION_SEND, Uri.parse("https://example.com/")).apply {
            putExtras(Bundle().apply { putBinder(CustomTabActivity.EXTRA_SESSION, Binder()) })
        }
        val history = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/")).apply {
            putExtras(Bundle().apply { putBinder(CustomTabActivity.EXTRA_SESSION, Binder()) })
            addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        }

        assertFalse(CustomTabActivity.isCustomTabIntent(wrongAction))
        assertNull(CustomTabActivity.parseCustomTabIntent(wrongAction, isDarkMode = false))
        assertFalse(CustomTabActivity.isCustomTabIntent(history))
        assertNull(CustomTabActivity.parseCustomTabIntent(history, isDarkMode = false))
    }

    @Test
    fun parsesToolbarColorSchemeParamsTitleVisibilityAndShareState() {
        val lightColor = 0xFFEEEEEE.toInt()
        val darkColor = 0xFF1A1A1E.toInt()
        val params = SparseArray<Bundle>().apply {
            put(
                CustomTabActivity.COLOR_SCHEME_LIGHT,
                Bundle().apply { putInt(CustomTabActivity.EXTRA_TOOLBAR_COLOR, lightColor) },
            )
            put(
                CustomTabActivity.COLOR_SCHEME_DARK,
                Bundle().apply { putInt(CustomTabActivity.EXTRA_TOOLBAR_COLOR, darkColor) },
            )
        }
        val alphaIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/")).apply {
            putExtra(CustomTabActivity.EXTRA_TOOLBAR_COLOR, 0x40112233)
        }
        val schemeIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/")).apply {
            putExtras(
                Bundle().apply {
                    putSparseParcelableArray(CustomTabActivity.EXTRA_COLOR_SCHEME_PARAMS, params)
                },
            )
            putExtra(CustomTabActivity.EXTRA_TITLE_VISIBILITY_STATE, CustomTabActivity.SHOW_PAGE_TITLE)
            putExtra(CustomTabActivity.EXTRA_SHARE_STATE, CustomTabActivity.SHARE_STATE_OFF)
        }

        val alphaConfig = CustomTabActivity.parseCustomTabIntent(alphaIntent, isDarkMode = false)
        assertEquals(0xFF112233.toInt(), alphaConfig?.requestedToolbarColor)
        assertFalse(alphaConfig!!.showPageTitle)
        assertTrue(alphaConfig.showShareAction)

        val lightConfig = CustomTabActivity.parseCustomTabIntent(schemeIntent, isDarkMode = false)
        assertEquals(lightColor, lightConfig?.requestedToolbarColor)
        assertTrue(lightConfig!!.showPageTitle)
        assertFalse(lightConfig.showShareAction)

        val darkConfig = CustomTabActivity.parseCustomTabIntent(schemeIntent, isDarkMode = true)
        assertEquals(darkColor, darkConfig?.requestedToolbarColor)
    }

    @Test
    fun resolveToolbarPaletteEnforcesReadableContrast() {
        val defaultBg = Color.parseColor("#F9F9FA")
        val defaultPrimary = Color.parseColor("#0C0C0D")
        val defaultSecondary = Color.parseColor("#5B5B66")
        val defaultDivider = Color.parseColor("#D7D7DB")
        val defaultSecure = Color.parseColor("#2E7D32")
        val defaultInsecure = Color.parseColor("#C62828")
        val contrastDark = Color.parseColor("#0C0C0D")
        val contrastLight = Color.parseColor("#F9F9FA")

        val unchanged = CustomTabActivity.resolveToolbarPalette(
            requestedColor = null,
            defaultBg = defaultBg,
            defaultPrimary = defaultPrimary,
            defaultSecondary = defaultSecondary,
            defaultDivider = defaultDivider,
            defaultSecure = defaultSecure,
            defaultInsecure = defaultInsecure,
            contrastDark = contrastDark,
            contrastLight = contrastLight,
            isDefaultLightBg = true,
        )
        assertEquals(defaultBg, unchanged.background)
        assertEquals(defaultPrimary, unchanged.primaryForeground)
        assertTrue(unchanged.isLightBackground)

        val darkTint = CustomTabActivity.resolveToolbarPalette(
            requestedColor = 0xFF101820.toInt(),
            defaultBg = defaultBg,
            defaultPrimary = defaultPrimary,
            defaultSecondary = defaultSecondary,
            defaultDivider = defaultDivider,
            defaultSecure = defaultSecure,
            defaultInsecure = defaultInsecure,
            contrastDark = contrastDark,
            contrastLight = contrastLight,
            isDefaultLightBg = true,
        )
        assertFalse(darkTint.isLightBackground)
        assertEquals(contrastLight, darkTint.primaryForeground)
        assertTrue(ColorUtils.calculateContrast(darkTint.primaryForeground, darkTint.background) >= 4.5)

        val lightTint = CustomTabActivity.resolveToolbarPalette(
            requestedColor = 0xFFFFF8E1.toInt(),
            defaultBg = defaultBg,
            defaultPrimary = defaultPrimary,
            defaultSecondary = defaultSecondary,
            defaultDivider = defaultDivider,
            defaultSecure = defaultSecure,
            defaultInsecure = defaultInsecure,
            contrastDark = contrastDark,
            contrastLight = contrastLight,
            isDefaultLightBg = false,
        )
        assertTrue(lightTint.isLightBackground)
        assertEquals(contrastDark, lightTint.primaryForeground)
        assertTrue(ColorUtils.calculateContrast(lightTint.primaryForeground, lightTint.background) >= 4.5)

        val clashingGreenTint = CustomTabActivity.resolveToolbarPalette(
            requestedColor = defaultSecure,
            defaultBg = defaultBg,
            defaultPrimary = defaultPrimary,
            defaultSecondary = defaultSecondary,
            defaultDivider = defaultDivider,
            defaultSecure = defaultSecure,
            defaultInsecure = defaultInsecure,
            contrastDark = contrastDark,
            contrastLight = contrastLight,
            isDefaultLightBg = true,
        )
        assertEquals(clashingGreenTint.primaryForeground, clashingGreenTint.secureIconTint)
        assertTrue(
            ColorUtils.calculateContrast(
                clashingGreenTint.secureIconTint,
                clashingGreenTint.background,
            ) >= 3.0,
        )
    }

    @Test
    fun customTabsServiceBinderHandlesSessionLifecycleAndValidatesHints() {
        val service = Robolectric.buildService(CorsacCustomTabsService::class.java).create().get()
        val bindIntent = Intent(CorsacCustomTabsService.ACTION_CUSTOM_TABS_SERVICE)
        val binder = service.onBind(bindIntent)
        assertNotNull(binder)
        binder!!

        assertEquals(CorsacCustomTabsService.DESCRIPTOR, transactInterfaceName(binder))

        val callback1 = Binder()
        val callback2 = Binder()
        assertTrue(transactNewSession(binder, callback1))
        assertTrue(CorsacCustomTabsService.hasSession(callback1))

        assertTrue(transactNewSessionWithExtras(binder, callback2, Bundle()))
        assertTrue(CorsacCustomTabsService.hasSession(callback2))

        val validUri = Uri.parse("https://example.com/")
        assertTrue(transactMayLaunchUrl(binder, callback1, validUri))
        assertEquals(validUri, CorsacCustomTabsService.getHintedUrl(callback1))

        assertTrue(transactMayLaunchUrl(binder, callback1, null))
        assertNull(CorsacCustomTabsService.getHintedUrl(callback1))

        assertFalse(transactMayLaunchUrl(binder, callback1, Uri.parse("javascript:alert(1)")))
        assertFalse(transactMayLaunchUrl(binder, callback1, Uri.parse("file:///etc/passwd")))

        assertEquals(
            CorsacCustomTabsService.RESULT_FAILURE_DISALLOWED,
            transactPostMessage(binder),
        )

        service.onUnbind(bindIntent)
        assertFalse(CorsacCustomTabsService.hasSession(callback1))
        assertFalse(CorsacCustomTabsService.hasSession(callback2))
    }

    @Test
    fun parsesGoogleOAuthUrlAndToleratesWrongTypeExtras() {
        val oauthUrl = "https://accounts.google.com/o/oauth2/v2/auth" +
            "?redirect_uri=app.example%3A%2Foauth2redirect&response_type=code&state=test"
        val token = Binder()
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(oauthUrl)).apply {
            putExtras(
                Bundle().apply {
                    putBinder(CustomTabActivity.EXTRA_SESSION, token)
                    putString(CustomTabActivity.EXTRA_TOOLBAR_COLOR, "not-an-int")
                    putString(CustomTabActivity.EXTRA_TITLE_VISIBILITY_STATE, "bad")
                    putString(CustomTabActivity.EXTRA_SHARE_STATE, "bad")
                    putString(CustomTabActivity.EXTRA_COLOR_SCHEME_PARAMS, "bad")
                },
            )
        }

        assertTrue(CustomTabActivity.isCustomTabIntent(intent))
        val parsed = CustomTabActivity.parseCustomTabIntent(intent, isDarkMode = false)
        assertNotNull(parsed)
        assertEquals(oauthUrl, parsed?.url)
        assertEquals(token, parsed?.sessionToken)
        assertNull(parsed?.requestedToolbarColor)
        assertFalse(parsed!!.showPageTitle)
        assertTrue(parsed.showShareAction)
    }

    private fun transactInterfaceName(binder: IBinder): String? {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            binder.transact(IBinder.INTERFACE_TRANSACTION, data, reply, 0)
            reply.setDataPosition(0)
            reply.readString()
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun transactNewSession(binder: IBinder, callback: IBinder): Boolean {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(CorsacCustomTabsService.DESCRIPTOR)
            data.writeStrongBinder(callback)
            data.setDataPosition(0)
            assertTrue(binder.transact(CorsacCustomTabsService.TRANSACTION_NEW_SESSION, data, reply, 0))
            reply.setDataPosition(0)
            reply.readException()
            reply.readInt() != 0
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun transactNewSessionWithExtras(
        binder: IBinder,
        callback: IBinder,
        extras: Bundle?,
    ): Boolean {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(CorsacCustomTabsService.DESCRIPTOR)
            data.writeStrongBinder(callback)
            if (extras != null) {
                data.writeInt(1)
                extras.writeToParcel(data, 0)
            } else {
                data.writeInt(0)
            }
            data.setDataPosition(0)
            assertTrue(
                binder.transact(
                    CorsacCustomTabsService.TRANSACTION_NEW_SESSION_WITH_EXTRAS,
                    data,
                    reply,
                    0,
                ),
            )
            reply.setDataPosition(0)
            reply.readException()
            reply.readInt() != 0
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun transactMayLaunchUrl(binder: IBinder, callback: IBinder, uri: Uri?): Boolean {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(CorsacCustomTabsService.DESCRIPTOR)
            data.writeStrongBinder(callback)
            if (uri != null) {
                data.writeInt(1)
                uri.writeToParcel(data, 0)
            } else {
                data.writeInt(0)
            }
            data.writeInt(0) // extras = null
            data.writeTypedList(null as List<Bundle>?)
            data.setDataPosition(0)
            assertTrue(
                binder.transact(CorsacCustomTabsService.TRANSACTION_MAY_LAUNCH_URL, data, reply, 0),
            )
            reply.setDataPosition(0)
            reply.readException()
            reply.readInt() != 0
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun transactPostMessage(binder: IBinder): Int {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(CorsacCustomTabsService.DESCRIPTOR)
            data.setDataPosition(0)
            assertTrue(
                binder.transact(CorsacCustomTabsService.TRANSACTION_POST_MESSAGE, data, reply, 0),
            )
            reply.setDataPosition(0)
            reply.readException()
            reply.readInt()
        } finally {
            data.recycle()
            reply.recycle()
        }
    }
}
