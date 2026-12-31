package com.example.model

enum class ServerSort(val label: String) {
    LOWEST_PING("Lowest Ping"),
    NAME("A–Z")
}

/**
 * A real user-supplied WireGuard tunnel profile imported from a .conf file,
 * pasted config, or manual server form.
 */
data class WireGuardProfile(
    val id: String,
    val name: String,
    val endpoint: String,
    val publicKey: String,
    val privateKey: String,
    val address: String = "10.0.0.2/32",
    val dns: String = "1.1.1.1",
    val mtu: Int = 1380,
    val allowedIps: String = "0.0.0.0/0, ::/0",
    val presharedKey: String = "",
    val persistentKeepalive: Int = 25,
    val rawConfig: String = "",
    val lastPingMs: Int? = null,
    val countryLabel: String = "",
    val countryCode: String = ""
)

/**
 * Converts a 2-letter ISO country code (e.g. "US", "SG", "JP") to its flag emoji.
 */
fun countryCodeToFlag(code: String): String {
    val clean = code.trim().uppercase()
    if (clean.length != 2 || !clean.all { it in 'A'..'Z' }) return "🌐"
    val first = Character.codePointAt(clean, 0) - 'A'.code + 0x1F1E6
    val second = Character.codePointAt(clean, 1) - 'A'.code + 0x1F1E6
    return String(Character.toChars(first)) + String(Character.toChars(second))
}

/**
 * Best-effort country inference from a user's WireGuard profile name or filename
 * (e.g. "proton-nl-free" -> "NL" / "Netherlands"). Never fakes server routing.
 */
fun detectCountryFromName(name: String): Pair<String, String> {
    val n = name.lowercase().trim()
    return when {
        n.contains("auto") || n.contains("warp") || n.contains("anycast") ||
            n.contains("smart edge") || n.contains("cloudflare") -> "Nearest Edge (Anycast)" to ""
        n.contains("singapore") || Regex("\\bsg\\b|[-_]sg[-_0-9]|[-_]sg$").containsMatchIn(n) -> "Singapore" to "SG"
        n.contains("united states") || n.contains("usa") || n.contains("new york") || n.contains("dallas") ||
            Regex("\\bus\\b|[-_]us[-_0-9]|[-_]us$").containsMatchIn(n) -> "United States" to "US"
        n.contains("germany") || n.contains("frankfurt") || Regex("\\bde\\b|[-_]de[-_0-9]|[-_]de$").containsMatchIn(n) -> "Germany" to "DE"
        n.contains("netherlands") || n.contains("amsterdam") || Regex("\\bnl\\b|[-_]nl[-_0-9]|[-_]nl$").containsMatchIn(n) -> "Netherlands" to "NL"
        n.contains("japan") || n.contains("tokyo") || Regex("\\bjp\\b|[-_]jp[-_0-9]|[-_]jp$").containsMatchIn(n) -> "Japan" to "JP"
        n.contains("united kingdom") || n.contains("london") || Regex("\\buk\\b|\\bgb\\b|[-_](uk|gb)[-_0-9]|[-_](uk|gb)$").containsMatchIn(n) -> "United Kingdom" to "GB"
        n.contains("france") || n.contains("paris") || Regex("\\bfr\\b|[-_]fr[-_0-9]|[-_]fr$").containsMatchIn(n) -> "France" to "FR"
        n.contains("canada") || n.contains("toronto") || Regex("\\bca\\b|[-_]ca[-_0-9]|[-_]ca$").containsMatchIn(n) -> "Canada" to "CA"
        n.contains("poland") || n.contains("warsaw") || Regex("\\bpl\\b|[-_]pl[-_0-9]|[-_]pl$").containsMatchIn(n) -> "Poland" to "PL"
        n.contains("romania") || Regex("\\bro\\b|[-_]ro[-_0-9]|[-_]ro$").containsMatchIn(n) -> "Romania" to "RO"
        n.contains("switzerland") || n.contains("zurich") || Regex("\\bch\\b|[-_]ch[-_0-9]|[-_]ch$").containsMatchIn(n) -> "Switzerland" to "CH"
        n.contains("india") || n.contains("mumbai") || Regex("\\bin\\b|[-_]in[-_0-9]|[-_]in$").containsMatchIn(n) -> "India" to "IN"
        n.contains("australia") || n.contains("sydney") || Regex("\\bau\\b|[-_]au[-_0-9]|[-_]au$").containsMatchIn(n) -> "Australia" to "AU"
        n.contains("uae") || n.contains("dubai") || Regex("\\bae\\b|[-_]ae[-_0-9]|[-_]ae$").containsMatchIn(n) -> "UAE" to "AE"
        else -> "" to ""
    }
}

/**
 * A real public OpenVPN relay server fetched live from VPNGate (https://www.vpngate.net/api/iphone/).
 */
