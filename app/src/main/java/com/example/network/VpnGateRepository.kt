package com.example.network

import android.util.Base64
import com.example.model.CountryLocationGroup
import com.example.model.VpnGateServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Fetches live, real multi-country OpenVPN servers from VPNGate and mirrors
 * (when mobile ISPs reset direct vpngate.net connections), merges them,
 * normalizes .ovpn configs for OpenVPN 3 Android compatibility, and probes
 * TCP reachability so dead relays are skipped immediately.
 */
object VpnGateRepository {

    private val cdnClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val directClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    @Volatile
    private var cachedGroups: List<CountryLocationGroup> = emptyList()

    private val mirrorEndpoints = listOf(
        "https://cdn.jsdelivr.net/gh/GeorgeXie2333/vpngate-list-mirror@main/data/vpngate.csv",
        "https://raw.githubusercontent.com/GeorgeXie2333/vpngate-list-mirror/main/data/vpngate.csv",
        "https://cdn.statically.io/gh/GeorgeXie2333/vpngate-list-mirror/main/data/vpngate.csv"
    )

    private val directEndpoints = listOf(
        "https://www.vpngate.net/api/iphone/",
        "https://download.vpngate.jp/api/iphone/"
    )

    suspend fun fetchCountryGroups(): Result<List<CountryLocationGroup>> = withContext(Dispatchers.IO) {
        var lastError: Throwable? = null

        val allServers = coroutineScope {
            val mirrorJobs = mirrorEndpoints.map { url ->
                async {
                    fetchCsvFromUrl(url, cdnClient).onFailure { lastError = it }.getOrNull().orEmpty()
                }
            }
            val directJobs = directEndpoints.map { url ->
                async {
                    fetchCsvFromUrl(url, directClient).onFailure { lastError = it }.getOrNull().orEmpty()
                }
            }
            (mirrorJobs + directJobs).awaitAll().flatten()
        }

        val groups = groupAndRankServers(allServers)
        if (groups.isNotEmpty()) {
            cachedGroups = groups
            Result.success(groups)
        } else if (cachedGroups.isNotEmpty()) {
            Result.success(cachedGroups)
        } else {
            Result.failure(lastError ?: IOException("Unable to reach server directory"))
        }
    }

    /**
     * Probes TCP remotes in parallel to prioritize actually reachable relays over
     * stale/dead high-speed entries from the feed. UDP relays are kept intact.
     */
    suspend fun pickFastestReachableServers(
        servers: List<VpnGateServer>,
        maxCandidates: Int = 5
    ): List<VpnGateServer> = withContext(Dispatchers.IO) {
        if (servers.isEmpty()) return@withContext emptyList()
        val pool = servers.take(10)
        val probeResults = coroutineScope {
            pool.map { server ->
                async {
                    val endpoint = parseRemoteEndpoint(server.ovpnConfig)
                    val isTcp = server.ovpnConfig.lineSequence().any { line ->
                        val l = line.trim().lowercase()
                        l.startsWith("proto tcp")
                    }
                    val reachable = if (isTcp && endpoint != null) {
                        val ms = measureTcpReachabilityMs(endpoint.first, endpoint.second, timeoutMs = 2200)
                        ms
                    } else {
                        // UDP cannot be reliably TCP-probed; keep in candidate pool
                        0
                    }
                    Triple(server, reachable, isTcp)
                }
            }.awaitAll()
        }

        val reachableOnes = probeResults
            .filter { it.second != null }
            .sortedWith(
                compareBy<Triple<VpnGateServer, Int?, Boolean>> { if (it.third) 0 else 1 }
                    .thenByDescending { it.first.speedMbps }
                    .thenBy { it.second ?: Int.MAX_VALUE }
            )
            .map { it.first }

        return@withContext if (reachableOnes.isNotEmpty()) {
            reachableOnes.take(maxCandidates)
        } else {
            // Fall back to top ranked servers if network blocks raw TCP probes
            pool.take(maxCandidates)
        }
    }

    internal fun parseRemoteEndpoint(ovpn: String): Pair<String, Int>? {
        for (line in ovpn.lineSequence()) {
            val parts = line.trim().split(Regex("\\s+"))
            if (parts.size >= 3 && parts[0].equals("remote", ignoreCase = true)) {
                val host = parts[1].trim()
                val port = parts[2].trim().toIntOrNull() ?: continue
                if (host.isNotBlank() && port in 1..65535) return host to port
            }
        }
        return null
    }

