package com.example

import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.network.VpnGateRepository
import com.example.vpn.TunnelKeepAliveService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VpnFixesTest {

    @Test
    fun `normalizeOvpnForMobile fixes OpenVPN 3 compatibility and routing`() {
        val raw = """
            client
            dev tun
            proto tcp
            remote 219.100.37.97 443
            cipher AES-128-CBC
            auth SHA1
            auth-user-pass
            setenv opt block-outside-dns
            route-method exe
            <auth-user-pass>
            vpn
            vpn
            </auth-user-pass>
            <ca>
            -----BEGIN CERTIFICATE-----
            TEST
            -----END CERTIFICATE-----
            </ca>
        """.trimIndent()

        val normalized = VpnGateRepository.normalizeOvpnForMobile(raw)

        assertFalse("Must not include inline auth-user-pass block", normalized.contains("<auth-user-pass>"))
        assertFalse("Must not include bare auth-user-pass", normalized.contains("auth-user-pass"))
        assertFalse("Must strip setenv", normalized.contains("setenv "))
        assertFalse("Must strip route-method", normalized.contains("route-method"))
        assertTrue("Must include data-ciphers", normalized.contains("data-ciphers "))
        assertTrue("Must include data-ciphers-fallback matching cipher", normalized.contains("data-ciphers-fallback AES-128-CBC"))
        assertTrue("Must include redirect-gateway def1", normalized.contains("redirect-gateway def1"))
        assertTrue("Must include DNS option", normalized.contains("dhcp-option DNS 1.1.1.1"))
        assertTrue(
            "Options must appear before <ca>",
            normalized.indexOf("data-ciphers-fallback AES-128-CBC") < normalized.indexOf("<ca>")
        )
    }

    @Test
    fun `parseRemoteEndpoint extracts host and port`() {
        val ovpn = "client\nproto tcp\nremote 219.100.37.97 1195\n"
        val endpoint = VpnGateRepository.parseRemoteEndpoint(ovpn)
        assertEquals("219.100.37.97" to 1195, endpoint)
    }

    @Test
    fun `notification has small icon, large icon, click intent, and disconnect action`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val notif = TunnelKeepAliveService.buildNotification(
            context = context,
            locationTitle = "Japan",
            speedText = "↓ 12.3 Mbps  ↑ 3.4 Mbps",
            uptimeText = "01:25"
        )
        assertNotNull("Notification must be clickable", notif.contentIntent)
        assertNotNull("Notification must have a small icon", notif.smallIcon)
        assertNotNull("Notification must have a large icon", notif.getLargeIcon())
        assertEquals(1, notif.actions?.size ?: 0)
        assertEquals("Disconnect", notif.actions[0].title.toString())
        assertNotNull("Disconnect action must have an icon", notif.actions[0].getIcon())
    }

    @Test
    fun `updateNotification does not post notification when disconnected`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val nm = context.getSystemService(NotificationManager::class.java)
        val shadowNm = Shadows.shadowOf(nm)
        nm.cancelAll()

        assertFalse(TunnelKeepAliveService.isAnyVpnConnected(context))
        TunnelKeepAliveService.updateNotification(
            context = context,
            locationTitle = "Japan",
            speedText = "↓ 1.0 Mbps  ↑ 0.5 Mbps",
            uptimeText = "00:10"
        )
        assertEquals(0, shadowNm.allNotifications.size)
    }

    @Test
    fun `loadCachedGroupsFromDisk returns instant bundled real countries offline`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val groups = VpnGateRepository.loadCachedGroupsFromDisk(context)
        assertTrue("Expected instant country list (>= 10 countries), got ${groups.size}", groups.size >= 10)
        assertTrue("Expected Japan in instant country list", groups.any { it.countryCode == "JP" })
        assertTrue("Expected United States in instant country list", groups.any { it.countryCode == "US" })
    }
}
