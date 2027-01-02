package com.example.network

import android.content.Context
import android.util.Base64
import com.example.model.CountryLocationGroup
import com.example.model.VpnGateServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt

/**
 * Fetches live, real multi-country OpenVPN servers from VPNGate and fast mirrors.
 * Uses first-success-wins racing so countries appear in <1s over mobile data,
 * persists the latest directory to disk for instant startup display, normalizes
 * .ovpn configs strictly for OpenVPN 3 Android, and probes TCP reachability.
 */
object VpnGateRepository {

    private const val CACHE_FILE_NAME = "vpngate_directory_cache.csv"
    private const val SEED_ASSET_NAME = "vpngate_seed.csv"

    private val cdnClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val directClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    @Volatile
    private var cachedGroups: List<CountryLocationGroup> = emptyList()

    // Prioritized live endpoints (verified HTTP 200; removed redirecting statically.io)
    private val fastEndpoints = listOf(
        "https://raw.githubusercontent.com/GeorgeXie2333/vpngate-list-mirror/main/data/vpngate.csv" to true,
        "https://cdn.jsdelivr.net/gh/GeorgeXie2333/vpngate-list-mirror@main/data/vpngate.csv" to true,
        "https://www.vpngate.net/api/iphone/" to false,
        "https://download.vpngate.jp/api/iphone/" to false
    )

    fun loadCachedGroupsFromDisk(context: Context): List<CountryLocationGroup> {
        if (cachedGroups.isNotEmpty()) return cachedGroups
        // 1. Try previously fetched live directory saved on device
        val diskGroups = runCatching {
            val file = File(context.filesDir, CACHE_FILE_NAME)
            if (!file.exists() || file.length() < 100L) return@runCatching emptyList()
            val rawCsv = file.readText(Charsets.UTF_8)
            groupAndRankServers(parseCsvToServers(rawCsv))
        }.getOrDefault(emptyList())

        // 2. Fall back to bundled real VPNGate snapshot so countries open in 0ms with zero spinner
        val seedGroups = runCatching {
            context.assets.open(SEED_ASSET_NAME).bufferedReader(Charsets.UTF_8).use { reader ->
                groupAndRankServers(parseCsvToServers(reader.readText()))
            }
        }.getOrDefault(emptyList())

        val combined = mergeGroupsPreferPrimary(primary = diskGroups, fallback = seedGroups)
        if (combined.isNotEmpty()) {
            cachedGroups = combined
        }
        return combined
    }

    private fun mergeGroupsPreferPrimary(
        primary: List<CountryLocationGroup>,
        fallback: List<CountryLocationGroup>
    ): List<CountryLocationGroup> {
        if (primary.isEmpty()) return fallback
        if (fallback.isEmpty()) return primary
        val map = LinkedHashMap<String, CountryLocationGroup>()
        primary.forEach { map[it.countryCode] = it }
        fallback.forEach { fb ->
            if (!map.containsKey(fb.countryCode)) {
                map[fb.countryCode] = fb
            }
        }
        return map.values.sortedByDescending { it.bestSpeedMbps }
    }

    private fun saveCacheToDisk(context: Context?, rawCsv: String) {
        if (context == null || rawCsv.length < 200) return
        runCatching {
            val file = File(context.filesDir, CACHE_FILE_NAME)
            file.writeText(rawCsv, Charsets.UTF_8)
        }
    }

    /**
     * Races all live endpoints in parallel and returns immediately on the FIRST valid
     * country directory received, cancelling the remaining downloads to save mobile data.
     */
    suspend fun fetchCountryGroups(context: Context? = null, allowCachedFallback: Boolean = true): Result<List<CountryLocationGroup>> =
        withContext(Dispatchers.IO) {
            var lastError: Throwable? = null

            val winner = coroutineScope {
                val resultDeferred = CompletableDeferred<Pair<String, List<CountryLocationGroup>>?>()
                val remaining = AtomicInteger(fastEndpoints.size)
                val supervisor = SupervisorJob()

                val jobs = fastEndpoints.map { (url, isCdn) ->
                    launch(supervisor) {
                        val client = if (isCdn) cdnClient else directClient
                        val res = fetchRawCsvAndParse(url, client)
                        res.fold(
                            onSuccess = { (raw, groups) ->
                                if (resultDeferred.complete(raw to groups)) {
                                    // Cancel slower endpoints as soon as first valid feed arrives
                                    supervisor.cancel()
                                }
                            },
                            onFailure = { err ->
                                if (err !is CancellationException) {
                                    lastError = err
                                }
                                if (remaining.decrementAndGet() == 0) {
                                    resultDeferred.complete(null)
                                }
                            }
                        )
                    }
                }

                try {
                    resultDeferred.await()
                } finally {
                    jobs.forEach { it.cancel() }
                    supervisor.cancel()
                }
            }

            if (winner != null && winner.second.isNotEmpty()) {
                val existing = if (cachedGroups.isNotEmpty()) {
                    cachedGroups
                } else if (context != null) {
                    loadCachedGroupsFromDisk(context)
                } else {
                    emptyList()
                }
                val merged = mergeGroupsPreferPrimary(primary = winner.second, fallback = existing)
                cachedGroups = merged
                saveCacheToDisk(context, winner.first)
                Result.success(merged)
            } else if (allowCachedFallback && cachedGroups.isNotEmpty()) {
                Result.success(cachedGroups)
            } else if (allowCachedFallback) {
                val disk = if (context != null) loadCachedGroupsFromDisk(context) else emptyList()
                if (disk.isNotEmpty()) Result.success(disk)
                else Result.failure(lastError ?: IOException("Unable to reach live VPN server directory"))
            } else {
                Result.failure(lastError ?: IOException("Unable to reach live VPN server directory; cached relays were not used"))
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
        val pool = servers.take(24)
        val probeResults = coroutineScope {
            pool.map { server ->
                async {
                    val endpoint = parseRemoteEndpoint(server.ovpnConfig)
                    val isTcp = server.ovpnConfig.lineSequence().any { line ->
                        line.trim().lowercase().startsWith("proto tcp")
                    }
                    val reachable = if (isTcp && endpoint != null) {
                        measureTcpReachabilityMs(endpoint.first, endpoint.second, timeoutMs = 2200)
                    } else {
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

    private fun fetchRawCsvAndParse(
        url: String,
        client: OkHttpClient
    ): Result<Pair<String, List<CountryLocationGroup>>> {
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
                val groups = groupAndRankServers(parseCsvToServers(body))
                if (groups.isEmpty()) {
                    Result.failure(IOException("Empty server feed"))
                } else {
                    Result.success(body to groups)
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
                ).take(24)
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
     *  - Removes inline `<auth-user-pass>` blocks & bare `auth-user-pass` lines.
     *  - Adds explicit `data-ciphers` & `data-ciphers-fallback` matching the server's `cipher`.
     *  - Removes desktop/Windows-only directives.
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
