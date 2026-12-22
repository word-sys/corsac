// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.customtabs

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.os.Parcel
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.word_sys.corsac.ui.customtabs.CustomTabActivity
import io.github.word_sys.corsac.util.ExternalAppIntentHandler
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CustomTabOAuthInstrumentationTest {
    @Test
    fun customTabsServiceAcceptsWarmupNewSessionAndMayLaunchUrl() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val connected = CountDownLatch(1)
        var serviceBinder: IBinder? = null
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                serviceBinder = service
                connected.countDown()
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                serviceBinder = null
            }
        }

        val bindIntent = Intent(CorsacCustomTabsService.ACTION_CUSTOM_TABS_SERVICE).apply {
            setClass(context, CorsacCustomTabsService::class.java)
        }
        assertTrue(context.bindService(bindIntent, connection, Context.BIND_AUTO_CREATE))
        try {
            assertTrue("Timed out binding CorsacCustomTabsService", connected.await(5, TimeUnit.SECONDS))
            val binder = serviceBinder!!
            val callback = Binder()

            assertTrue(transactWarmup(binder))
            assertTrue(transactNewSession(binder, callback))
            assertTrue(CorsacCustomTabsService.hasSession(callback))
            assertTrue(transactMayLaunchUrl(binder, callback, Uri.parse("https://accounts.google.com/")))
        } finally {
            context.unbindService(connection)
        }
    }

    @Test
    fun customTabWithRealBinderSessionLoadsPageWithoutCrashing() {
        val callback = Binder()
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/")).apply {
            setClassName(
                ApplicationProvider.getApplicationContext<Context>().packageName,
                CustomTabActivity::class.java.name,
            )
            putExtras(Bundle().apply { putBinder(CustomTabActivity.EXTRA_SESSION, callback) })
        }

        ActivityScenario.launch<CustomTabActivity>(intent).use { scenario ->
            // Allow GeckoRuntime startup config + page load with real IBinder EXTRA_SESSION.
            SystemClock.sleep(5000)
            scenario.onActivity { activity ->
                assertFalse("CustomTabActivity unexpectedly finishing", activity.isFinishing)
                assertFalse("CustomTabActivity unexpectedly destroyed", activity.isDestroyed)
            }
        }
    }

    @Test
    fun externalAppIntentHandlerSupportsDoubleAndSingleSlashOAuthRedirectsOnApi23() {
        val doubleSlash = ExternalAppIntentHandler.parseExternalIntent(
            "app.mock://oauth2redirect?code=test&state=abc",
        )
        val singleSlash = ExternalAppIntentHandler.parseExternalIntent(
            "app.mock:/oauth2redirect?code=test&state=abc",
        )
        assertNotNull(doubleSlash)
        assertNotNull(singleSlash)
        assertEquals(Intent.ACTION_VIEW, doubleSlash!!.intent.action)
        assertEquals(Intent.ACTION_VIEW, singleSlash!!.intent.action)
    }

    private fun transactWarmup(binder: IBinder): Boolean {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(CorsacCustomTabsService.DESCRIPTOR)
            data.writeLong(0L)
            assertTrue(binder.transact(CorsacCustomTabsService.TRANSACTION_WARMUP, data, reply, 0))
            reply.readException()
            reply.readInt() != 0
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
            assertTrue(binder.transact(CorsacCustomTabsService.TRANSACTION_NEW_SESSION, data, reply, 0))
            reply.readException()
            reply.readInt() != 0
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun transactMayLaunchUrl(binder: IBinder, callback: IBinder, uri: Uri): Boolean {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(CorsacCustomTabsService.DESCRIPTOR)
            data.writeStrongBinder(callback)
            data.writeInt(1)
            uri.writeToParcel(data, 0)
            data.writeInt(0)
            data.writeTypedList(null as List<Bundle>?)
            assertTrue(binder.transact(CorsacCustomTabsService.TRANSACTION_MAY_LAUNCH_URL, data, reply, 0))
            reply.readException()
            reply.readInt() != 0
        } finally {
            data.recycle()
            reply.recycle()
        }
    }
}
