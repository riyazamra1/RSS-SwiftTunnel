package com.example.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class GitHubReleaseInfo(
    val tagName: String,
    val title: String,
    val body: String,
    val publishedAt: String,
    val htmlUrl: String,
    val apkName: String?,
    val apkDownloadUrl: String?,
    val apkSizeBytes: Long
)

sealed class UpdateCheckResult {
    data class UpdateAvailable(val release: GitHubReleaseInfo) : UpdateCheckResult()
    data class UpToDate(val latestTag: String) : UpdateCheckResult()
    data class Error(val message: String) : UpdateCheckResult()
}

/**
 * Policy-compliant GitHub Releases update checker.
 * Queries GitHub's official REST API and opens release/APK URLs in the user's browser or
 * system downloader via ACTION_VIEW (no REQUEST_INSTALL_PACKAGES or silent APK execution).
 */
object GitHubUpdateManager {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val slugRegex = Regex("^[A-Za-z0-9._-]+/[A-Za-z0-9._-]+$")

    fun normalizeRepoSlug(rawInput: String): String {
        val trimmed = rawInput.trim()
            .removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
            .removePrefix("github.com/")
            .removeSuffix(".git")
            .trim('/')
        return trimmed
    }

    fun isValidRepoSlug(slug: String): Boolean = slugRegex.matches(slug)

    suspend fun checkLatestRelease(
        rawRepo: String = BuildConfig.GITHUB_REPO_SLUG,
        currentVersion: String = BuildConfig.VERSION_NAME
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        val slug = normalizeRepoSlug(rawRepo)
        if (!isValidRepoSlug(slug)) {
            return@withContext UpdateCheckResult.Error("Automatic updates not configured for this build")
        }

        val endpoints = listOf(
            "https://api.github.com/repos/$slug/releases/latest",
            "https://api.github.com/repos/$slug/releases?per_page=5"
        )

        var lastErrorMsg: String? = null
        for (url in endpoints) {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "RSS-SwiftTunnel/$currentVersion")
                .get()
                .build()

            val result = runCatching {
                client.newCall(request).execute().use { response ->
                    when (response.code) {
                        404 -> {
                            lastErrorMsg = "No app updates available yet"
                            return@use null
                        }
                        403 -> return@withContext UpdateCheckResult.Error("Update server busy. Please try again later.")
                    }
                    if (!response.isSuccessful) {
                        lastErrorMsg = "Update server unavailable (HTTP ${response.code})"
                        return@use null
                    }
                    val jsonText = response.body?.string()?.trim().orEmpty()
                    val obj: JSONObject? = if (jsonText.startsWith("[")) {
                        val arr = org.json.JSONArray(jsonText)
                        var picked: JSONObject? = null
                        for (i in 0 until arr.length()) {
                            val cand = arr.getJSONObject(i)
                            if (!cand.optBoolean("draft", false)) {
                                picked = cand
                                break
                            }
                        }
                        picked
                    } else if (jsonText.startsWith("{")) {
                        JSONObject(jsonText)
                    } else {
                        null
                    }

                    if (obj == null) {
                        lastErrorMsg = "No app updates available yet"
                        return@use null
                    }

                    val tag = obj.optString("tag_name").trim()
                    if (tag.isEmpty()) {
                        lastErrorMsg = "Latest update package has no version tag"
                        return@use null
                    }
                    val htmlUrl = obj.optString("html_url").trim()
                    val rawTitle = obj.optString("name").trim().ifBlank { tag }
                    val title = sanitizeReleaseTitle(rawTitle, tag)
                    val rawBody = obj.optString("body").trim()
                    val cleanBody = formatWhatsNewLines(rawBody).joinToString("\n")
                    val publishedAt = obj.optString("published_at").take(10)

                    var apkName: String? = null
                    var apkUrl: String? = null
                    var apkSize = 0L
                    var bestScore = -1
                    val abis = android.os.Build.SUPPORTED_ABIS.map { it.lowercase() }
                    val assets = obj.optJSONArray("assets")
                    if (assets != null) {
                        for (i in 0 until assets.length()) {
                            val a = assets.getJSONObject(i)
                            val name = a.optString("name")
                            if (name.endsWith(".apk", ignoreCase = true)) {
                                val dl = a.optString("browser_download_url")
                                if (isSafeGitHubUrl(dl)) {
                                    val lower = name.lowercase()
                                    val score = when {
                                        lower.contains("universal") -> 10
                                        abis.any { abi -> lower.contains(abi) } -> 8
                                        !lower.contains("armeabi") && !lower.contains("arm64") &&
                                            !lower.contains("x86") -> 6
                                        else -> 2
                                    }
                                    if (score > bestScore) {
                                        bestScore = score
                                        apkName = name
                                        apkUrl = dl
                                        apkSize = a.optLong("size", 0L)
                                    }
                                }
                            }
                        }
                    }

                    val safeHtmlUrl = if (isSafeGitHubUrl(htmlUrl)) htmlUrl else ""
                    val info = GitHubReleaseInfo(
                        tagName = tag,
                        title = title,
                        body = cleanBody,
                        publishedAt = publishedAt,
                        htmlUrl = safeHtmlUrl,
                        apkName = apkName,
                        apkDownloadUrl = apkUrl,
                        apkSizeBytes = apkSize
                    )

                    if (compareVersions(tag, currentVersion) > 0) {
                        UpdateCheckResult.UpdateAvailable(info)
                    } else {
                        UpdateCheckResult.UpToDate(tag)
                    }
                }
            }.getOrElse { err ->
                lastErrorMsg = err.message ?: "Unable to check for updates right now"
                null
            }

            if (result != null) return@withContext result
        }

