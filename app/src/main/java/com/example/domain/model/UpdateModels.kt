package com.example.domain.model

/**
 * Snapshot of runtime Bluetooth, Location, and Notification permissions plus hardware radio states.
 */
data class DevicePermissionState(
    val hasBluetoothPermissions: Boolean = false,
    val isBluetoothEnabled: Boolean = false,
    val hasFineLocation: Boolean = false,
    val hasCoarseLocation: Boolean = false,
    val isLocationServicesEnabled: Boolean = false,
    val hasNotificationPermission: Boolean = true,
    val androidApiLevel: Int = 0
) {
    val hasAnyLocationPermission: Boolean
        get() = hasFineLocation || hasCoarseLocation

    val allCoreRidePermissionsGranted: Boolean
        get() = hasBluetoothPermissions && hasAnyLocationPermission

    val isReadyForBleScan: Boolean
        get() = hasBluetoothPermissions && isBluetoothEnabled

    val missingCoreCount: Int
        get() = listOf(!hasBluetoothPermissions, !hasAnyLocationPermission).count { it }
}

data class GitHubReleaseInfo(
    val tagName: String,
    val releaseName: String,
    val releaseNotes: String,
    val htmlUrl: String,
    val publishedAt: String,
    val apkName: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long,
    val expectedSha256: String? = null,
    val isPrerelease: Boolean = false
)

sealed interface AppUpdateStatus {
    data object Idle : AppUpdateStatus
    data object Checking : AppUpdateStatus
    data class UpToDate(val latestTag: String) : AppUpdateStatus
    data class UpdateAvailable(val release: GitHubReleaseInfo) : AppUpdateStatus
    data class Error(val message: String) : AppUpdateStatus
}

data class AppUpdateState(
    val currentVersionName: String = "1.0",
    val currentVersionCode: Int = 1,
    val buildCommitSha: String = "local",
    val buildDefaultRepoSlug: String = "",
    val repositorySlug: String = "",
    val autoCheckOnLaunch: Boolean = true,
    val includePrereleases: Boolean = false,
    val skippedVersionTag: String = "",
    val showUpdateDialog: Boolean = false,
    val status: AppUpdateStatus = AppUpdateStatus.Idle,
    val lastCheckedMs: Long = 0L
)
