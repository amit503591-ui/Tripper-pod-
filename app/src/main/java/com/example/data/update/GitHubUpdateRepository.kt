package com.example.data.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.domain.model.GitHubReleaseInfo
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

@JsonClass(generateAdapter = true)
internal data class GitHubReleaseAssetDto(
    val name: String = "",
    @Json(name = "browser_download_url") val browserDownloadUrl: String = "",
    @Json(name = "content_type") val contentType: String = "",
    val size: Long = 0L
)

@JsonClass(generateAdapter = true)
internal data class GitHubLatestReleaseDto(
    @Json(name = "tag_name") val tagName: String = "",
    val name: String? = null,
    val body: String? = null,
    @Json(name = "html_url") val htmlUrl: String? = null,
    @Json(name = "published_at") val publishedAt: String? = null,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val assets: List<GitHubReleaseAssetDto> = emptyList()
)

sealed interface ReleaseCheckResult {
    data class UpToDate(val latestTag: String) : ReleaseCheckResult
    data class UpdateAvailable(val release: GitHubReleaseInfo) : ReleaseCheckResult
    data class Failure(val message: String) : ReleaseCheckResult
}

data class ApkDownloadResult(
    val apkFile: File,
    val sha256Verified: Boolean
)

/**
 * Checks GitHub Releases for newer Tripper Sync APKs, validates download hosts and SHA-256 checksums,
 * and hands off verified APKs to Android's package installer via a scoped FileProvider.
 */
