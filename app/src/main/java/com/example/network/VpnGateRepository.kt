package com.example.network

import android.content.Context
import android.util.Base64
import com.example.model.CountryLocationGroup
import com.example.model.VpnGateServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt

/**
 * Fetches live, real multi-country OpenVPN servers from VPNGate and fast mirrors.
 * Waits cleanly for the official live VPNGate directory so stale mirror relays do not
 * shadow working live servers, persists the latest directory to disk for instant startup,
 * normalizes .ovpn configs strictly for OpenVPN 3 Android, and probes REAL OpenVPN
 * protocol handshakes (both TCP and UDP) before connecting.
 */
object VpnGateRepository {

    private const val CACHE_FILE_NAME = "vpngate_directory_cache.csv"
    private const val SEED_ASSET_NAME = "vpngate_seed.csv"

    private val random = SecureRandom()

    private val cdnClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val directClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    @Volatile
    private var cachedGroups: List<CountryLocationGroup> = emptyList()

    private data class FeedEndpoint(
        val url: String,
        val isCdn: Boolean,
        val isOfficial: Boolean
    )

    private val fastEndpoints = listOf(
        FeedEndpoint("https://www.vpngate.net/api/iphone/", isCdn = false, isOfficial = true),
        FeedEndpoint("https://download.vpngate.jp/api/iphone/", isCdn = false, isOfficial = true),
        FeedEndpoint("https://raw.githubusercontent.com/GeorgeXie2333/vpngate-list-mirror/main/data/vpngate.csv", isCdn = true, isOfficial = false),
        FeedEndpoint("https://cdn.jsdelivr.net/gh/GeorgeXie2333/vpngate-list-mirror@main/data/vpngate.csv", isCdn = true, isOfficial = false)
    )

    fun loadCachedGroupsFromDisk(context: Context): List<CountryLocationGroup> {
        if (cachedGroups.isNotEmpty()) return cachedGroups
        // Expire cached directory after 90 minutes so offline/dead relays do not linger
        val maxCacheAgeMs = 90L * 60L * 1000L
        val diskGroups = runCatching {
            val file = File(context.filesDir, CACHE_FILE_NAME)
            val isFresh = (System.currentTimeMillis() - file.lastModified()) in 0L..maxCacheAgeMs
            if (!file.exists() || file.length() < 100L || !isFresh) return@runCatching emptyList()
            val rawCsv = file.readText(Charsets.UTF_8)
            groupAndRankServers(parseCsvToServers(rawCsv))
        }.getOrDefault(emptyList())

        val resolved = if (diskGroups.isNotEmpty()) {
            diskGroups
        } else {
            runCatching {
                context.assets.open(SEED_ASSET_NAME).bufferedReader(Charsets.UTF_8).use { reader ->
                    groupAndRankServers(parseCsvToServers(reader.readText()))
                }
            }.getOrDefault(emptyList())
        }

        if (resolved.isNotEmpty()) {
            cachedGroups = resolved
        }
        return resolved
    }

    private fun saveCacheToDisk(context: Context?, rawCsv: String) {
        if (context == null || rawCsv.length < 200) return
        runCatching {
            val file = File(context.filesDir, CACHE_FILE_NAME)
            file.writeText(rawCsv, Charsets.UTF_8)
        }
    }

