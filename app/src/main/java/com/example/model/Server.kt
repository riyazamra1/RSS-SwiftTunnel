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
    val lastPingMs: Int? = null
)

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
