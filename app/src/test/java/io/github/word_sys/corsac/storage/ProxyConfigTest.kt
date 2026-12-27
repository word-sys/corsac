// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import android.content.Context
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceManager
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.engine.GeckoRuntimeManager
import io.github.word_sys.corsac.ui.settings.MainSettingsFragment
import io.github.word_sys.corsac.ui.settings.PrivacySettingsFragment
import io.github.word_sys.corsac.ui.settings.SettingsActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
class ProxyConfigTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit()
    }

    @After
    fun tearDown() {
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit()
    }

    @Test
    fun validatesHostsPortsBypassListsAndBadges() {
        assertEquals("127.0.0.1", ProxyConfig.normalizeHost("  127.0.0.1  "))
        assertNull(ProxyConfig.normalizeHost(""))
        assertNull(ProxyConfig.normalizeHost("http://proxy.example"))
        assertNull(ProxyConfig.normalizeHost("bad\"host"))
        assertNull(ProxyConfig.normalizeHost("host with space"))

        assertEquals(9050, ProxyConfig.parsePort("9050"))
        assertNull(ProxyConfig.parsePort("0"))
        assertNull(ProxyConfig.parsePort("-5"))
        assertNull(ProxyConfig.parsePort("65536"))
        assertNull(ProxyConfig.parsePort("abc"))

        assertEquals("localhost, 127.0.0.1, .local", ProxyConfig.formatBypassList("localhost; 127.0.0.1, .LOCAL  localhost"))
        assertNull(ProxyConfig.DIRECT.displayBadge())
        assertEquals(
            "Orbot SOCKS5 (127.0.0.1:9050)",
            ProxyConfig(mode = ProxyConfig.MODE_ORBOT).displayBadge(),
        )
        assertEquals(
            "SOCKS5 (10.0.0.2:1080)",
            ProxyConfig(mode = ProxyConfig.MODE_SOCKS5, host = "10.0.0.2", port = 1080).displayBadge(),
        )
        assertEquals(
            "HTTP(S) (10.0.0.2:8080)",
            ProxyConfig(mode = ProxyConfig.MODE_HTTP, host = "10.0.0.2", port = 8080).displayBadge(),
        )
        assertNull(ProxyConfig(mode = ProxyConfig.MODE_SOCKS5, host = "10.0.0.2", port = 0).displayBadge())
    }

    @Test
    fun emitsCorrectRuntimeConfigYamlForAllProxyModes() {
        val directYaml = GeckoRuntimeManager.buildRuntimeConfigYaml(sendDoNotTrack = false)
        assertTrue(directYaml.contains("  network.proxy.type: 5\n"))

        val orbotYaml = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            proxyConfig = ProxyConfig(mode = ProxyConfig.MODE_ORBOT),
        )
        assertTrue(orbotYaml.contains("  network.proxy.type: 1\n"))
        assertTrue(orbotYaml.contains("  network.proxy.socks: \"127.0.0.1\"\n"))
        assertTrue(orbotYaml.contains("  network.proxy.socks_port: 9050\n"))
        assertTrue(orbotYaml.contains("  network.proxy.socks_version: 5\n"))
        assertTrue(orbotYaml.contains("  network.proxy.socks_remote_dns: true\n"))
        assertTrue(orbotYaml.contains("  network.proxy.socks5_remote_dns: true\n"))
        assertTrue(orbotYaml.contains("  network.proxy.no_proxies_on: \"localhost, 127.0.0.1\"\n"))

        val customSocksYaml = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            proxyConfig = ProxyConfig(
                mode = ProxyConfig.MODE_SOCKS5,
                host = "192.168.1.50",
                port = 1080,
                noProxyFor = "localhost, .lan",
            ),
        )
        assertTrue(customSocksYaml.contains("  network.proxy.type: 1\n"))
        assertTrue(customSocksYaml.contains("  network.proxy.socks: \"192.168.1.50\"\n"))
        assertTrue(customSocksYaml.contains("  network.proxy.socks_port: 1080\n"))
        assertTrue(customSocksYaml.contains("  network.proxy.no_proxies_on: \"localhost, .lan\"\n"))

        val httpYaml = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            proxyConfig = ProxyConfig(
                mode = ProxyConfig.MODE_HTTP,
                host = "proxy.example.org",
                port = 8080,
                noProxyFor = "localhost",
            ),
        )
        assertTrue(httpYaml.contains("  network.proxy.type: 1\n"))
        assertTrue(httpYaml.contains("  network.proxy.http: \"proxy.example.org\"\n"))
        assertTrue(httpYaml.contains("  network.proxy.http_port: 8080\n"))
        assertTrue(httpYaml.contains("  network.proxy.ssl: \"proxy.example.org\"\n"))
        assertTrue(httpYaml.contains("  network.proxy.ssl_port: 8080\n"))
        assertTrue(httpYaml.contains("  network.proxy.socks: \"\"\n"))

        val incompleteYaml = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            proxyConfig = ProxyConfig(mode = ProxyConfig.MODE_SOCKS5, host = "10.0.0.2", port = 0),
        )
        assertTrue(incompleteYaml.contains("  network.proxy.type: 5\n"))
    }

    @Test
    fun privacySettingsUiShowsAndValidatesProxyFields() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        val main = activity.supportFragmentManager
            .findFragmentById(R.id.settings_container) as MainSettingsFragment
        main.findPreference<Preference>(MainSettingsFragment.KEY_PRIVACY)!!.performClick()
        activity.supportFragmentManager.executePendingTransactions()

        val fragment = activity.supportFragmentManager
            .findFragmentById(R.id.settings_container) as PrivacySettingsFragment
        val modePref = fragment.findPreference<ListPreference>(CorsacPreferences.KEY_PROXY_MODE)!!
        val hostPref = fragment.findPreference<EditTextPreference>(CorsacPreferences.KEY_PROXY_HOST)!!
        val portPref = fragment.findPreference<EditTextPreference>(CorsacPreferences.KEY_PROXY_PORT)!!
        val bypassPref = fragment.findPreference<EditTextPreference>(CorsacPreferences.KEY_PROXY_NO_PROXY)!!

        assertFalse(hostPref.isVisible)
        assertFalse(portPref.isVisible)
        assertFalse(bypassPref.isVisible)

        assertTrue(modePref.callChangeListener(ProxyConfig.MODE_ORBOT))
        modePref.value = ProxyConfig.MODE_ORBOT
        assertFalse(hostPref.isVisible)
        assertFalse(portPref.isVisible)
        assertTrue(bypassPref.isVisible)

        assertTrue(modePref.callChangeListener(ProxyConfig.MODE_SOCKS5))
        modePref.value = ProxyConfig.MODE_SOCKS5
        assertTrue(hostPref.isVisible)
        assertTrue(portPref.isVisible)
        assertTrue(bypassPref.isVisible)

        assertFalse(portPref.callChangeListener("99999"))
        assertTrue(portPref.callChangeListener("1080"))
        portPref.text = "1080"
        assertEquals("1080", portPref.summary.toString())

        controller.pause().stop().destroy()
    }
}