    /**
     * Fetches live endpoints in parallel, waiting up to 5s after the fast mirror for an
     * official VPNGate feed so fresh live relays take precedence over stale mirror entries.
     */
    suspend fun fetchCountryGroups(context: Context? = null): Result<List<CountryLocationGroup>> =
        withContext(Dispatchers.IO) {
            var lastError: Throwable? = null
            data class LoadedFeed(
                val isOfficial: Boolean,
                val rawCsv: String,
                val groups: List<CountryLocationGroup>
            )
            val liveFeeds = java.util.Collections.synchronizedList(mutableListOf<LoadedFeed>())

            coroutineScope {
                val firstWinner = CompletableDeferred<Unit>()
                val remainingTotal = AtomicInteger(fastEndpoints.size)
                val remainingOfficial = AtomicInteger(fastEndpoints.count { it.isOfficial })
                val hasOfficialSuccess = AtomicBoolean(false)

                val jobs = fastEndpoints.map { endpoint ->
                    launch {
                        val client = if (endpoint.isCdn) cdnClient else directClient
                        val res = fetchRawCsvAndParse(endpoint.url, client)
                        res.fold(
                            onSuccess = { pair ->
                                liveFeeds.add(LoadedFeed(endpoint.isOfficial, pair.first, pair.second))
                                if (endpoint.isOfficial) {
                                    hasOfficialSuccess.set(true)
                                }
                                firstWinner.complete(Unit)
                            },
                            onFailure = { err ->
                                if (err !is CancellationException) {
                                    lastError = err
                                }
                            }
                        )
                        if (endpoint.isOfficial) {
                            remainingOfficial.decrementAndGet()
                        }
                        if (remainingTotal.decrementAndGet() == 0) {
                            firstWinner.complete(Unit)
                        }
                    }
                }

                try {
                    firstWinner.await()
                    // Allow official live VPNGate feeds up to 5s to arrive if a fast mirror won first
                    if (liveFeeds.isNotEmpty() && !hasOfficialSuccess.get() && remainingOfficial.get() > 0) {
                        withTimeoutOrNull(5000L) {
                            while (!hasOfficialSuccess.get() && remainingOfficial.get() > 0 && remainingTotal.get() > 0) {
                                delay(100L)
                            }
                        }
                    }
                } finally {
                    jobs.forEach { it.cancel() }
                }
            }

            if (liveFeeds.isNotEmpty()) {
                // Prioritize official feeds first so fresher IPs/configs win deduplication
                val sortedFeeds = synchronized(liveFeeds) {
                    liveFeeds.sortedByDescending { it.isOfficial }
                }
                val combinedServers = sortedFeeds
                    .flatMap { feed -> feed.groups.flatMap { it.servers } }
                val liveGroups = groupAndRankServers(combinedServers)
                val primaryRaw = sortedFeeds.first().rawCsv
                cachedGroups = liveGroups
                saveCacheToDisk(context, primaryRaw)
                Result.success(liveGroups)
            } else if (cachedGroups.isNotEmpty()) {
                Result.success(cachedGroups)
            } else {
                val disk = if (context != null) loadCachedGroupsFromDisk(context) else emptyList()
                if (disk.isNotEmpty()) {
                    Result.success(disk)
                } else {
                    Result.failure(lastError ?: IOException("Unable to reach server directory"))
                }
            }
        }

    /**
     * Probes real OpenVPN handshakes (`P_CONTROL_HARD_RESET_CLIENT_V2`) across both TCP and UDP
     * relays in parallel so dead, blocked, or RST-dropping relays are rejected immediately.
     * Ranks carrier-friendly TCP relays (especially ports 443/992/995) ahead of UDP when verified.
     */
    suspend fun pickFastestReachableServers(
        servers: List<VpnGateServer>,
        maxCandidates: Int = 6
    ): List<VpnGateServer> = withContext(Dispatchers.IO) {
        if (servers.isEmpty()) return@withContext emptyList()
        val pool = servers.take(16)
        data class ProbeOutcome(
            val server: VpnGateServer,
            val rttMs: Int?,
            val isTcp: Boolean,
            val port: Int
        )
        val probeResults = coroutineScope {
            pool.map { server ->
                async {
                    val (isTcp, endpoint) = parseRemoteProtocolAndEndpoint(server.ovpnConfig)
                    val rttMs = if (endpoint != null) {
                        probeOpenVpnHandshakeMs(
                            host = endpoint.first,
                            port = endpoint.second,
                            isTcp = isTcp,
                            timeoutMs = 2600
                        )
                    } else {
                        null
                    }
                    ProbeOutcome(
                        server = server,
                        rttMs = rttMs,
                        isTcp = isTcp,
                        port = endpoint?.second ?: 0
                    )
                }
            }.awaitAll()
        }

        return@withContext probeResults
            .filter { it.rttMs != null }
            .sortedWith(
                compareBy<ProbeOutcome> { outcome ->
                    when {
                        outcome.isTcp && outcome.port in setOf(443, 992, 995, 465, 8443) -> 0
                        outcome.isTcp -> 1
                        else -> 2
                    }
                }
                    .thenBy { it.rttMs ?: Int.MAX_VALUE }
                    .thenByDescending { it.server.speedMbps }
            )
            .map { it.server }
            .take(maxCandidates)
    }

