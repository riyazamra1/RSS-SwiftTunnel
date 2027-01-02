package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.ui.rsskit.RssShapes
import com.example.ui.rsskit.RssSizes
import com.example.ui.rsskit.RssSpacing
import com.example.ui.rsskit.RssStatusBadge
import com.example.ui.rsskit.RssTone
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SwiftTheme
import com.example.update.GitHubReleaseInfo
import java.util.Locale

@Composable
fun UpdateAvailableDialog(
    release: GitHubReleaseInfo,
    isAlreadyDownloaded: Boolean = false,
    onStartDownload: (GitHubReleaseInfo) -> Unit,
    onInstallUpdate: () -> Unit = {},
    onSkipVersion: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sizeMb = if (release.apkSizeBytes > 0L) {
        String.format(Locale.US, "%.1f MB", release.apkSizeBytes / 1_048_576.0)
    } else null
    val displayTitle = com.example.update.GitHubUpdateManager.sanitizeReleaseTitle(
        release.title,
        release.tagName
    )
    val whatsNewLines = com.example.update.GitHubUpdateManager.formatWhatsNewLines(release.body)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                RssStatusBadge(
                    label = if (isAlreadyDownloaded) {
                        "Ready to Install • ${release.tagName}"
                    } else {
                        "Update Available • ${release.tagName}"
                    },
                    tone = RssTone.SUCCESS,
                    showDot = true
                )
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.titleLarge
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(RssSpacing.sm)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "v${BuildConfig.VERSION_NAME} → ${release.tagName}",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.primary
                    )
                    val metaSuffix = listOfNotNull(
                        sizeMb,
                        release.publishedAt.takeIf { it.isNotBlank() }
                    ).joinToString(" • ")
                    if (metaSuffix.isNotBlank()) {
                        Text(
                            text = metaSuffix,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Clean "What's New" section (no repository URLs or developer metadata)
                Surface(
                    shape = RssShapes.tile,
                    color = MaterialTheme.colorScheme.background.copy(alpha = 0.68f),
                    border = BorderStroke(RssSizes.borderThin, SwiftTheme.colors.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(RssSpacing.sm),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "WHAT'S NEW",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.primary
                        )
                        whatsNewLines.forEach { bullet ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Text(
                                    text = "•",
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                    color = SwiftTheme.colors.success
                                )
                                Text(
                                    text = bullet,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                Text(
                    text = if (isAlreadyDownloaded) {
                        "Already downloaded and verified. Tap Install Update to upgrade in place while keeping all profiles and settings."
                    } else {
                        "Downloads once in the background and installs cleanly over your current app without deleting your saved profiles or settings."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            if (isAlreadyDownloaded) {
                Button(
                    onClick = onInstallUpdate,
                    modifier = Modifier.testTag("install_cached_update_button")
                ) {
                    Text("Install Update")
                }
            } else if (release.apkDownloadUrl != null) {
                Button(
                    onClick = { onStartDownload(release) },
                    modifier = Modifier.testTag("download_release_apk_button")
                ) {
                    Text(if (sizeMb != null) "Download ($sizeMb)" else "Download Update")
                }
            } else {
                TextButton(onClick = onDismiss) {
                    Text("Close")
                }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = {
                        onSkipVersion(release.tagName)
                        onDismiss()
                    }
                ) {
                    Text("Skip")
                }
                TextButton(onClick = onDismiss) {
                    Text("Later")
                }
            }
        }
    )
}

@Composable
fun DownloadDetailsDialog(
    release: GitHubReleaseInfo?,
    isDownloading: Boolean,
    progress: Float,
    downloadedBytes: Long,
    totalBytes: Long,
    speedBytesPerSec: Long,
    etaSeconds: Long,
    downloadFilePath: String?,
    downloadErrorMessage: String? = null,
    onInstallUpdate: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onRetryDownload: () -> Unit = {},
    onCancelDownload: () -> Unit,
    onDismiss: () -> Unit
) {
    val hasError = !isDownloading && !downloadErrorMessage.isNullOrBlank()
    val downloadedMb = downloadedBytes / 1_048_576.0
    val totalMb = if (totalBytes > 0L) totalBytes / 1_048_576.0 else (release?.apkSizeBytes ?: 0L) / 1_048_576.0
    val remainMb = (totalMb - downloadedMb).coerceAtLeast(0.0)
    val speedKb = speedBytesPerSec / 1024.0
    val speedLabel = if (speedKb >= 1024.0) {
        String.format(Locale.US, "%.1f MB/s", speedKb / 1024.0)
    } else {
        String.format(Locale.US, "%.0f KB/s", speedKb)
    }
    val etaLabel = if (etaSeconds > 0L) {
        val m = etaSeconds / 60
        val s = etaSeconds % 60
        if (m > 0) "${m}m ${s}s" else "${s}s"
    } else "Calculating..."

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = when {
                        isDownloading -> "Downloading Update..."
                        hasError -> "Download Failed"
                        else -> "Ready to Install"
                    },
                    style = MaterialTheme.typography.titleLarge
                )
                RssStatusBadge(
                    label = when {
                        isDownloading -> "${(progress * 100).toInt()}%"
                        hasError -> "Error"
                        else -> "Ready"
                    },
                    tone = when {
                        isDownloading -> RssTone.PRIMARY
                        hasError -> RssTone.ERROR
                        else -> RssTone.SUCCESS
                    }
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(RssSpacing.sm)
            ) {
                if (isDownloading) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(90.dp)) {
                        CircularProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.size(90.dp),
                            strokeWidth = 8.dp,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                        Text(
                            text = "${(progress * 100).toInt()}%",
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFamily),
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                }

                if (hasError) {
                    Surface(
                        shape = RssShapes.tile,
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
                        border = BorderStroke(RssSizes.borderThin, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = downloadErrorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(RssSpacing.sm)
                        )
                    }
                }

                Surface(
                    shape = RssShapes.tile,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(RssSpacing.sm),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (release != null) {
                                com.example.update.GitHubUpdateManager.sanitizeReleaseTitle(release.title, release.tagName)
                            } else {
                                "RSS SwiftTunnel Update"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                text = "Downloaded:",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = String.format(Locale.US, "%.1f MB / %.1f MB", downloadedMb, totalMb),
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                text = "Remaining Size:",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = String.format(Locale.US, "%.1f MB", remainMb),
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily)
                            )
                        }
                        if (isDownloading) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    text = "Speed:",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = speedLabel,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily)
                                )
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    text = "Remaining Time:",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = etaLabel,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily)
                                )
                            }
                        }
                    }
                }

                Text(
                    text = when {
                        isDownloading -> "Download continues in background even if app is closed."
                        hasError -> "Could not start or complete the update. Tap Retry below."
                        else -> "Downloaded once & verified. Tap Install Update to upgrade in place while keeping all your profiles and settings."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            when {
                isDownloading -> {
                    OutlinedButton(
                        onClick = onCancelDownload,
                        modifier = Modifier.testTag("cancel_download_button")
                    ) {
                        Text("Cancel Download")
                    }
                }
                hasError -> {
                    Button(
                        onClick = onRetryDownload,
                        modifier = Modifier.testTag("retry_download_button")
                    ) {
                        Text("Retry")
                    }
                }
                else -> {
                    Button(
                        onClick = onInstallUpdate,
                        modifier = Modifier.testTag("install_update_button")
                    ) {
                        Text("Install Update")
                    }
                }
            }
        },
        dismissButton = {
            when {
                isDownloading -> {
                    TextButton(onClick = onDismiss) {
                        Text("Run in Background")
                    }
                }
                hasError -> {
                    TextButton(onClick = onDismiss) {
                        Text("Close")
                    }
                }
                else -> {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("close_download_dialog_button")
                    ) {
                        Text("Later")
                    }
                }
            }
        }
    )
}