class GitHubUpdateRepository(private val appContext: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val moshi = Moshi.Builder().build()
    private val releaseAdapter = moshi.adapter(GitHubLatestReleaseDto::class.java)

    companion object {
        private val REPO_SLUG_REGEX = Regex("^[A-Za-z0-9_.-]{1,100}/[A-Za-z0-9_.-]{1,100}$")
        private val ALLOWED_GITHUB_HOSTS = setOf(
            "github.com",
            "api.github.com",
            "objects.githubusercontent.com",
            "release-assets.githubusercontent.com",
            "github-releases.githubusercontent.com"
        )
        private const val UPDATE_CACHE_SUBDIR = "updates"
        private const val LOCAL_APK_FILENAME = "tripper-sync-update.apk"

        /**
         * Normalizes a user-provided GitHub repository identifier (either `owner/repo` or
         * `https://github.com/owner/repo`) into a validated `owner/repo` slug, or returns null.
         */
        fun normalizeRepositorySlug(raw: String): String? {
            val trimmed = raw.trim()
                .removePrefix("https://github.com/")
                .removePrefix("http://github.com/")
                .removePrefix("github.com/")
                .removeSuffix(".git")
                .trim('/')
            if (!REPO_SLUG_REGEX.matches(trimmed)) return null
            if (trimmed.contains("..")) return null
            return trimmed
        }

        /**
         * Ensures download URLs use HTTPS and resolve strictly to official GitHub release hosts.
         */
        fun isTrustedGitHubUrl(url: String): Boolean {
            val parsed = runCatching { URI(url.trim()) }.getOrNull() ?: return false
            if (!"https".equals(parsed.scheme, ignoreCase = true)) return false
            val host = parsed.host?.lowercase() ?: return false
            return host in ALLOWED_GITHUB_HOSTS
        }

        /**
         * Compares semantic release tags (e.g. `v1.2.0`, `1.0.3`, `v2.0-beta`) against the installed
         * `versionName`. Returns true only when [remoteTag] represents a strictly newer version.
         */
        fun isNewerVersion(remoteTag: String, currentVersionName: String): Boolean {
            val remoteParts = extractNumericVersionParts(remoteTag)
            val currentParts = extractNumericVersionParts(currentVersionName)
            if (remoteParts.isEmpty() || currentParts.isEmpty()) {
                val cleanRemote = remoteTag.trim().removePrefix("v").removePrefix("V")
                val cleanCurrent = currentVersionName.trim().removePrefix("v").removePrefix("V")
                return cleanRemote.isNotBlank() && !cleanRemote.equals(cleanCurrent, ignoreCase = true)
            }
            val maxLen = maxOf(remoteParts.size, currentParts.size)
            for (i in 0 until maxLen) {
                val r = remoteParts.getOrElse(i) { 0 }
                val c = currentParts.getOrElse(i) { 0 }
                if (r != c) return r > c
            }
            return false
        }

        private fun extractNumericVersionParts(version: String): List<Int> {
            val cleaned = version.trim()
                .removePrefix("v")
                .removePrefix("V")
                .substringBefore('-')
                .substringBefore('+')
            return cleaned.split('.').mapNotNull { it.toIntOrNull() }
        }

        /**
         * Parses a `sha256sum` formatted text file (`<64-hex>  <filename>`) and extracts the expected
         * hex digest for [targetFileName], if present.
         */
        fun findExpectedSha256(checksumsText: String, targetFileName: String): String? {
            checksumsText.lineSequence().forEach { line ->
                val parts = line.trim().split(Regex("\\s+"), limit = 2)
                if (parts.size == 2) {
                    val hash = parts[0].lowercase()
                    val file = parts[1].trim().removePrefix("*").substringAfterLast('/')
                    if (hash.length == 64 && hash.all { it in '0'..'9' || it in 'a'..'f' } &&
                        file.equals(targetFileName, ignoreCase = true)
                    ) {
                        return hash
                    }
                }
            }
            return null
        }
    }

    fun canRequestPackageInstalls(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            appContext.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun createUnknownSourcesSettingsIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${appContext.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun launchApkInstaller(apkFile: File): Result<Unit> {
        return runCatching {
            val updatesDir = File(appContext.cacheDir, UPDATE_CACHE_SUBDIR).canonicalFile
            val canonicalApk = apkFile.canonicalFile
            require(canonicalApk.path.startsWith(updatesDir.path + File.separator)) {
                "Refusing to install APK outside isolated updates cache"
            }
            require(canonicalApk.exists() && canonicalApk.length() > 0L) {
                "Downloaded APK file is missing or empty"
            }

            val authority = "${appContext.packageName}.fileprovider"
            val contentUri = FileProvider.getUriForFile(appContext, authority, canonicalApk)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
        }
    }

    suspend fun fetchLatestRelease(
        rawRepositorySlug: String,
        currentVersionName: String
    ): ReleaseCheckResult = withContext(Dispatchers.IO) {
        val slug = normalizeRepositorySlug(rawRepositorySlug)
            ?: return@withContext ReleaseCheckResult.Failure(
                "Enter a valid GitHub repository (owner/repo), e.g. myuser/tripper-sync."
            )

        val apiUrl = "https://api.github.com/repos/$slug/releases/latest"
        val request = Request.Builder()
            .url(apiUrl)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "TripperSync-Android/$currentVersionName")
            .build()

        runCatching {
            client.newCall(request).execute().use { response ->
                when (response.code) {
                    404 -> return@withContext ReleaseCheckResult.Failure(
                        "No published GitHub Releases found for $slug yet."
                    )
                    403 -> return@withContext ReleaseCheckResult.Failure(
                        "GitHub API rate limit reached or repository is private."
                    )
                }
                if (!response.isSuccessful) {
                    return@withContext ReleaseCheckResult.Failure(
                        "GitHub returned HTTP ${response.code} while checking updates."
                    )
                }

                val body = response.body?.string().orEmpty()
                val dto = releaseAdapter.fromJson(body)
                    ?: return@withContext ReleaseCheckResult.Failure("Unexpected response from GitHub Releases API.")

                val apkAssets = dto.assets.filter { asset ->
                    asset.name.endsWith(".apk", ignoreCase = true) &&
                        isTrustedGitHubUrl(asset.browserDownloadUrl)
                }

                val selectedApk = apkAssets.firstOrNull { it.name.contains("release", ignoreCase = true) }
                    ?: apkAssets.firstOrNull()
                    ?: return@withContext ReleaseCheckResult.Failure(
                        "Latest release (${dto.tagName}) does not include an .apk asset."
                    )

                val checksumAsset = dto.assets.firstOrNull { asset ->
                    asset.name.equals("SHA256SUMS.txt", ignoreCase = true) &&
                        isTrustedGitHubUrl(asset.browserDownloadUrl)
                }

                val tag = dto.tagName.ifBlank { "latest" }
                if (!isNewerVersion(tag, currentVersionName)) {
                    return@withContext ReleaseCheckResult.UpToDate(tag)
                }

                ReleaseCheckResult.UpdateAvailable(
                    GitHubReleaseInfo(
                        tagName = tag,
                        releaseName = dto.name?.takeIf { it.isNotBlank() } ?: "Tripper Sync $tag",
                        releaseNotes = dto.body?.trim().orEmpty(),
                        htmlUrl = dto.htmlUrl.orEmpty().takeIf { isTrustedGitHubUrl(it) } ?: "https://github.com/$slug/releases",
                        publishedAt = dto.publishedAt.orEmpty(),
                        apkName = selectedApk.name,
                        apkDownloadUrl = selectedApk.browserDownloadUrl,
                        apkSizeBytes = selectedApk.size,
                        checksumsUrl = checksumAsset?.browserDownloadUrl
                    )
                )
            }
        }.getOrElse { err ->
            ReleaseCheckResult.Failure(err.message ?: "Unable to reach GitHub. Check your internet connection.")
        }
    }

    suspend fun downloadAndVerifyApk(
        release: GitHubReleaseInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
        onVerifying: () -> Unit = {}
    ): Result<ApkDownloadResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(isTrustedGitHubUrl(release.apkDownloadUrl)) {
                "Blocked untrusted APK download host"
            }

            val updatesDir = File(appContext.cacheDir, UPDATE_CACHE_SUBDIR).apply { mkdirs() }
            val tempFile = File(updatesDir, "$LOCAL_APK_FILENAME.part")
            val finalFile = File(updatesDir, LOCAL_APK_FILENAME)
            if (tempFile.exists()) tempFile.delete()

            val request = Request.Builder()
                .url(release.apkDownloadUrl)
                .header("Accept", "application/octet-stream")
                .header("User-Agent", "TripperSync-Android-Updater")
                .build()

            val digest = MessageDigest.getInstance("SHA-256")

            client.newCall(request).execute().use { response ->
                require(response.isSuccessful) {
                    "APK download failed with HTTP ${response.code}"
                }
                val finalHost = response.request.url.host.lowercase()
                require(finalHost in ALLOWED_GITHUB_HOSTS && response.request.url.isHttps) {
                    "Redirected to untrusted download host: $finalHost"
                }

                val responseBody = response.body ?: error("Empty APK response body")
                val totalBytes = responseBody.contentLength().takeIf { it > 0L } ?: release.apkSizeBytes
                var downloaded = 0L
                val buffer = ByteArray(16 * 1024)

                responseBody.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            downloaded += read
                            onProgress(downloaded, totalBytes)
                        }
                        output.flush()
                    }
                }
            }

            onVerifying()
            val actualSha256 = digest.digest().joinToString("") { "%02x".format(it) }
            var verified = false

            val checksumsUrl = release.checksumsUrl
            if (!checksumsUrl.isNullOrBlank() && isTrustedGitHubUrl(checksumsUrl)) {
                val checksumReq = Request.Builder()
                    .url(checksumsUrl)
                    .header("User-Agent", "TripperSync-Android-Updater")
                    .build()
                client.newCall(checksumReq).execute().use { csResp ->
                    if (csResp.isSuccessful) {
                        val csText = csResp.body?.string().orEmpty()
                        val expected = findExpectedSha256(csText, release.apkName)
                        if (expected != null) {
                            if (!expected.equals(actualSha256, ignoreCase = true)) {
                                tempFile.delete()
                                error("SHA-256 verification failed. The downloaded APK may be corrupted.")
                            }
                            verified = true
                        }
                    }
                }
            }

            if (finalFile.exists()) finalFile.delete()
            require(tempFile.renameTo(finalFile)) {
                "Failed to finalize downloaded APK in cache"
            }

            ApkDownloadResult(apkFile = finalFile, sha256Verified = verified)
        }
    }
}