    /**
     * Picks top verified OpenVPN candidates across the highest-speed countries for automatic
     * carrier-block fallback when WireGuard UDP is blocked by a mobile ISP.
     */
    suspend fun pickBestGlobalOpenVpnCandidates(
        groups: List<CountryLocationGroup>,
        maxCandidates: Int = 6
    ): List<VpnGateServer> = withContext(Dispatchers.IO) {
        val candidatePool = groups
            .take(6)
            .flatMap { group -> group.servers.take(3) }
            .distinctBy { it.ip }
        pickFastestReachableServers(candidatePool, maxCandidates = maxCandidates)
    }

    internal fun parseRemoteEndpoint(ovpn: String): Pair<String, Int>? =
        parseRemoteProtocolAndEndpoint(ovpn).second

    internal fun parseRemoteProtocolAndEndpoint(ovpn: String): Pair<Boolean, Pair<String, Int>?> {
        var isTcp = false
        var endpoint: Pair<String, Int>? = null
        for (rawLine in ovpn.lineSequence()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith(";")) continue
            val parts = trimmed.split(Regex("\\s+"))
            when {
                parts[0].equals("proto", ignoreCase = true) && parts.size >= 2 -> {
                    isTcp = parts[1].lowercase().startsWith("tcp")
                }
                parts[0].equals("remote", ignoreCase = true) && parts.size >= 3 && endpoint == null -> {
                    val host = parts[1].trim()
                    val port = parts[2].trim().toIntOrNull()
                    if (host.isNotBlank() && port != null && port in 1..65535) {
                        endpoint = host to port
                    }
                }
            }
        }
        return isTcp to endpoint
    }

    internal fun buildOpenVpnHardResetV2Packet(): ByteArray {
        val pkt = ByteArray(14)
        pkt[0] = (7 shl 3).toByte() // P_CONTROL_HARD_RESET_CLIENT_V2 (opcode = 7, key_id = 0)
        val sid = ByteArray(8)
        random.nextBytes(sid)
        System.arraycopy(sid, 0, pkt, 1, 8)
        // pkt[9] = 0x00 (packet_id_array_len = 0), pkt[10..13] = 0 (packet_id = 0)
        return pkt
    }

    internal fun isValidOpenVpnControlOpcode(opcode: Int): Boolean =
        opcode == 5 || opcode == 7 || opcode == 8 || opcode == 9

    private fun probeOpenVpnHandshakeMs(
        host: String,
        port: Int,
        isTcp: Boolean,
        timeoutMs: Int
    ): Int? {
        val resetPkt = buildOpenVpnHardResetV2Packet()
        return if (isTcp) {
            try {
                val startNs = System.nanoTime()
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host, port), timeoutMs)
                    socket.soTimeout = timeoutMs
                    val framed = ByteArray(2 + resetPkt.size)
                    framed[0] = ((resetPkt.size shr 8) and 0xFF).toByte()
                    framed[1] = (resetPkt.size and 0xFF).toByte()
                    System.arraycopy(resetPkt, 0, framed, 2, resetPkt.size)
                    val out = socket.getOutputStream()
                    out.write(framed)
                    out.flush()

                    val buf = ByteArray(64)
                    val read = socket.getInputStream().read(buf)
                    if (read < 3) return null
                    val opcode = (buf[2].toInt() and 0xFF) shr 3
                    if (!isValidOpenVpnControlOpcode(opcode)) return null
                }
                ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
            } catch (_: Throwable) {
                null
            }
        } else {
            var socket: DatagramSocket? = null
            try {
                val startNs = System.nanoTime()
                val addr = InetAddress.getByName(host)
                socket = DatagramSocket()
                socket.soTimeout = timeoutMs
                socket.send(DatagramPacket(resetPkt, resetPkt.size, addr, port))
                val recvBuf = ByteArray(128)
                val recvPkt = DatagramPacket(recvBuf, recvBuf.size)
                socket.receive(recvPkt)
                if (recvPkt.length < 14) return null
                val opcode = (recvBuf[0].toInt() and 0xFF) shr 3
                if (!isValidOpenVpnControlOpcode(opcode)) return null
                ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
            } catch (_: Throwable) {
                null
            } finally {
                runCatching { socket?.close() }
            }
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
            .mapNotNull { (_, list) -> list.firstOrNull() }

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