        UpdateCheckResult.Error(lastErrorMsg ?: "No updates available right now")
    }

    fun sanitizeReleaseTitle(rawTitle: String, tagName: String): String {
        val trimmed = rawTitle.trim()
        val containsUrlOrSlug = trimmed.contains("http", ignoreCase = true) ||
            trimmed.contains("github", ignoreCase = true) ||
            trimmed.contains("/")
        return when {
            trimmed.isBlank() || containsUrlOrSlug -> "RSS SwiftTunnel $tagName"
            trimmed.equals(tagName, ignoreCase = true) -> "RSS SwiftTunnel $tagName"
            trimmed.contains("SwiftTunnel", ignoreCase = true) -> trimmed
            else -> "RSS SwiftTunnel $tagName"
        }
    }

    fun formatWhatsNewLines(rawBody: String): List<String> {
        val fallback = listOf(
            "Faster and more reliable VPN server connections",
            "In-place update installation that preserves all saved settings",
            "Performance, visual polish, and stability improvements"
        )
        if (rawBody.isBlank()) return fallback

        val cleaned = rawBody
            .replace("\r\n", "\n")
            .lineSequence()
            .mapNotNull { line ->
                val trimmed = line.trim()
                val lower = trimmed.lowercase()
                if (trimmed.isBlank()) return@mapNotNull null
                if (lower.startsWith("## ") || lower.startsWith("### ") || lower.startsWith("# ")) return@mapNotNull null
                if (lower.contains("full changelog") || lower.contains("compare/")) return@mapNotNull null
                if (lower.contains("new contributors") || lower.contains("made their first contribution")) return@mapNotNull null

                var item = trimmed
                    .replace(Regex("^[-*•+]\\s+"), "")
                    .replace(Regex("^\\d+\\.\\s+"), "")
                    // Strip "by @user in https://..." and bare GitHub URLs
                    .replace(Regex("\\s+by\\s+@[A-Za-z0-9_-]+(?:\\s+in\\s+https?://\\S+)?", RegexOption.IGNORE_CASE), "")
                    .replace(Regex("\\s+in\\s+https?://\\S+", RegexOption.IGNORE_CASE), "")
                    .replace(Regex("https?://\\S+", RegexOption.IGNORE_CASE), "")
                    .replace(Regex("@[A-Za-z0-9_-]+"), "")
                    .replace(Regex("\\(#\\d+\\)"), "")
                    .replace(Regex("`([^`]*)`"), "$1")
                    .replace("**", "")
                    .replace("__", "")
                    .trim()
                    .trimEnd('.', ' ', ',', ':')

                val itemLower = item.lowercase()
                if (item.isBlank() ||
                    item.length < 4 ||
                    itemLower == "what's changed" ||
                    itemLower == "whats changed" ||
                    itemLower == "release notes" ||
                    itemLower.contains("github") ||
                    itemLower.contains("repository")
                ) {
                    null
                } else {
                    item
                }
            }
            .distinct()
            .take(8)
            .toList()

        return if (cleaned.isNotEmpty()) cleaned else fallback
    }

    /**
     * Compares two semantic version strings (e.g., "v2.1.0" vs "1.0").
     * Returns > 0 if remoteTag is newer than currentVersion.
     */
    fun compareVersions(remoteTag: String, currentVersion: String): Int {
        val remoteParts = parseNumericParts(remoteTag)
        val currentParts = parseNumericParts(currentVersion)
        val maxLen = maxOf(remoteParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (r != c) return r.compareTo(c)
        }
        return 0
    }

    private fun parseNumericParts(version: String): List<Int> {
        val cleaned = version.trim().removePrefix("v").removePrefix("V")
        return Regex("\\d+")
            .findAll(cleaned.substringBefore('-').substringBefore('+'))
            .mapNotNull { it.value.toIntOrNull() }
            .toList()
    }

    private fun isSafeGitHubUrl(url: String): Boolean {
        if (!url.startsWith("https://", ignoreCase = true)) return false
        val host = runCatching { Uri.parse(url).host?.lowercase().orEmpty() }.getOrDefault("")
        return host == "github.com" || host.endsWith(".github.com") || host.endsWith(".githubusercontent.com")
    }

    fun openExternalUrl(context: Context, url: String): Boolean {
        if (!isSafeGitHubUrl(url)) return false
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun safeApkFileName(tagName: String): String {
        val safeTag = tagName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "latest" }
        return "SwiftTunnel-$safeTag.apk"
    }

    fun getAppUpdateDownloadsDir(context: Context): java.io.File? =
        context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS)

    fun isValidApkFile(
        context: Context,
        file: java.io.File,
        expectedSizeBytes: Long = 0L
    ): Boolean = runCatching {
        if (!file.exists() || !file.isFile || !file.canRead()) return@runCatching false
        val len = file.length()
        if (len < 100_000L) return@runCatching false
        if (expectedSizeBytes > 0L && len != expectedSizeBytes) return@runCatching false

        val zipOk = runCatching {
            java.util.zip.ZipFile(file).use { zip ->
                zip.getEntry("AndroidManifest.xml") != null &&
                    zip.getEntry("resources.arsc") != null &&
                    zip.getEntry("classes.dex") != null
            }
        }.getOrDefault(false)
        if (!zipOk) return@runCatching false

        val archiveInfo = runCatching {
            context.packageManager.getPackageArchiveInfo(file.absolutePath, 0)
        }.getOrNull()
        if (archiveInfo != null && archiveInfo.packageName != context.packageName) {
            return@runCatching false
        }
        true
    }.getOrDefault(false)

    fun findCachedValidApk(context: Context, release: GitHubReleaseInfo): java.io.File? {
        val fileName = safeApkFileName(release.tagName)
        val candidates = buildList {
            getAppUpdateDownloadsDir(context)?.let { add(java.io.File(it, fileName)) }
            runCatching {
                add(
                    java.io.File(
                        android.os.Environment.getExternalStoragePublicDirectory(
                            android.os.Environment.DIRECTORY_DOWNLOADS
                        ),
                        fileName
                    )
                )
            }
        }
        return candidates.firstOrNull { isValidApkFile(context, it, release.apkSizeBytes) }
    }

    fun pruneOtherUpdateApks(context: Context, keepFileName: String) {
        val dir = getAppUpdateDownloadsDir(context) ?: return
        dir.listFiles()?.forEach { file ->
            if (file.isFile &&
                file.name.startsWith("SwiftTunnel-") &&
                file.name.endsWith(".apk", ignoreCase = true) &&
                file.name != keepFileName
            ) {
                runCatching { file.delete() }
            }
        }
    }
}
