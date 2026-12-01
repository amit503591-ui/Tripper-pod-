package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import java.util.Locale

/**
 * Self-contained GitHub Releases APK updater card for checking the latest release,
 * downloading the APK with progress & SHA-256 verification, and launching the Android installer.
 */
@Composable
fun AppUpdateSection(
    updateState: AppUpdateState,
    canInstallUnknownApps: Boolean,
    onSaveRepository: (String) -> Unit,
    onCheckForUpdates: (String) -> Unit,
    onDownloadUpdate: (GitHubReleaseInfo) -> Unit,
    onCancelDownload: () -> Unit,
    onInstallDownloadedApk: (String) -> Unit,
    onOpenInstallPermissionSettings: () -> Unit,
    onOpenReleasePage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var repoInput by remember { mutableStateOf(updateState.repositorySlug) }

    LaunchedEffect(updateState.repositorySlug) {
        if (repoInput.isBlank() && updateState.repositorySlug.isNotBlank()) {
            repoInput = updateState.repositorySlug
        }
    }

    val status = updateState.status
    val isBusy = status is AppUpdateStatus.Checking ||
        status is AppUpdateStatus.Downloading ||
        status is AppUpdateStatus.Verifying

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(20.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = when (status) {
                    is AppUpdateStatus.UpdateAvailable,
                    is AppUpdateStatus.ReadyToInstall -> PodMint.copy(alpha = 0.65f)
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
                            text = "Installed v${updateState.currentVersionName} (Build ${updateState.currentVersionCode})",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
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
                enabled = !isBusy,
                supportingText = {
                    Text("Checks latest published GitHub Release APK and verifies SHA256SUMS.txt when available.")
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("github_repo_input")
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        onSaveRepository(repoInput)
                        onCheckForUpdates(repoInput)
                    },
                    enabled = !isBusy && repoInput.isNotBlank(),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("check_updates_button")
                ) {
                    if (status is AppUpdateStatus.Checking) {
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
            }

            // Dynamic Status Feedback Area
            when (status) {
                AppUpdateStatus.Idle -> Unit

                AppUpdateStatus.Checking -> Unit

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
                        onOpenReleasePage = onOpenReleasePage
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Button(
                        onClick = { onDownloadUpdate(status.release) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("download_update_apk_button")
                    ) {
                        Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("${stringResource(R.string.updates_download_install)} (${formatBytes(status.release.apkSizeBytes)})")
                    }
                }

                is AppUpdateStatus.Downloading -> {
                    Spacer(modifier = Modifier.height(12.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .padding(12.dp)
                            .testTag("update_downloading_card")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Downloading ${status.release.apkName}…",
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${(status.progressFraction * 100).toInt()}%",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = CopperAmber
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { status.progressFraction },
                            modifier = Modifier.fillMaxWidth(),
                            color = CopperAmber
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${formatBytes(status.bytesDownloaded)} / ${formatBytes(status.totalBytes)}",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(
                                onClick = onCancelDownload,
                                modifier = Modifier.height(48.dp).testTag("cancel_download_button")
                            ) {
                                Text("Cancel")
                            }
                        }
                    }
                }

                is AppUpdateStatus.Verifying -> {
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .padding(12.dp)
                    ) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Verifying APK integrity for ${status.release.tagName}…",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                is AppUpdateStatus.ReadyToInstall -> {
                    Spacer(modifier = Modifier.height(12.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(PodMint.copy(alpha = 0.12f))
                            .border(1.dp, PodMint.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                            .padding(12.dp)
                            .testTag("update_ready_install_card")
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (status.sha256Verified) Icons.Filled.VerifiedUser else Icons.Filled.CheckCircle,
                                contentDescription = "APK Ready",
                                tint = PodMint,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (status.sha256Verified) {
                                    "${status.release.tagName} downloaded & SHA-256 verified"
                                } else {
                                    "${status.release.tagName} downloaded and ready to install"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = PodMint
                            )
                        }

                        if (!canInstallUnknownApps) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Android requires enabling \"Allow from this source\" for Tripper Sync before installing updates directly from GitHub.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = {
                                if (canInstallUnknownApps) {
                                    onInstallDownloadedApk(status.localApkPath)
                                } else {
                                    onOpenInstallPermissionSettings()
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("install_downloaded_apk_button")
                        ) {
                            Icon(Icons.Filled.InstallMobile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                if (canInstallUnknownApps) {
                                    stringResource(R.string.updates_install_now)
                                } else {
                                    "Allow App Installs & Continue"
                                }
                            )
                        }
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
                    text = "NEW RELEASE · ${release.tagName}",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = PodMint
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
