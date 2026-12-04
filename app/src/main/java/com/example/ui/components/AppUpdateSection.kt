package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.model.AppUpdateState
import com.example.domain.model.AppUpdateStatus
import com.example.domain.model.GitHubReleaseInfo
import com.example.ui.theme.CopperAmber
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.PodMint
import com.example.ui.theme.SignalCrimson
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Play-Protect-compliant GitHub Releases in-app self-update panel.
 * Reads the build's embedded GitHub repository automatically (when built in GitHub Actions),
 * supports auto-check on launch and optional pre-release channels, verifies HTTPS GitHub hosts
 * and published SHA-256 checksums, and opens verified signed APK links via Android's browser
 * (zero REQUEST_INSTALL_PACKAGES permission or dynamic code loading).
 */
@Composable
fun AppUpdateSection(
    updateState: AppUpdateState,
    onSaveRepository: (String) -> Unit,
    onResetToBuildRepo: () -> Unit,
    onSetAutoCheckOnLaunch: (Boolean) -> Unit,
    onSetIncludePrereleases: (Boolean) -> Unit,
    onCheckForUpdates: (String) -> Unit,
    onOpenGitHubUrl: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var repoInput by remember { mutableStateOf(updateState.repositorySlug) }

    LaunchedEffect(updateState.repositorySlug) {
        if (repoInput.isBlank() && updateState.repositorySlug.isNotBlank()) {
            repoInput = updateState.repositorySlug
        }
    }

    val status = updateState.status
    val isChecking = status is AppUpdateStatus.Checking
    val lastCheckedLabel = remember(updateState.lastCheckedMs) {
        if (updateState.lastCheckedMs <= 0L) null
        else SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date(updateState.lastCheckedMs))
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(20.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = when (status) {
                    is AppUpdateStatus.UpdateAvailable -> PodMint.copy(alpha = 0.65f)
                    is AppUpdateStatus.Error -> SignalCrimson.copy(alpha = 0.55f)
                    else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
                },
                shape = RoundedCornerShape(20.dp)
            )
            .testTag("github_app_update_card")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = Icons.Filled.SystemUpdate,
                        contentDescription = "App Updates",
                        tint = CopperAmber,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.updates_section_title),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "v${updateState.currentVersionName} · Build ${updateState.currentVersionCode} · ${updateState.buildCommitSha}",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (lastCheckedLabel != null) {
                            Text(
                                text = "Last checked $lastCheckedLabel",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 9.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = repoInput,
                onValueChange = { repoInput = it },
                label = { Text("GitHub Repository (owner/repo)") },
                placeholder = { Text("e.g. username/tripper-sync") },
                singleLine = true,
                enabled = !isChecking,
                supportingText = {
                    val hint = if (updateState.buildDefaultRepoSlug.isNotBlank()) {
                        "Build default: ${updateState.buildDefaultRepoSlug}"
                    } else {
                        "Auto-filled when built via GitHub Actions, or enter owner/repo manually."
                    }
                    Text(hint)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("github_repo_input")
            )

            if (updateState.buildDefaultRepoSlug.isNotBlank() &&
                !repoInput.equals(updateState.buildDefaultRepoSlug, ignoreCase = true)
            ) {
                TextButton(
                    onClick = {
                        repoInput = updateState.buildDefaultRepoSlug
                        onResetToBuildRepo()
                    },
                    modifier = Modifier.testTag("reset_build_repo_button")
                ) {
                    Text("Use Build Repository (${updateState.buildDefaultRepoSlug})", fontSize = 12.sp)
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            UpdateToggleRow(
                title = "Auto-check on launch",
                subtitle = "Silently checks GitHub Releases when online",
                checked = updateState.autoCheckOnLaunch,
                onCheckedChange = onSetAutoCheckOnLaunch
            )
            UpdateToggleRow(
                title = "Include pre-releases (beta)",
                subtitle = "Receive early GitHub pre-release builds",
                checked = updateState.includePrereleases,
                onCheckedChange = onSetIncludePrereleases
            )

            Spacer(modifier = Modifier.height(10.dp))

            Button(
                onClick = {
                    onSaveRepository(repoInput)
                    onCheckForUpdates(repoInput)
                },
                enabled = !isChecking && repoInput.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("check_updates_button")
            ) {
                if (isChecking) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Checking GitHub…")
                } else {
                    Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.updates_check_button))
                }
            }

            when (status) {
                AppUpdateStatus.Idle, AppUpdateStatus.Checking -> Unit

                is AppUpdateStatus.UpToDate -> {
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(PodMint.copy(alpha = 0.14f))
                            .padding(12.dp)
                            .testTag("update_status_uptodate")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = "Up to date",
                            tint = PodMint,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Tripper Sync is up to date (latest release: ${status.latestTag}).",
                            style = MaterialTheme.typography.bodySmall,
                            color = PodMint,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                is AppUpdateStatus.UpdateAvailable -> {
                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(12.dp))

                    ReleaseDetailsBanner(
                        release = status.release,
                        onOpenReleasePage = onOpenGitHubUrl
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Button(
                        onClick = { onOpenGitHubUrl(status.release.apkDownloadUrl) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("download_update_apk_button")
                    ) {
                        Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("${stringResource(R.string.updates_download_apk)} (${formatBytes(status.release.apkSizeBytes)})")
                    }
                }

                is AppUpdateStatus.Error -> {
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(SignalCrimson.copy(alpha = 0.14f))
                            .padding(12.dp)
                            .testTag("update_status_error")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ErrorOutline,
                            contentDescription = "Update Error",
                            tint = SignalCrimson,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = status.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = SignalCrimson
                        )
                    }
                }
            }
        }
    }
}

