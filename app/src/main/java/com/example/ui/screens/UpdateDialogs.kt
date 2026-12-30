package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
    onOpenUrl: (String) -> Unit,
    onSkipVersion: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sizeMb = if (release.apkSizeBytes > 0L) {
        String.format(Locale.US, "%.1f MB", release.apkSizeBytes / 1_048_576.0)
    } else null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                RssStatusBadge(
                    label = "New Release ${release.tagName}",
                    tone = RssTone.SUCCESS,
                    showDot = true
                )
                Text(
                    text = release.title,
                    style = MaterialTheme.typography.titleLarge
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(RssSpacing.xs)
            ) {
                Text(
                    text = "Installed: v${BuildConfig.VERSION_NAME} → Latest: ${release.tagName}" +
                        if (release.publishedAt.isNotBlank()) " (${release.publishedAt})" else "",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.primary
                )

                Surface(
                    shape = RssShapes.tile,
                    color = MaterialTheme.colorScheme.background.copy(alpha = 0.65f),
                    border = BorderStroke(RssSizes.borderThin, SwiftTheme.colors.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = release.body,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(RssSpacing.sm)
                    )
                }

                if (release.apkName != null) {
                    Text(
                        text = "Asset: ${release.apkName}" + (if (sizeMb != null) " ($sizeMb)" else ""),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Text(
                    text = "Android & Google Play restrict silent in-app APK installs. Open the GitHub link to download and update in-place (same signing key keeps all saved tunnels and settings).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (release.apkDownloadUrl != null) {
                    Spacer(modifier = Modifier.height(2.dp))
                    OutlinedButton(
                        onClick = {
                            onOpenUrl(release.apkDownloadUrl)
                            onDismiss()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("download_release_apk_button")
                    ) {
                        Text("Download APK (${sizeMb ?: "GitHub"})")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onOpenUrl(release.htmlUrl)
                    onDismiss()
                },
                modifier = Modifier.testTag("open_release_page_button")
            ) {
                Text("Open Release")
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
