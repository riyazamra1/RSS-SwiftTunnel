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
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Fetches live, real multi-country OpenVPN servers from VPNGate and uncensored
 * CDN/GitHub mirrors (when mobile ISPs reset direct vpngate.net connections),
 * merges them, and automatically ranks each country's relays by highest speed.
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
                ).take(5)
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

    private fun normalizeOvpnForMobile(raw: String): String {
        val filtered = raw.lineSequence()
            .filterNot { line ->
                val l = line.trim().lowercase()
                l.startsWith("#") ||
                    l.startsWith(";") ||
                    l.isEmpty() ||
                    l.startsWith("route-method") ||
                    l.startsWith("route-delay") ||
                    l.startsWith("block-outside-dns")
            }
            .joinToString("\n")
        return buildString {
            append(filtered)
            if (!filtered.contains("redirect-gateway")) {
                appendLine()
                append("redirect-gateway def1")
            }
            if (!filtered.contains("<auth-user-pass>")) {
                appendLine()
                appendLine("<auth-user-pass>")
                appendLine("vpn")
                appendLine("vpn")
                append("</auth-user-pass>")
            }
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