/**
 * In-app modal prompt shown when a newer signed GitHub Release is discovered on launch
 * or when the rider taps the update badge on the Ride screen.
 */
@Composable
fun AppUpdateDialog(
    currentVersionName: String,
    release: GitHubReleaseInfo,
    onDownloadUpdate: (String) -> Unit,
    onOpenReleaseNotes: (String) -> Unit,
    onSkipVersion: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Filled.NewReleases,
                contentDescription = "Update Available",
                tint = PodMint,
                modifier = Modifier.size(28.dp)
            )
        },
        title = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = if (release.isPrerelease) "Beta Update Available" else "Update Available",
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    text = "v$currentVersionName → ${release.tagName}",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = PodMint
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = release.releaseName,
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = "Signed APK: ${release.apkName} · ${formatBytes(release.apkSizeBytes)}",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!release.expectedSha256.isNullOrBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.VerifiedUser,
                            contentDescription = "SHA-256 Verified",
                            tint = PodMint,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "SHA-256: ${release.expectedSha256.take(20)}…",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            color = PodMint
                        )
                    }
                }
                if (release.releaseNotes.isNotBlank()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(
                        text = release.releaseNotes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 180.dp)
                            .verticalScroll(rememberScrollState())
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(
                        onClick = { onOpenReleaseNotes(release.htmlUrl) },
                        modifier = Modifier.testTag("dialog_view_github_release_button")
                    ) {
                        Text("GitHub Release", fontSize = 12.sp)
                    }
                    TextButton(
                        onClick = onSkipVersion,
                        modifier = Modifier.testTag("dialog_skip_version_button")
                    ) {
                        Text("Skip ${release.tagName}", fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onDownloadUpdate(release.apkDownloadUrl) },
                modifier = Modifier.height(48.dp).testTag("dialog_download_update_button")
            ) {
                Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Update Now")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.height(48.dp).testTag("dialog_later_update_button")
            ) {
                Text("Later")
            }
        }
    )
}

@Composable
private fun UpdateToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ReleaseDetailsBanner(
    release: GitHubReleaseInfo,
    onOpenReleasePage: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (release.isPrerelease) {
                        "PRE-RELEASE · ${release.tagName}"
                    } else {
                        "SIGNED RELEASE · ${release.tagName}"
                    },
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (release.isPrerelease) CopperAmber else PodMint
                )
                Text(
                    text = release.releaseName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            OutlinedButton(
                onClick = { onOpenReleasePage(release.htmlUrl) },
                modifier = Modifier.height(48.dp).testTag("open_github_release_button")
            ) {
                Icon(Icons.Filled.OpenInBrowser, contentDescription = "Open GitHub Release", modifier = Modifier.size(16.dp))
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "APK: ${release.apkName} · ${formatBytes(release.apkSizeBytes)}",
            fontFamily = JetBrainsMonoFamily,
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (!release.expectedSha256.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.VerifiedUser,
                    contentDescription = "SHA-256 Published",
                    tint = PodMint,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = "SHA-256: ${release.expectedSha256.take(16)}…",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    color = PodMint
                )
            }
        }
        if (release.releaseNotes.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = release.releaseNotes,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) {
        String.format(Locale.US, "%.1f MB", mb)
    } else {
        "${(bytes / 1024L).coerceAtLeast(1L)} KB"
    }
}
