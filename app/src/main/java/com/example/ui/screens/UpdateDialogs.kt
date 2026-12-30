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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.example.update.GitHubUpdateManager
import java.util.Locale

@Composable
fun GitHubRepoConfigDialog(
    currentRepo: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var input by remember { mutableStateOf(currentRepo) }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("GitHub Releases Repo", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(RssSpacing.xs)) {
                Text(
                    text = "Installed version: v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Enter the public GitHub repository that hosts your RSS SwiftTunnel releases. The app checks /releases/latest automatically.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = {
                        input = it
                        errorText = null
                    },
                    label = { Text("owner/repo or GitHub URL") },
                    placeholder = { Text("e.g. zamrariyaz/rss-swifttunnel") },
                    isError = errorText != null,
                    supportingText = errorText?.let { msg -> { Text(msg) } },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("github_repo_input")
                )
                Text(
                    text = "Note: Sign every release APK with the same keystore so Android updates in-place without uninstalling or losing your WireGuard profiles.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val normalized = GitHubUpdateManager.normalizeRepoSlug(input)
                    if (normalized.isNotEmpty() && !GitHubUpdateManager.isValidRepoSlug(normalized)) {
                        errorText = "Use format owner/repo (letters, numbers, -, _, .)"
                    } else {
                        onSave(normalized)
                        onDismiss()
                    }
                },
                modifier = Modifier.testTag("save_github_repo_button")
            ) {
                Text("Save & Check")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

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
