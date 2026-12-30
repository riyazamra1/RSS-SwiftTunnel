package com.example.network

import android.util.Base64
import com.example.model.CountryLocationGroup
import com.example.model.VpnGateServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Fetches live, real multi-country OpenVPN servers from the public VPNGate directory
 * (University of Tsukuba academic VPN relay project — no login or account required)
 * and automatically ranks servers in each country by highest bandwidth & lowest latency.
 */
object VpnGateRepository {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val endpoints = listOf(
        "https://www.vpngate.net/api/iphone/",
        "https://download.vpngate.jp/api/iphone/"
    )

    suspend fun fetchCountryGroups(): Result<List<CountryLocationGroup>> = withContext(Dispatchers.IO) {
        var lastError: Throwable? = null
        for (url in endpoints) {
            try {
                val req = Request.Builder()
                    .url(url)
                    .header(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                    )
                    .get()
                    .build()

                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        lastError = IOException("VPNGate HTTP ${resp.code}")
                        return@use
                    }
                    val body = resp.body?.string().orEmpty()
                    val groups = parseCsvToCountryGroups(body)
                    if (groups.isNotEmpty()) {
                        return@withContext Result.success(groups)
                    } else {
                        lastError = IOException("No valid servers returned")
                    }
                }
            } catch (e: Throwable) {
                lastError = e
            }
        }
        Result.failure(lastError ?: IOException("Unable to fetch live country servers"))
    }

    internal fun parseCsvToCountryGroups(rawCsv: String): List<CountryLocationGroup> {
        val lines = rawCsv.lineSequence().toList()
        if (lines.size < 3) return emptyList()

        val servers = mutableListOf<VpnGateServer>()
        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("*") || trimmed.startsWith("#")) continue

            val cols = parseCsvRow(trimmed)
            // Standard VPNGate CSV format has 15 columns; col 14 is OpenVPN_ConfigData_Base64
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

        // Group by country, and inside each country put the highest-speed + lowest-ping server first
        return servers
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
