// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.customtabs

import android.app.ActivityManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.os.Parcelable
import android.os.RemoteException
import androidx.core.os.BundleCompat
import io.github.word_sys.corsac.CorsacApplication
import java.util.Locale

class CorsacCustomTabsService : Service() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val binder = CustomTabsBinder()

    override fun onBind(intent: Intent?): IBinder? {
        return if (intent == null || intent.action == ACTION_CUSTOM_TABS_SERVICE) {
            binder
        } else {
            null
        }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        clearSessions()
        return false
    }

    override fun onDestroy() {
        clearSessions()
        super.onDestroy()
    }

    private fun handleWarmup(@Suppress("UNUSED_PARAMETER") flags: Long): Boolean {
        if (shouldWarmRuntime()) {
            val app = CorsacApplication.from(applicationContext)
            mainHandler.post {
                runCatching { app.runtimeManager.getOrCreate() }
            }
        }
        return true
    }

    private fun shouldWarmRuntime(): Boolean {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        return !memInfo.lowMemory && memInfo.availMem >= MIN_WARMUP_AVAIL_MEM_BYTES
    }

    private fun handleNewSession(callback: IBinder?, extras: Bundle?): Boolean {
        if (callback == null) return false
        val sessionId = if (extras != null) {
            runCatching {
                BundleCompat.getParcelable(extras, EXTRA_SESSION_ID, PendingIntent::class.java)
            }.getOrNull()
        } else {
            null
        }
        val deathRecipient = IBinder.DeathRecipient {
            removeSession(callback)
        }
        val record = SessionRecord(
            callback = callback,
            sessionId = sessionId,
            deathRecipient = deathRecipient,
        )
        synchronized(sessionsLock) {
            sessions.remove(callback)?.let { previous ->
                unlinkQuietly(previous)
            }
            try {
                callback.linkToDeath(deathRecipient, 0)
            } catch (_: RemoteException) {
                return false
            }
            while (sessions.size >= MAX_TRACKED_SESSIONS) {
                val iterator = sessions.entries.iterator()
                if (!iterator.hasNext()) break
                val eldest = iterator.next().value
                iterator.remove()
                unlinkQuietly(eldest)
            }
            sessions[callback] = record
        }
        return true
    }

    private fun handleMayLaunchUrl(
        callback: IBinder?,
        url: Uri?,
        @Suppress("UNUSED_PARAMETER") extras: Bundle?,
        @Suppress("UNUSED_PARAMETER") otherLikelyBundles: List<Bundle>?,
    ): Boolean {
        if (callback == null) return false
        if (!isSupportedHintUri(url)) return false
        synchronized(sessionsLock) {
            val record = sessions[callback] ?: return false
            // Low-RAM policy (3 GB Note 4): store the hint only without speculative GeckoSessions.
            record.hintedUrl = url
        }
        return true
    }

    private inner class CustomTabsBinder : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            return when (code) {
                IBinder.INTERFACE_TRANSACTION -> {
                    reply?.writeString(DESCRIPTOR)
                    true
                }
                TRANSACTION_WARMUP -> {
                    data.enforceInterface(DESCRIPTOR)
                    val warmupFlags = data.readLong()
                    val result = handleWarmup(warmupFlags)
                    reply?.writeNoException()
                    reply?.writeInt(if (result) 1 else 0)
                    true
                }
                TRANSACTION_NEW_SESSION -> {
                    data.enforceInterface(DESCRIPTOR)
                    val callback = data.readStrongBinder()
                    val result = handleNewSession(callback, extras = null)
                    reply?.writeNoException()
                    reply?.writeInt(if (result) 1 else 0)
                    true
                }
                TRANSACTION_MAY_LAUNCH_URL -> {
                    data.enforceInterface(DESCRIPTOR)
                    val callback = data.readStrongBinder()
                    val url = readTypedObject(data, Uri.CREATOR)
                    val extras = readTypedObject(data, Bundle.CREATOR)
                    val otherLikelyBundles = data.createTypedArrayList(Bundle.CREATOR)
                    val result = handleMayLaunchUrl(callback, url, extras, otherLikelyBundles)
                    reply?.writeNoException()
                    reply?.writeInt(if (result) 1 else 0)
                    true
                }
                TRANSACTION_EXTRA_COMMAND -> {
                    data.enforceInterface(DESCRIPTOR)
                    data.readString()
                    readTypedObject(data, Bundle.CREATOR)
                    reply?.writeNoException()
                    reply?.writeInt(0)
                    true
                }
                TRANSACTION_UPDATE_VISUALS,
                TRANSACTION_REQUEST_POST_MESSAGE_CHANNEL,
                TRANSACTION_VALIDATE_RELATIONSHIP,
                TRANSACTION_REQUEST_POST_MESSAGE_CHANNEL_WITH_EXTRAS,
                TRANSACTION_RECEIVE_FILE,
                TRANSACTION_IS_ENGAGEMENT_SIGNALS_API_AVAILABLE,
                TRANSACTION_SET_ENGAGEMENT_SIGNALS_CALLBACK,
                -> {
                    data.enforceInterface(DESCRIPTOR)
                    reply?.writeNoException()
                    reply?.writeInt(0)
                    true
                }
                TRANSACTION_POST_MESSAGE -> {
                    data.enforceInterface(DESCRIPTOR)
                    reply?.writeNoException()
                    reply?.writeInt(RESULT_FAILURE_DISALLOWED)
                    true
                }
                TRANSACTION_NEW_SESSION_WITH_EXTRAS -> {
                    data.enforceInterface(DESCRIPTOR)
                    val callback = data.readStrongBinder()
                    val extras = readTypedObject(data, Bundle.CREATOR)
                    val result = handleNewSession(callback, extras)
                    reply?.writeNoException()
                    reply?.writeInt(if (result) 1 else 0)
                    true
                }
                else -> super.onTransact(code, data, reply, flags)
            }
        }
    }

    private data class SessionRecord(
        val callback: IBinder,
        val sessionId: PendingIntent?,
        val deathRecipient: IBinder.DeathRecipient,
        var hintedUrl: Uri? = null,
    )

    companion object {
        const val ACTION_CUSTOM_TABS_SERVICE =
            "android.support.customtabs.action.CustomTabsService"
        const val DESCRIPTOR = "android.support.customtabs.ICustomTabsService"
        const val CALLBACK_DESCRIPTOR = "android.support.customtabs.ICustomTabsCallback"
        const val EXTRA_SESSION = "android.support.customtabs.extra.SESSION"
        const val EXTRA_SESSION_ID = "android.support.customtabs.extra.SESSION_ID"

        const val NAVIGATION_STARTED = 1
        const val NAVIGATION_FINISHED = 2
        const val NAVIGATION_FAILED = 3
        const val NAVIGATION_ABORTED = 4
        const val TAB_SHOWN = 5
        const val TAB_HIDDEN = 6

        const val RESULT_FAILURE_DISALLOWED = -3
        const val MAX_TRACKED_SESSIONS = 16
        const val MIN_WARMUP_AVAIL_MEM_BYTES = 512L * 1024L * 1024L

        internal const val TRANSACTION_WARMUP = IBinder.FIRST_CALL_TRANSACTION + 1
        internal const val TRANSACTION_NEW_SESSION = IBinder.FIRST_CALL_TRANSACTION + 2
        internal const val TRANSACTION_MAY_LAUNCH_URL = IBinder.FIRST_CALL_TRANSACTION + 3
        internal const val TRANSACTION_EXTRA_COMMAND = IBinder.FIRST_CALL_TRANSACTION + 4
        internal const val TRANSACTION_UPDATE_VISUALS = IBinder.FIRST_CALL_TRANSACTION + 5
        internal const val TRANSACTION_REQUEST_POST_MESSAGE_CHANNEL =
            IBinder.FIRST_CALL_TRANSACTION + 6
        internal const val TRANSACTION_POST_MESSAGE = IBinder.FIRST_CALL_TRANSACTION + 7
        internal const val TRANSACTION_VALIDATE_RELATIONSHIP = IBinder.FIRST_CALL_TRANSACTION + 8
        internal const val TRANSACTION_NEW_SESSION_WITH_EXTRAS = IBinder.FIRST_CALL_TRANSACTION + 9
        internal const val TRANSACTION_REQUEST_POST_MESSAGE_CHANNEL_WITH_EXTRAS =
            IBinder.FIRST_CALL_TRANSACTION + 10
        internal const val TRANSACTION_RECEIVE_FILE = IBinder.FIRST_CALL_TRANSACTION + 11
        internal const val TRANSACTION_IS_ENGAGEMENT_SIGNALS_API_AVAILABLE =
            IBinder.FIRST_CALL_TRANSACTION + 12
        internal const val TRANSACTION_SET_ENGAGEMENT_SIGNALS_CALLBACK =
            IBinder.FIRST_CALL_TRANSACTION + 13

        private const val CALLBACK_TRANSACTION_ON_NAVIGATION_EVENT =
            IBinder.FIRST_CALL_TRANSACTION + 1

        private val sessionsLock = Any()
        private val sessions = LinkedHashMap<IBinder, SessionRecord>()

        fun hasSession(token: IBinder): Boolean = synchronized(sessionsLock) {
            sessions.containsKey(token)
        }

        fun getHintedUrl(token: IBinder): Uri? = synchronized(sessionsLock) {
            sessions[token]?.hintedUrl
        }

        fun notifyNavigationEvent(
            token: IBinder,
            navigationEvent: Int,
            extras: Bundle? = null,
        ): Boolean {
            if (!hasSession(token)) return false
            val data = Parcel.obtain()
            return try {
                data.writeInterfaceToken(CALLBACK_DESCRIPTOR)
                data.writeInt(navigationEvent)
                if (extras != null) {
                    data.writeInt(1)
                    extras.writeToParcel(data, 0)
                } else {
                    data.writeInt(0)
                }
                token.transact(
                    CALLBACK_TRANSACTION_ON_NAVIGATION_EVENT,
                    data,
                    null,
                    IBinder.FLAG_ONEWAY,
                )
            } catch (_: RemoteException) {
                removeSession(token)
                false
            } finally {
                data.recycle()
            }
        }

        internal fun isSupportedHintUri(uri: Uri?): Boolean {
            if (uri == null) return true
            val raw = uri.toString()
            if (raw.isBlank() || raw.contains('\u0000') || raw.contains('\r') || raw.contains('\n')) {
                return false
            }
            val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
            if (scheme != "http" && scheme != "https") return false
            return !uri.host.isNullOrBlank()
        }

        private fun removeSession(token: IBinder) {
            synchronized(sessionsLock) {
                sessions.remove(token)?.let { unlinkQuietly(it) }
            }
        }

        private fun clearSessions() {
            synchronized(sessionsLock) {
                sessions.values.forEach { unlinkQuietly(it) }
                sessions.clear()
            }
        }

        private fun unlinkQuietly(record: SessionRecord) {
            runCatching {
                record.callback.unlinkToDeath(record.deathRecipient, 0)
            }
        }

        private fun <T : Parcelable> readTypedObject(
            parcel: Parcel,
            creator: Parcelable.Creator<T>,
        ): T? {
            return if (parcel.readInt() != 0) creator.createFromParcel(parcel) else null
        }
    }
}
