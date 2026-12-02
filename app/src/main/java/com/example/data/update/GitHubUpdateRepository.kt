package com.example.data.update

import com.example.domain.model.GitHubReleaseInfo
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.util.concurrent.TimeUnit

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

/**
 * Play-Protect-compliant GitHub Releases update checker.
 * Queries the GitHub Releases API over HTTPS, verifies release URLs strictly against official
 * GitHub hosts, reads optional SHA256SUMS.txt metadata, and opens the trusted release link in
 * the device browser via standard ACTION_VIEW (no REQUEST_INSTALL_PACKAGES or in-app DCL).
 */
class GitHubUpdateRepository {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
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
         * Ensures external release URLs use HTTPS and resolve strictly to official GitHub hosts.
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

                // Prefer signed release APKs over any other APK assets
                val selectedApk = apkAssets.firstOrNull {
                    it.name.contains("release", ignoreCase = true) &&
                        !it.name.contains("debug", ignoreCase = true)
                } ?: apkAssets.firstOrNull {
                    !it.name.contains("debug", ignoreCase = true)
                } ?: apkAssets.firstOrNull()
                    ?: return@withContext ReleaseCheckResult.Failure(
                        "Latest release (${dto.tagName}) does not include a signed release .apk asset."
                    )

                val checksumAsset = dto.assets.firstOrNull { asset ->
                    asset.name.equals("SHA256SUMS.txt", ignoreCase = true) &&
                        isTrustedGitHubUrl(asset.browserDownloadUrl)
                }
                val expectedSha = checksumAsset?.let { fetchExpectedChecksum(it.browserDownloadUrl, selectedApk.name) }

                val tag = dto.tagName.ifBlank { "latest" }
                if (!isNewerVersion(tag, currentVersionName)) {
                    return@withContext ReleaseCheckResult.UpToDate(tag)
                }

                ReleaseCheckResult.UpdateAvailable(
                    GitHubReleaseInfo(
                        tagName = tag,
                        releaseName = dto.name?.takeIf { it.isNotBlank() } ?: "Tripper Sync $tag",
                        releaseNotes = dto.body?.trim().orEmpty(),
                        htmlUrl = dto.htmlUrl.orEmpty().takeIf { isTrustedGitHubUrl(it) }
                            ?: "https://github.com/$slug/releases/latest",
                        publishedAt = dto.publishedAt.orEmpty(),
                        apkName = selectedApk.name,
                        apkDownloadUrl = selectedApk.browserDownloadUrl,
                        apkSizeBytes = selectedApk.size,
                        expectedSha256 = expectedSha
                    )
                )
            }
        }.getOrElse { err ->
            ReleaseCheckResult.Failure(err.message ?: "Unable to reach GitHub. Check your internet connection.")
        }
    }

    private fun fetchExpectedChecksum(checksumsUrl: String, targetFileName: String): String? {
        return runCatching {
            val req = Request.Builder()
                .url(checksumsUrl)
                .header("User-Agent", "TripperSync-Android-Updater")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                findExpectedSha256(resp.body?.string().orEmpty(), targetFileName)
            }
        }.getOrNull()
    }
}
