package com.example.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.example.model.SecurityCheckItem
import com.example.model.SecurityCheckStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import org.json.JSONObject
import java.io.IOException
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Locale
import java.util.Random
import java.util.concurrent.TimeUnit
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class RealNetworkSnapshot(
    val transportLabel: String,
    val isOnline: Boolean,
    val isVpnTransportActive: Boolean,
    val dnsServers: List<String>,
    val hasIpv6Address: Boolean
)

data class PublicIpGeoInfo(
    val ip: String,
    val country: String = "",
    val countryCode: String = "",
    val city: String = "",
    val isp: String = ""
)

data class PingStats(
    val avgPingMs: Int,
    val jitterMs: Int,
    val packetLossPct: Double
)

data class SpeedProgressUpdate(
    val phaseLabel: String,
    val liveMbps: Double,
    val progress: Float,
    val sample: Double? = null,
    val pingStats: PingStats? = null,
    val finalDownloadMbps: Double? = null,
    val finalUploadMbps: Double? = null
)

object RealNetworkEngine {

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val shortTimeoutClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    fun getNetworkSnapshot(context: Context): RealNetworkSnapshot {
        return runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return RealNetworkSnapshot("Unknown", false, false, emptyList(), false)
            val active = cm.activeNetwork
                ?: return RealNetworkSnapshot("Offline", false, false, emptyList(), false)
            val caps = cm.getNetworkCapabilities(active)
            val link = cm.getLinkProperties(active)

            val isVpn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
            val transport = when {
                isVpn && caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> "VPN + Wi-Fi"
                isVpn && caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true -> "VPN + Cellular"
                isVpn -> "VPN Active"
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> "Wi-Fi"
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true -> "Cellular"
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true -> "Ethernet"
                else -> "Online"
            }
            val online = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            val dns = link?.dnsServers?.mapNotNull { it.hostAddress } ?: emptyList()
            val hasIpv6 = link?.linkAddresses?.any { it.address is Inet6Address && !it.address.isLinkLocalAddress } == true

            RealNetworkSnapshot(
                transportLabel = transport,
                isOnline = online,
                isVpnTransportActive = isVpn,
                dnsServers = dns,
                hasIpv6Address = hasIpv6
            )
        }.getOrElse {
            RealNetworkSnapshot("Unknown", false, false, emptyList(), false)
        }
    }

    private fun findActiveVpnNetwork(context: Context?): Network? {
        if (context == null) return null
        return runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return null
            val active = cm.activeNetwork
            if (active != null && cm.getNetworkCapabilities(active)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true) {
                return active
            }
            @Suppress("DEPRECATION")
            cm.allNetworks.firstOrNull { net ->
                cm.getNetworkCapabilities(net)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
            }
        }.getOrNull()
    }

    fun evictPooledConnections() {
        runCatching { httpClient.connectionPool.evictAll() }
        runCatching { shortTimeoutClient.connectionPool.evictAll() }
    }

    private fun createSpeedTestClient(
        context: Context?,
        connectTimeoutSec: Long,
        readTimeoutSec: Long
    ): OkHttpClient {
        val vpnNet = findActiveVpnNetwork(context) ?: return if (readTimeoutSec <= 10L) shortTimeoutClient else httpClient
        return OkHttpClient.Builder()
            .connectTimeout(connectTimeoutSec, TimeUnit.SECONDS)
            .readTimeout(readTimeoutSec, TimeUnit.SECONDS)
            .writeTimeout(readTimeoutSec, TimeUnit.SECONDS)
            .connectionPool(ConnectionPool(2, 15, TimeUnit.SECONDS))
            .cache(null)
            .retryOnConnectionFailure(true)
            .socketFactory(vpnNet.socketFactory)
            .dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> {
                    return runCatching { vpnNet.getAllByName(hostname).toList() }
                        .getOrElse { Dns.SYSTEM.lookup(hostname) }
                }
            })
            .build()
    }

    private fun createClientForIpLookup(context: Context?, forceFresh: Boolean): OkHttpClient {
        if (!forceFresh && context == null) return shortTimeoutClient
        if (forceFresh) {
            evictPooledConnections()
        }
        val vpnNet = findActiveVpnNetwork(context)
        return OkHttpClient.Builder()
            .connectTimeout(7, TimeUnit.SECONDS)
            .readTimeout(7, TimeUnit.SECONDS)
            .writeTimeout(7, TimeUnit.SECONDS)
            .connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS))
            .cache(null)
            .retryOnConnectionFailure(false)
            .apply {
                if (vpnNet != null) {
                    socketFactory(vpnNet.socketFactory)
                    dns(object : Dns {
                        override fun lookup(hostname: String): List<InetAddress> {
                            return runCatching { vpnNet.getAllByName(hostname).toList() }
                                .getOrElse { Dns.SYSTEM.lookup(hostname) }
                        }
                    })
                }
            }
            .build()
    }

    private fun ipLookupRequest(url: String, acceptJson: Boolean = false): Request {
        return Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Android) RSS-SwiftTunnel/1.0")
            .header("Connection", "close")
            .header("Cache-Control", "no-cache, no-store")
            .apply {
                if (acceptJson) header("Accept", "application/json")
            }
            .get()
            .build()
    }

    suspend fun fetchPublicIp(context: Context? = null, forceFresh: Boolean = false): Result<String> =
        withContext(Dispatchers.IO) {
            val client = createClientForIpLookup(context, forceFresh)
            val urls = listOf(
                "https://api.ipify.org",
                "https://icanhazip.com",
                "https://checkip.amazonaws.com",
                "https://ifconfig.me/ip"
            )
            var lastError: Throwable? = null
            for (url in urls) {
                try {
                    client.newCall(ipLookupRequest(url)).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val ip = resp.body?.string()?.trim().orEmpty()
                            if (ip.isNotBlank() && ip.length <= 45) {
                                return@withContext Result.success(ip)
                            }
                        }
                    }
                } catch (e: Throwable) {
                    lastError = e
                }
            }
            Result.failure(lastError ?: IOException("Unable to reach public IP service"))
        }

    suspend fun fetchPublicIpGeo(context: Context? = null, forceFresh: Boolean = false): Result<PublicIpGeoInfo> =
        withContext(Dispatchers.IO) {
            val client = createClientForIpLookup(context, forceFresh)

            // 1. ipinfo.io (very fast, rarely blocks mobile carrier IPs)
            runCatching {
                client.newCall(ipLookupRequest("https://ipinfo.io/json", acceptJson = true)).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val obj = JSONObject(resp.body?.string().orEmpty())
                        val ip = obj.optString("ip").trim()
                        if (ip.isNotBlank()) {
                            val cc = obj.optString("country").trim().uppercase()
                            val countryName = if (cc.length == 2) {
                                Locale("", cc).displayCountry.ifBlank { cc }
                            } else cc
                            return@withContext Result.success(
                                PublicIpGeoInfo(
                                    ip = ip,
                                    country = countryName,
                                    countryCode = cc,
                                    city = obj.optString("city").trim(),
                                    isp = obj.optString("org").trim()
                                )
                            )
                        }
                    }
                }
            }

            // 2. ipwho.is
            runCatching {
                client.newCall(ipLookupRequest("https://ipwho.is/", acceptJson = true)).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val obj = JSONObject(resp.body?.string().orEmpty())
                        val success = obj.optBoolean("success", true)
                        val ip = obj.optString("ip").trim()
                        if (success && ip.isNotBlank()) {
                            val conn = obj.optJSONObject("connection")
                            return@withContext Result.success(
                                PublicIpGeoInfo(
                                    ip = ip,
                                    country = obj.optString("country").trim(),
                                    countryCode = obj.optString("country_code").trim().uppercase(),
                                    city = obj.optString("city").trim(),
                                    isp = conn?.optString("isp")?.trim().orEmpty()
                                )
                            )
                        }
                    }
                }
            }

            // 3. freeipapi.com
            runCatching {
                client.newCall(ipLookupRequest("https://freeipapi.com/api/json", acceptJson = true)).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val obj = JSONObject(resp.body?.string().orEmpty())
                        val ip = obj.optString("ipAddress").trim()
                        if (ip.isNotBlank()) {
                            val cc = obj.optString("countryCode").trim().uppercase()
                            return@withContext Result.success(
                                PublicIpGeoInfo(
                                    ip = ip,
                                    country = obj.optString("countryName").trim(),
                                    countryCode = cc,
                                    city = obj.optString("cityName").trim()
                                )
                            )
                        }
                    }
                }
            }

            // 4. ipapi.co
            runCatching {
                client.newCall(ipLookupRequest("https://ipapi.co/json/", acceptJson = true)).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val obj = JSONObject(resp.body?.string().orEmpty())
                        val ip = obj.optString("ip").trim()
                        if (ip.isNotBlank()) {
                            return@withContext Result.success(
                                PublicIpGeoInfo(
                                    ip = ip,
                                    country = obj.optString("country_name").trim(),
                                    countryCode = obj.optString("country_code").trim().uppercase(),
                                    city = obj.optString("city").trim(),
                                    isp = obj.optString("org").trim()
                                )
                            )
                        }
                    }
                }
            }

            // 5. 1.1.1.1 trace fallback (always gives IP + 2-letter country code without JSON API limits)
            runCatching {
                client.newCall(ipLookupRequest("https://1.1.1.1/cdn-cgi/trace")).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val lines = resp.body?.string().orEmpty().lineSequence()
                            .mapNotNull { line ->
                                val idx = line.indexOf('=')
                                if (idx > 0) line.substring(0, idx) to line.substring(idx + 1).trim() else null
                            }.toMap()
                        val ip = lines["ip"].orEmpty()
                        val cc = lines["loc"].orEmpty().uppercase()
                        if (ip.isNotBlank()) {
                            val countryName = if (cc.length == 2) {
                                Locale("", cc).displayCountry.ifBlank { cc }
                            } else ""
                            return@withContext Result.success(
                                PublicIpGeoInfo(
                                    ip = ip,
                                    country = countryName,
                                    countryCode = cc
                                )
                            )
                        }
                    }
                }
            }

            fetchPublicIp(context, forceFresh).map { ip -> PublicIpGeoInfo(ip = ip) }
        }

    suspend fun measureTcpPingMs(host: String, port: Int, timeoutMs: Int = 2500): Int? =
        withContext(Dispatchers.IO) {
            val cleanHost = host.trim().removePrefix("[").removeSuffix("]")
            if (cleanHost.isBlank()) return@withContext null
            var socket: Socket? = null
            return@withContext try {
                val startNs = System.nanoTime()
                socket = Socket()
                socket.connect(InetSocketAddress(cleanHost, port), timeoutMs)
                val rttMs = ((System.nanoTime() - startNs) / 1_000_000.0).roundToInt()
                rttMs.coerceAtLeast(1)
            } catch (_: Throwable) {
                null
            } finally {
                runCatching { socket?.close() }
            }
        }

    suspend fun measureEndpointPingMs(endpoint: String): Int? = withContext(Dispatchers.IO) {
        val trimmed = endpoint.trim()
        if (trimmed.isBlank()) return@withContext null
        val host: String
        val port: Int
        if (trimmed.startsWith("[") && trimmed.contains("]:")) {
            host = trimmed.substringAfter("[").substringBefore("]:")
            port = trimmed.substringAfter("]:").toIntOrNull() ?: 443
        } else {
            val idx = trimmed.lastIndexOf(':')
            if (idx > 0) {
                host = trimmed.substring(0, idx)
                port = trimmed.substring(idx + 1).toIntOrNull() ?: 443
            } else {
                host = trimmed
                port = 443
            }
        }
        // Try the configured port first (note: WireGuard uses UDP so TCP may fail; fallback to TCP 443 on same host for real RTT)
        measureTcpPingMs(host, port, 1800) ?: measureTcpPingMs(host, 443, 1800) ?: measureTcpPingMs(host, 80, 1800)
    }

    private fun Request.Builder.withSpeedTestGetHeaders(referer: String? = null): Request.Builder {
        this.header(
            "User-Agent",
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
        )
            .header("Accept", "*/*")
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("Accept-Encoding", "identity")
            .header("Cache-Control", "no-cache")
            .header("Pragma", "no-cache")
        if (!referer.isNullOrBlank()) {
            this.header("Referer", referer)
        }
        return this
    }

    private fun Request.Builder.withSpeedTestPostHeaders(origin: String, referer: String): Request.Builder =
        withSpeedTestGetHeaders(referer)
            .header("Origin", origin)

    private data class DownloadMirror(
        val label: String,
        val url: String,
        val expectedBytes: Long,
        val referer: String? = null
    )

    suspend fun runCloudflareSpeedTest(
        context: Context? = null,
        onProgress: suspend (SpeedProgressUpdate) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val probeClient = createSpeedTestClient(context, 7, 8)
            val transferClient = createSpeedTestClient(context, 8, 25)
            // 1. Real Ping & Jitter (5 probes with Cloudflare, 1.1.1.1, and Google generate_204 fallbacks)
            onProgress(
                SpeedProgressUpdate(
                    phaseLabel = "Probing edge latency...",
                    liveMbps = 0.0,
                    progress = 0.06f
                )
            )
            val rtts = mutableListOf<Double>()
            var failures = 0
            val totalProbes = 5
            for (i in 1..totalProbes) {
                if (!currentCoroutineContext().isActive) return@withContext Result.failure(IOException("Cancelled"))
                val probeUrls = listOf(
                    "https://connectivitycheck.gstatic.com/generate_204",
                    "https://1.1.1.1/cdn-cgi/trace",
                    "https://www.cloudflare.com/cdn-cgi/trace"
                )
                var probeOk = false
                for (url in probeUrls) {
                    try {
                        val req = Request.Builder()
                            .url(url)
                            .withSpeedTestGetHeaders()
                            .get()
                            .build()
                        val t0 = System.nanoTime()
                        probeClient.newCall(req).execute().use { resp ->
                            if (resp.isSuccessful) {
                                val rtt = (System.nanoTime() - t0) / 1_000_000.0
                                rtts.add(rtt)
                                probeOk = true
                            }
                        }
                        if (probeOk) break
                    } catch (_: Throwable) {
                        // try next probe URL
                    }
                }
                if (!probeOk) failures++
                onProgress(
                    SpeedProgressUpdate(
                        phaseLabel = "Probing latency ($i/$totalProbes)...",
                        liveMbps = 0.0,
                        progress = 0.06f + (i * 0.03f)
                    )
                )
            }

            if (rtts.isEmpty()) {
                return@withContext Result.failure(IOException("No internet connection — cannot reach speed test servers"))
            }

            val avgPing = rtts.average().roundToInt().coerceAtLeast(1)
            val variance = rtts.map { (it - rtts.average()).pow(2.0) }.average()
            val jitter = sqrt(variance).roundToInt()
            val lossPct = ((failures.toDouble() / totalProbes.toDouble()) * 1000.0).roundToInt() / 10.0
            val pingStats = PingStats(avgPing, jitter, lossPct)

            onProgress(
                SpeedProgressUpdate(
                    phaseLabel = "Starting real download test...",
                    liveMbps = 0.0,
                    progress = 0.22f,
                    pingStats = pingStats
                )
            )

            // 2. Real Download — Cloudflare without Origin WAF trigger + fast global 10 Gbps CDN mirrors capped at 8 MB read
            val targetDownloadBytes = 8_000_000L
            val mirrors = listOf(
                DownloadMirror(
                    label = "Edge CDN",
                    url = "https://speed.cloudflare.com/__down?bytes=8000000&t=${System.nanoTime()}",
                    expectedBytes = targetDownloadBytes,
                    referer = "https://speed.cloudflare.com/"
                ),
                DownloadMirror(
                    label = "CacheFly CDN",
                    url = "https://cachefly.cachefly.net/10mb.test",
                    expectedBytes = targetDownloadBytes
                ),
                DownloadMirror(
                    label = "Hetzner EU",
                    url = "https://fsn1-speed.hetzner.com/100MB.bin",
                    expectedBytes = targetDownloadBytes
                ),
                DownloadMirror(
                    label = "Hetzner US",
                    url = "https://ash-speed.hetzner.com/100MB.bin",
                    expectedBytes = targetDownloadBytes
                ),
                DownloadMirror(
                    label = "OVH CDN",
                    url = "https://proof.ovh.net/files/10Mb.dat",
                    expectedBytes = targetDownloadBytes
                )
            )

            var dlTotalBytes = 0L
            var dlElapsedSec = 0.0
            var usedDownloadServer = ""
            var lastDownloadError: String? = null

            for (mirror in mirrors) {
                if (!currentCoroutineContext().isActive) return@withContext Result.failure(IOException("Cancelled"))
                try {
                    val dlReq = Request.Builder()
                        .url(mirror.url)
                        .withSpeedTestGetHeaders(mirror.referer)
                        .get()
                        .build()

                    val startNs = System.nanoTime()
                    var lastEmitNs = startNs
                    var readBytes = 0L
                    var succeeded = false

                    transferClient.newCall(dlReq).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            lastDownloadError = "${mirror.label} HTTP ${resp.code}"
                            return@use
                        }
                        val stream = resp.body?.byteStream()
                        if (stream == null) {
                            lastDownloadError = "${mirror.label} empty response"
                            return@use
                        }
                        val buf = ByteArray(32 * 1024)
                        while (currentCoroutineContext().isActive) {
                            val read = stream.read(buf)
                            if (read == -1) break
                            readBytes += read
                            val now = System.nanoTime()
                            val elapsedSec = (now - startNs) / 1_000_000_000.0
                            if (now - lastEmitNs >= 180_000_000L && elapsedSec > 0.08) {
                                val mbps = ((readBytes * 8.0) / elapsedSec) / 1_000_000.0
                                val rounded = (mbps * 10.0).roundToInt() / 10.0
                                val frac = (readBytes.toFloat() / mirror.expectedBytes.toFloat()).coerceIn(0f, 1f)
                                val targetMb = mirror.expectedBytes / 1_000_000.0
                                onProgress(
                                    SpeedProgressUpdate(
                                        phaseLabel = "Downloading (${mirror.label})... ${String.format("%.1f", readBytes / 1_000_000.0)} / ${String.format("%.1f", targetMb)} MB",
                                        liveMbps = rounded,
                                        progress = 0.22f + (frac * 0.42f),
                                        sample = rounded
                                    )
                                )
                                lastEmitNs = now
                            }
                            if (readBytes >= targetDownloadBytes || (elapsedSec > 10.0 && readBytes > 250_000L)) break
                        }
                        if (readBytes > 64 * 1024L) {
                            dlTotalBytes = readBytes
                            dlElapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.05)
                            usedDownloadServer = mirror.label
                            succeeded = true
                        } else {
                            lastDownloadError = "${mirror.label} returned too little data"
                        }
                    }

                    if (succeeded) break
                } catch (e: Throwable) {
                    lastDownloadError = "${mirror.label}: ${e.message ?: "network error"}"
                }
            }

            if (dlTotalBytes == 0L) {
                return@withContext Result.failure(IOException("Download failed (${lastDownloadError ?: "unreachable"})"))
            }

            val finalDl = ((((dlTotalBytes * 8.0) / dlElapsedSec) / 1_000_000.0) * 10.0).roundToInt() / 10.0

            onProgress(
                SpeedProgressUpdate(
                    phaseLabel = "Starting real upload test...",
                    liveMbps = finalDl,
                    progress = 0.65f,
                    finalDownloadMbps = finalDl
                )
            )

            // 3. Real Upload — Cloudflare first (2 MB), fallback to httpbin/postman-echo (1 MB)
            val uploadTargets = listOf(
                Triple("Cloudflare", "https://speed.cloudflare.com/__up", 2_000_000),
                Triple("Postman Echo", "https://postman-echo.com/post", 1_000_000),
                Triple("HTTPBin", "https://httpbin.org/post", 1_000_000)
            )

            var finalUl = 0.0
            var uploadSucceeded = false
            var lastUploadError: String? = null

            for ((label, url, totalBytes) in uploadTargets) {
                if (!currentCoroutineContext().isActive) return@withContext Result.failure(IOException("Cancelled"))
                try {
                    val payload = ByteArray(totalBytes)
                    Random(42L).nextBytes(payload)

                    val ulStartNs = System.nanoTime()
                    var ulLastEmitNs = ulStartNs
                    var ulSentBytes = 0L

                    val body = object : RequestBody() {
                        override fun contentType() = "application/octet-stream".toMediaType()
                        override fun contentLength() = totalBytes.toLong()
                        override fun writeTo(sink: BufferedSink) {
                            var offset = 0
                            val chunk = 32 * 1024
                            while (offset < totalBytes) {
                                val count = minOf(chunk, totalBytes - offset)
                                sink.write(payload, offset, count)
                                offset += count
                                ulSentBytes += count
                                val now = System.nanoTime()
                                val elapsedSec = (now - ulStartNs) / 1_000_000_000.0
                                if (now - ulLastEmitNs >= 180_000_000L && elapsedSec > 0.08) {
                                    val mbps = ((ulSentBytes * 8.0) / elapsedSec) / 1_000_000.0
                                    val rounded = (mbps * 10.0).roundToInt() / 10.0
                                    val frac = (ulSentBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                                    kotlinx.coroutines.runBlocking {
                                        onProgress(
                                            SpeedProgressUpdate(
                                                phaseLabel = "Uploading ($label)... ${String.format("%.1f", ulSentBytes / 1_000_000.0)} / ${String.format("%.1f", totalBytes / 1_000_000.0)} MB",
                                                liveMbps = rounded,
                                                progress = 0.65f + (frac * 0.32f),
                                                sample = rounded
                                            )
                                        )
                                    }
                                    ulLastEmitNs = now
                                }
                            }
                        }
                    }

                    val referer = if (label == "Cloudflare") "https://speed.cloudflare.com/" else url
                    val origin = if (label == "Cloudflare") "https://speed.cloudflare.com" else url.substringBefore("/post")
                    val ulReq = Request.Builder()
                        .url(url)
                        .withSpeedTestPostHeaders(origin = origin, referer = referer)
                        .post(body)
                        .build()

                    transferClient.newCall(ulReq).execute().use { resp ->
                        if (resp.isSuccessful && ulSentBytes > 0L) {
                            val ulElapsedSec = ((System.nanoTime() - ulStartNs) / 1_000_000_000.0).coerceAtLeast(0.05)
                            finalUl = ((((ulSentBytes * 8.0) / ulElapsedSec) / 1_000_000.0) * 10.0).roundToInt() / 10.0
                            uploadSucceeded = true
                        } else {
                            lastUploadError = "$label HTTP ${resp.code}"
                        }
                    }
                    if (uploadSucceeded) break
                } catch (e: Throwable) {
                    lastUploadError = "$label: ${e.message ?: "network error"}"
                }
            }

            if (!uploadSucceeded) {
                // Still complete with real download result instead of discarding the entire test
                onProgress(
                    SpeedProgressUpdate(
                        phaseLabel = "Download complete via $usedDownloadServer (upload blocked: ${lastUploadError ?: "error"})",
                        liveMbps = finalDl,
                        progress = 1f,
                        finalDownloadMbps = finalDl,
                        finalUploadMbps = 0.0
                    )
                )
                return@withContext Result.success(Unit)
            }

            onProgress(
                SpeedProgressUpdate(
                    phaseLabel = "Real speed test complete ($usedDownloadServer)",
                    liveMbps = finalDl,
                    progress = 1f,
                    finalDownloadMbps = finalDl,
                    finalUploadMbps = finalUl
                )
            )
            Result.success(Unit)
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    suspend fun runRealSecurityAudit(
        context: Context,
        hasActiveProfile: Boolean,
        isWireGuardUp: Boolean,
        configuredDns: String,
        onStep: suspend (List<SecurityCheckItem>) -> Unit
    ) = withContext(Dispatchers.IO) {
        val checks = mutableListOf(
            SecurityCheckItem("vpn", "VPN Interface (TUN)", "Checking ConnectivityManager TRANSPORT_VPN", SecurityCheckStatus.CHECKING),
            SecurityCheckItem("ip", "Public IP Lookup", "Waiting...", SecurityCheckStatus.IDLE),
            SecurityCheckItem("dns", "Live DNS Resolution", "Waiting...", SecurityCheckStatus.IDLE),
            SecurityCheckItem("ipv6", "IPv6 Exposure Check", "Waiting...", SecurityCheckStatus.IDLE)
        )
        onStep(checks.toList())

        val snapshot = getNetworkSnapshot(context)
        val vpnActive = snapshot.isVpnTransportActive || isWireGuardUp
        checks[0] = checks[0].copy(
            status = if (vpnActive) SecurityCheckStatus.PASSED else SecurityCheckStatus.WARNING,
            detail = if (vpnActive) {
                "Active encrypted VPN transport detected"
            } else if (!hasActiveProfile) {
                "No WireGuard profile imported yet — add a .conf tunnel"
            } else {
                "VPN interface is currently disconnected"
            }
        )
        checks[1] = checks[1].copy(status = SecurityCheckStatus.CHECKING, detail = "Querying api.ipify.org...")
        onStep(checks.toList())

        val ipRes = fetchPublicIp(context, forceFresh = true)
        checks[1] = checks[1].copy(
            status = if (ipRes.isSuccess && vpnActive) SecurityCheckStatus.PASSED else SecurityCheckStatus.WARNING,
            detail = ipRes.fold(
                onSuccess = { ip -> if (vpnActive) "Tunneled exit IP: $ip" else "Current ISP IP exposed: $ip" },
                onFailure = { err -> "IP lookup failed: ${err.message ?: "offline"}" }
            )
        )
        checks[2] = checks[2].copy(status = SecurityCheckStatus.CHECKING, detail = "Resolving cloudflare.com...")
        onStep(checks.toList())

        val vpnNet = findActiveVpnNetwork(context)
        val dnsResult = runCatching {
            val t0 = System.nanoTime()
            val addrs = if (vpnNet != null) {
                runCatching { vpnNet.getAllByName("cloudflare.com") }.getOrElse { InetAddress.getAllByName("cloudflare.com") }
            } else {
                InetAddress.getAllByName("cloudflare.com")
            }
            val ms = ((System.nanoTime() - t0) / 1_000_000.0).roundToInt()
            Pair(addrs.firstOrNull()?.hostAddress.orEmpty(), ms)
        }
        val activeDnsList = snapshot.dnsServers.joinToString(", ").ifBlank { "System default" }
        checks[2] = checks[2].copy(
            status = if (dnsResult.isSuccess && vpnActive) SecurityCheckStatus.PASSED else if (dnsResult.isSuccess) SecurityCheckStatus.WARNING else SecurityCheckStatus.WARNING,
            detail = dnsResult.fold(
                onSuccess = { (addr, ms) -> "Resolved $addr in ${ms}ms • DNS: $activeDnsList (cfg: $configuredDns)" },
                onFailure = { "DNS resolution failed (check connection)" }
            )
        )
        checks[3] = checks[3].copy(status = SecurityCheckStatus.CHECKING, detail = "Inspecting LinkProperties IPv6...")
        onStep(checks.toList())

        checks[3] = checks[3].copy(
            status = if (!snapshot.hasIpv6Address || vpnActive) SecurityCheckStatus.PASSED else SecurityCheckStatus.WARNING,
            detail = when {
                vpnActive && snapshot.hasIpv6Address -> "IPv6 present and routed under VPN"
                snapshot.hasIpv6Address -> "Global IPv6 address active on ISP interface"
                else -> "No unencrypted global IPv6 address detected"
            }
        )
        onStep(checks.toList())
    }
}