    private fun measureTcpReachabilityMs(host: String, port: Int, timeoutMs: Int): Int? {
        return try {
            val start = System.nanoTime()
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), timeoutMs)
            }
            ((System.nanoTime() - start) / 1_000_000L).toInt().coerceAtLeast(1)
        } catch (_: Throwable) {
            null
        }
    }

    private fun fetchCsvFromUrl(url: String, client: OkHttpClient): Result<List<VpnGateServer>> {
        return try {
            val req = Request.Builder()
                .url(url)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                )
                .header("Accept", "text/plain,text/csv,*/*")
                .get()
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return Result.failure(IOException("HTTP ${resp.code}"))
                }
                val body = resp.body?.string().orEmpty()
                val parsed = parseCsvToServers(body)
                if (parsed.isEmpty()) {
                    Result.failure(IOException("Empty server feed"))
                } else {
                    Result.success(parsed)
                }
            }
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    internal fun parseCsvToCountryGroups(rawCsv: String): List<CountryLocationGroup> {
        return groupAndRankServers(parseCsvToServers(rawCsv))
    }

    private fun groupAndRankServers(servers: List<VpnGateServer>): List<CountryLocationGroup> {
        if (servers.isEmpty()) return emptyList()
        val dedupedByIp = servers
            .groupBy { it.ip }
            .mapNotNull { (_, list) -> list.maxByOrNull { it.speedMbps } }

        return dedupedByIp
            .groupBy { it.countryCode }
            .map { (code, list) ->
                val ranked = list.sortedWith(
                    compareByDescending<VpnGateServer> { it.speedMbps }
                        .thenBy { it.pingMs ?: Int.MAX_VALUE }
                        .thenByDescending { it.score }
                ).take(8)
                CountryLocationGroup(
                    countryCode = code,
                    countryName = ranked.first().countryName,
                    servers = ranked
                )
            }
            .sortedByDescending { it.bestSpeedMbps }
    }

    private fun parseCsvToServers(rawCsv: String): List<VpnGateServer> {
        val lines = rawCsv.lineSequence().toList()
        if (lines.size < 3) return emptyList()

        val servers = mutableListOf<VpnGateServer>()
        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("*") || trimmed.startsWith("#")) continue

            val cols = parseCsvRow(trimmed)
            if (cols.size < 15) continue

            val hostName = cols[0].trim()
            val ip = cols[1].trim()
            val score = cols[2].trim().toLongOrNull() ?: 0L
            val ping = cols[3].trim().toIntOrNull()?.takeIf { it > 0 }
            val speedBps = cols[4].trim().toDoubleOrNull() ?: 0.0
            val countryLong = cols[5].trim()
            val countryShort = cols[6].trim().uppercase()
            val sessions = cols[7].trim().toIntOrNull() ?: 0
            val base64Ovpn = cols.last().trim()

            if (ip.isBlank() || countryLong.isBlank() || countryShort.length != 2 || base64Ovpn.length < 32) {
                continue
            }

            val decodedOvpn = runCatching {
                String(Base64.decode(base64Ovpn, Base64.DEFAULT), Charsets.UTF_8)
            }.getOrNull() ?: continue

            if (!decodedOvpn.contains("remote ") || !decodedOvpn.contains("<ca>")) continue

            val cleanOvpn = normalizeOvpnForMobile(decodedOvpn)
            val speedMbps = ((speedBps / 1_000_000.0) * 10.0).roundToInt() / 10.0

            servers.add(
                VpnGateServer(
                    id = "${countryShort}_${ip}_$hostName",
                    hostName = hostName.ifBlank { ip },
                    ip = ip,
                    countryName = normalizeCountryName(countryLong),
                    countryCode = countryShort,
                    speedMbps = speedMbps,
                    pingMs = ping,
                    score = score,
                    sessions = sessions,
                    ovpnConfig = cleanOvpn
                )
            )
        }
        return servers
    }

    /**
     * Normalizes VPNGate .ovpn configs strictly for OpenVPN 3 C++ (`libovpn3.so`) on Android:
     *  - Removes inline `<auth-user-pass>` blocks & bare `auth-user-pass` lines (OpenVPN 3 rejects
     *    inline `<auth-user-pass>` XML tags in `eval_config`, and VPNGate embeds client `<cert>`/`<key>`).
     *  - Adds explicit `data-ciphers` & `data-ciphers-fallback` matching the server's `cipher`.
     *  - Removes desktop/Windows-only directives that cause parser errors or disconnects.
     *  - Ensures full tunnel routing (`redirect-gateway def1`) and reliable DNS (`1.1.1.1` / `1.0.0.1`).
     */
    internal fun normalizeOvpnForMobile(raw: String): String {
        val normalizedNewlines = raw.replace("\r\n", "\n").replace("\r", "\n")
        var insideAuthUserPassBlock = false
        var detectedCipher: String? = null
        var hasClient = false
        var hasDev = false
        var hasDataCiphers = false
        var hasDataCiphersFallback = false
        var hasRedirectGateway = false
        var hasDnsOption = false

        val cleanedLines = mutableListOf<String>()
        for (rawLine in normalizedNewlines.lineSequence()) {
            val trimmed = rawLine.trim()
            val lower = trimmed.lowercase()

            if (lower == "<auth-user-pass>") {
                insideAuthUserPassBlock = true
                continue
            }
            if (insideAuthUserPassBlock) {
                if (lower == "</auth-user-pass>") {
                    insideAuthUserPassBlock = false
                }
                continue
            }

            if (trimmed.isEmpty() || lower.startsWith("#") || lower.startsWith(";")) continue

            // Strip Windows/desktop/incompatible directives that break OpenVPN 3 eval_config
            if (
                lower.startsWith("route-method") ||
                lower.startsWith("route-delay") ||
                lower.startsWith("block-outside-dns") ||
                lower.startsWith("register-dns") ||
                lower.startsWith("setenv ") ||
                lower.startsWith("explicit-exit-notify") ||
                lower.startsWith("auth-user-pass") ||
                lower.startsWith("auth-nocache") ||
                lower.startsWith("askpass") ||
                lower.startsWith("management") ||
                lower.startsWith("log ") ||
                lower.startsWith("log-append") ||
                lower.startsWith("script-security") ||
                lower.startsWith("up ") ||
                lower.startsWith("down ")
            ) {
                continue
            }

            when {
                lower == "client" -> hasClient = true
                lower.startsWith("dev ") -> hasDev = true
                lower.startsWith("cipher ") -> {
                    detectedCipher = trimmed.substringAfter(" ").trim().uppercase().takeIf { it.isNotBlank() }
                }
                lower.startsWith("data-ciphers-fallback ") -> hasDataCiphersFallback = true
                lower.startsWith("data-ciphers ") -> hasDataCiphers = true
                lower.startsWith("redirect-gateway") -> hasRedirectGateway = true
                lower.startsWith("dhcp-option dns") -> hasDnsOption = true
            }

            cleanedLines.add(trimmed)
        }

        val fallbackCipher = detectedCipher ?: "AES-128-CBC"
        val cipherList = buildList {
            add("AES-256-GCM")
            add("AES-128-GCM")
            add("CHACHA20-POLY1305")
            add(fallbackCipher)
            add("AES-128-CBC")
            add("AES-256-CBC")
        }.distinct().joinToString(":")

        val headerDirectives = mutableListOf<String>()
        if (!hasClient) headerDirectives.add("client")
        if (!hasDev) headerDirectives.add("dev tun")
        if (!hasDataCiphers) headerDirectives.add("data-ciphers $cipherList")
        if (!hasDataCiphersFallback) headerDirectives.add("data-ciphers-fallback $fallbackCipher")
        if (!hasRedirectGateway) headerDirectives.add("redirect-gateway def1")
        if (!hasDnsOption) {
            headerDirectives.add("dhcp-option DNS 1.1.1.1")
            headerDirectives.add("dhcp-option DNS 1.0.0.1")
        }

        // Insert options before the first inline XML block (<ca>, <cert>, <key>, etc.)
        val firstInlineIdx = cleanedLines.indexOfFirst { it.startsWith("<") }
        return if (firstInlineIdx >= 0) {
            (cleanedLines.subList(0, firstInlineIdx) + headerDirectives + cleanedLines.subList(firstInlineIdx, cleanedLines.size))
                .joinToString("\n")
        } else {
            (cleanedLines + headerDirectives).joinToString("\n")
        }
    }

    private fun normalizeCountryName(raw: String): String {
        return when {
            raw.contains("Korea Republic", ignoreCase = true) -> "South Korea"
            raw.contains("Russian Federation", ignoreCase = true) -> "Russia"
            raw.contains("Viet Nam", ignoreCase = true) -> "Vietnam"
            raw.contains("United Kingdom", ignoreCase = true) -> "United Kingdom"
            raw.contains("United States", ignoreCase = true) -> "United States"
            else -> raw
        }
    }

    private fun parseCsvRow(line: String): List<String> {
        val out = ArrayList<String>(16)
        val sb = StringBuilder()
        var inQuotes = false
        for (ch in line) {
            when {
                ch == '"' -> inQuotes = !inQuotes
                ch == ',' && !inQuotes -> {
                    out.add(sb.toString())
                    sb.setLength(0)
                }
                else -> sb.append(ch)
            }
        }
        out.add(sb.toString())
        return out
    }
}
