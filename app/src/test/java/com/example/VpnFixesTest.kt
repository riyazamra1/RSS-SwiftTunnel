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

        @Suppress("DEPRECATION")
        val collapsed = notif.contentView
        @Suppress("DEPRECATION")
        val expanded = notif.bigContentView
        assertNotNull("Collapsed RemoteViews must be set", collapsed)
        assertNotNull("Expanded RemoteViews must be set", expanded)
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
        assertTrue("Expected instant country list (>= 8 live countries), got ${groups.size}", groups.size >= 8)
        assertTrue("Expected Japan in instant country list", groups.any { it.countryCode == "JP" })
        assertTrue(
            "Expected verified Western/EU relay country in instant country list",
            groups.any { it.countryCode == "RO" || it.countryCode == "FR" || it.countryCode == "CA" }
        )
        assertFalse("Dead IR seed must not remain in bundled list", groups.any { it.countryCode == "IR" })
    }

    @Test
    fun `speedMbpsToGaugeFraction gives clear deflection below 100 Mbps`() {
        assertEquals(0f, com.example.ui.components.speedMbpsToGaugeFraction(0.0), 0.001f)
        val atHalf = com.example.ui.components.speedMbpsToGaugeFraction(0.5)
        val atTen = com.example.ui.components.speedMbpsToGaugeFraction(10.0)
        val atHundred = com.example.ui.components.speedMbpsToGaugeFraction(100.0)
        val atFiveHundred = com.example.ui.components.speedMbpsToGaugeFraction(500.0)
        assertTrue("0.5 Mbps should visibly deflect needle (> 0.05), was $atHalf", atHalf > 0.05f)
        assertTrue("10 Mbps should pass 40% dial sweep (> 0.40), was $atTen", atTen > 0.40f)
        assertTrue("100 Mbps should exceed 80% dial sweep (> 0.80), was $atHundred", atHundred > 0.80f)
        assertEquals(1.0f, atFiveHundred, 0.001f)
    }

    @Test
    fun `update APK cache reuses valid downloaded APK and rejects corrupt partial files`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dir = com.example.update.GitHubUpdateManager.getAppUpdateDownloadsDir(context)
            ?: java.io.File(context.filesDir, "Download").apply { mkdirs() }
        dir.mkdirs()

        val tag = "v1.0.99"
        val fileName = com.example.update.GitHubUpdateManager.safeApkFileName(tag)
        val apkFile = java.io.File(dir, fileName)
        val rng = java.util.Random(42)
        java.util.zip.ZipOutputStream(apkFile.outputStream()).use { zos ->
            listOf("AndroidManifest.xml", "resources.arsc", "classes.dex").forEach { entryName ->
                zos.putNextEntry(java.util.zip.ZipEntry(entryName))
                val buf = ByteArray(45_000)
                rng.nextBytes(buf)
                zos.write(buf)
                zos.closeEntry()
            }
        }

        val release = com.example.update.GitHubReleaseInfo(
            tagName = tag,
            title = "RSS SwiftTunnel $tag",
            body = "Update test",
            publishedAt = "2027-01-01",
            htmlUrl = "https://github.com/example/repo/releases/tag/$tag",
            apkName = fileName,
            apkDownloadUrl = "https://github.com/example/repo/releases/download/$tag/$fileName",
            apkSizeBytes = apkFile.length()
        )

        val found = com.example.update.GitHubUpdateManager.findCachedValidApk(context, release)
        assertNotNull("Expected valid cached APK to be reused without re-downloading", found)
        assertEquals(apkFile.absolutePath, found?.absolutePath)

        // Size mismatch (truncated file) must NOT be treated as valid
        val truncatedRelease = release.copy(apkSizeBytes = apkFile.length() + 1024L)
        val missing = com.example.update.GitHubUpdateManager.findCachedValidApk(context, truncatedRelease)
        assertEquals(null, missing)

        // Old version APK should be pruned while keeping current file
        val oldApk = java.io.File(dir, "SwiftTunnel-v1.0.10.apk").apply { writeBytes(ByteArray(100)) }
        com.example.update.GitHubUpdateManager.pruneOtherUpdateApks(context, fileName)
        assertFalse("Old version APK must be pruned", oldApk.exists())
        assertTrue("Current update APK must stay cached", apkFile.exists())
        apkFile.delete()
    }

    @Test
    fun `whats new notes strip repository links, usernames, and changelog URLs`() {
        val rawBody = """
            ## What's Changed
            * Fix OpenVPN connection stability by @zamrariyaz7 in https://github.com/zamrariyaz7/rss-swifttunnel/pull/14
            * Add speedometer scale numbers and needle animation (#15)
            **Full Changelog**: https://github.com/zamrariyaz7/rss-swifttunnel/compare/v1.0.13...v1.0.14
        """.trimIndent()

        val lines = com.example.update.GitHubUpdateManager.formatWhatsNewLines(rawBody)
        assertEquals(2, lines.size)
        assertEquals("Fix OpenVPN connection stability", lines[0])
        assertEquals("Add speedometer scale numbers and needle animation", lines[1])
        assertFalse(lines.any { it.contains("github", ignoreCase = true) || it.contains("http") || it.contains("@") })

        assertEquals(
            "RSS SwiftTunnel v1.0.15",
            com.example.update.GitHubUpdateManager.sanitizeReleaseTitle("zamrariyaz7/rss-swifttunnel", "v1.0.15")
        )
    }

    @Test
    fun `parseRemoteProtocolAndEndpoint ignores commented proto hints`() {
        val ovpnWithComment = """
            client
            dev tun
            # Specify either 'proto tcp' or 'proto udp'
            proto udp
            remote 198.51.100.10 1194
        """.trimIndent()
        val (isTcpUdp, endpointUdp) = VpnGateRepository.parseRemoteProtocolAndEndpoint(ovpnWithComment)
        assertFalse("Comment containing 'proto tcp' must be ignored", isTcpUdp)
        assertEquals("198.51.100.10" to 1194, endpointUdp)

        val ovpnTcp = """
            client
            ; proto udp
            proto tcp
            remote 203.0.113.5 443
        """.trimIndent()
        val (isTcp, endpointTcp) = VpnGateRepository.parseRemoteProtocolAndEndpoint(ovpnTcp)
        assertTrue("Active proto tcp directive must be detected", isTcp)
        assertEquals("203.0.113.5" to 443, endpointTcp)
    }

    @Test
    fun `openVpn HardResetV2 packet and control opcodes are well-formed`() {
        val pkt = VpnGateRepository.buildOpenVpnHardResetV2Packet()
        assertEquals(14, pkt.size)
        val opcode = (pkt[0].toInt() and 0xFF) shr 3
        assertEquals(7, opcode)
        assertTrue(VpnGateRepository.isValidOpenVpnControlOpcode(5))
        assertTrue(VpnGateRepository.isValidOpenVpnControlOpcode(7))
        assertTrue(VpnGateRepository.isValidOpenVpnControlOpcode(8))
        assertTrue(VpnGateRepository.isValidOpenVpnControlOpcode(9))
        assertFalse(VpnGateRepository.isValidOpenVpnControlOpcode(0))
        assertFalse(VpnGateRepository.isValidOpenVpnControlOpcode(6))
    }

    @Test
    fun `isPublicRoutableDns rejects private or CGNAT DNS and accepts public resolvers`() {
        assertFalse(com.example.vpn.SwiftOpenVpnService.isPublicRoutableDns("192.168.1.1"))
        assertFalse(com.example.vpn.SwiftOpenVpnService.isPublicRoutableDns("10.0.0.1"))
        assertFalse(com.example.vpn.SwiftOpenVpnService.isPublicRoutableDns("172.16.0.1"))
        assertFalse(com.example.vpn.SwiftOpenVpnService.isPublicRoutableDns("127.0.0.1"))
        assertFalse(com.example.vpn.SwiftOpenVpnService.isPublicRoutableDns("100.64.0.1"))
        assertTrue(com.example.vpn.SwiftOpenVpnService.isPublicRoutableDns("1.1.1.1"))
        assertTrue(com.example.vpn.SwiftOpenVpnService.isPublicRoutableDns("8.8.8.8"))
        assertTrue(com.example.vpn.SwiftOpenVpnService.isPublicRoutableDns("9.9.9.9"))
    }

    @Test
    fun `warp endpoint candidates provide unique multi-port anycast fallbacks`() {
        val candidates = com.example.vpn.WarpAutoProvisioner.buildWarpEndpointCandidates(
            primaryEndpoint = "engage.cloudflareclient.com:2408",
            v4Host = "162.159.192.9:0",
            ports = listOf(2408, 500, 1701, 4500)
        )
        assertEquals("engage.cloudflareclient.com:2408", candidates.first())
        assertEquals(candidates.size, candidates.distinct().size)
        val top5Ports = candidates.take(5).map { com.example.vpn.WarpAutoProvisioner.splitHostPort(it).second }.distinct()
        assertTrue("Top 5 candidates should diversify across >= 4 distinct UDP ports", top5Ports.size >= 4)

        val autoProfile = com.example.model.WireGuardProfile(
            id = "auto",
            name = "Auto Fastest (Smart Edge)",
            endpoint = "engage.cloudflareclient.com:2408",
            publicKey = "pub",
            privateKey = "priv",
            address = "172.16.0.2/32",
            dns = "1.1.1.1",
            mtu = 1280,
            allowedIps = "0.0.0.0/0",
            rawConfig = ""
        )
        val customProfile = autoProfile.copy(name = "My Home WireGuard", endpoint = "vpn.example.org:51820")
        assertTrue(com.example.vpn.RealWireGuardManager.isAutoWarpProfile(autoProfile))
        assertFalse(com.example.vpn.RealWireGuardManager.isAutoWarpProfile(customProfile))
    }
}