data class VpnGateServer(
    val id: String,
    val hostName: String,
    val ip: String,
    val countryName: String,
    val countryCode: String,
    val speedMbps: Double,
    val pingMs: Int?,
    val score: Long,
    val sessions: Int,
    val ovpnConfig: String
)

/**
 * Country entry grouping live servers sorted by highest speed ("Always Max Speed").
 */
data class CountryLocationGroup(
    val countryCode: String,
    val countryName: String,
    val servers: List<VpnGateServer>
) {
    val fastestServer: VpnGateServer get() = servers.first()
    val bestSpeedMbps: Double get() = fastestServer.speedMbps
    val bestPingMs: Int? get() = fastestServer.pingMs
    val serverCount: Int get() = servers.size
}

/**
 * Real public anycast probe endpoints used for genuine TCP latency diagnostics.
 */
data class NetworkProbeNode(
    val id: String,
    val name: String,
    val host: String,
    val port: Int,
    val regionLabel: String,
    val pingMs: Int? = null
)

enum class VpnProtocol(
    val displayName: String,
    val shortName: String,
    val description: String,
    val speedRating: Int,
    val stealthRating: Int,
    val batteryRating: Int,
    val defaultPort: Int,
    val cipher: String
) {
    WIREGUARD(
        displayName = "WireGuard (GoBackend)",
        shortName = "WireGuard",
        description = "Active native engine via com.wireguard.android:tunnel. Curve25519 + ChaCha20-Poly1305 encryption.",
        speedRating = 5,
        stealthRating = 3,
        batteryRating = 5,
        defaultPort = 51820,
        cipher = "ChaCha20-Poly1305"
    ),
    AMNEZIAWG(
        displayName = "AmneziaWG (Planned)",
        shortName = "AmneziaWG",
        description = "Obfuscated WireGuard headers. Requires compatible AmneziaWG server peer.",
        speedRating = 4,
        stealthRating = 5,
        batteryRating = 4,
        defaultPort = 443,
        cipher = "ChaCha20-Poly1305"
    ),
    VLESS(
        displayName = "VLESS / Xray (Planned)",
        shortName = "VLESS",
        description = "TLS-wrapped proxy transport. Requires Xray-core backend integration.",
        speedRating = 4,
        stealthRating = 5,
        batteryRating = 4,
        defaultPort = 443,
        cipher = "XTLS-Reality"
    )
}

enum class DnsPreset(
    val displayName: String,
    val primaryIp: String,
    val secondaryIp: String,
    val subtitle: String
) {
    CLOUDFLARE("Cloudflare", "1.1.1.1", "1.0.0.1", "Fastest global lookup"),
    ADGUARD("AdGuard Shield", "94.140.14.14", "94.140.15.15", "Blocks ads & trackers"),
    QUAD9("Quad9 Security", "9.9.9.9", "149.112.112.112", "Blocks malware domains"),
    GOOGLE("Google Public", "8.8.8.8", "8.8.4.4", "Reliable anycast DNS"),
    CUSTOM("Custom DNS", "", "", "Enter your own resolver IP")
}

enum class ThemeMode(val label: String) {
    DARK("Midnight"),
    LIGHT("Arctic"),
    SYSTEM("System")
}

enum class AppColorPalette(
    val label: String,
    val subtitle: String,
    val previewHex: Long
) {
    CYAN("Electric Cyan", "Cyber obsidian & cyan", 0xFF00E5FF),
    EMERALD("Emerald Pulse", "Forest mint & deep teal", 0xFF00E676),
    VIOLET("Nebula Violet", "Indigo & electric purple", 0xFFA370FF),
    AMBER("Solar Amber", "Warm obsidian & gold", 0xFFFFB74D),
    CRIMSON("Crimson Blade", "Ruby stealth accent", 0xFFFF5277),
    OCEAN("Royal Ocean", "Cobalt & sapphire glow", 0xFF4C8DFF)
}

enum class ConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    DISCONNECTING
}

data class SplitTunnelApp(
    val packageName: String,
    val appName: String,
    val category: String
)

data class SpeedTestRecord(
    val id: String,
    val timestampLabel: String,
    val serverName: String,
    val protocolName: String,
    val downloadMbps: Double,
    val uploadMbps: Double,
    val pingMs: Int,
    val jitterMs: Int,
    val packetLossPct: Double
)

data class SecurityCheckItem(
    val id: String,
    val title: String,
    val detail: String,
    val status: SecurityCheckStatus
)

enum class SecurityCheckStatus {
    IDLE,
    CHECKING,
    PASSED,
    WARNING
}

data class SessionLogItem(
    val id: String,
    val serverName: String,
    val protocolName: String,
    val durationLabel: String,
    val dataUsedMb: Double,
    val endedAtLabel: String
)

data class WireGuardKeyPair(
    val publicKey: String,
    val privateKey: String,
    val generatedAtLabel: String
)
