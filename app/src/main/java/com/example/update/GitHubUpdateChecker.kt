package com.example.update

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class GitHubReleaseInfo(
    val tagName: String,
    val normalizedVersion: String,
    val releasePageUrl: String,
    val apkDownloadUrl: String?,
    val releaseNotes: String
) {
    val bestOpenUrl: String
        get() = apkDownloadUrl?.takeIf { it.isNotBlank() } ?: releasePageUrl
}

sealed class UpdateCheckOutcome {
    data class UpdateAvailable(val release: GitHubReleaseInfo) : UpdateCheckOutcome()
    data class UpToDate(val currentVersion: String, val latestTag: String?) : UpdateCheckOutcome()
    data class MissingRepoConfig(val message: String) : UpdateCheckOutcome()
    data class Error(
        val message: String,
        val recordCheckTimestamp: Boolean = false
    ) : UpdateCheckOutcome()
}

data class UpdateUiState(
    val currentVersion: String = "1.0",
    val repoSlug: String = GitHubUpdateChecker.DEFAULT_REPO_SLUG,
    val isChecking: Boolean = false,
    val lastCheckedMs: Long = 0L,
    val statusText: String = "Version 1.0",
    val availableRelease: GitHubReleaseInfo? = null,
    val showUpdateDialog: Boolean = false
)

object GitHubUpdateChecker {

    const val DEFAULT_REPO_SLUG: String = "AHBorno/Harmonic"
    const val ONE_DAY_MS: Long = 24L * 60L * 60L * 1000L

    fun shouldRunDailyCheck(lastCheckedMs: Long, nowMs: Long): Boolean {
        if (lastCheckedMs <= 0L) return true
        return (nowMs - lastCheckedMs) >= ONE_DAY_MS
    }

    /**
     * Accepts either "owner/repo" or full GitHub URL like "https://github.com/owner/repo"
     * and returns normalized "owner/repo" or null if invalid.
     */
    fun normalizeRepoSlug(rawInput: String): String? {
        val trimmed = rawInput.trim()
            .removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
            .removePrefix("github.com/")
            .trim('/')
            .removeSuffix(".git")
        val parts = trimmed.split('/')
        if (parts.size < 2) return null
        val owner = parts[0].trim()
        val repo = parts[1].trim()
        val slugRegex = Regex("^[A-Za-z0-9._-]+$")
        if (!slugRegex.matches(owner) || !slugRegex.matches(repo)) return null
        return "$owner/$repo"
    }

    fun checkLatestRelease(
        rawRepoSlug: String,
        currentVersion: String
    ): UpdateCheckOutcome {
        val repoSlug = normalizeRepoSlug(rawRepoSlug)
            ?: return UpdateCheckOutcome.MissingRepoConfig(
                "Enter your GitHub repository (owner/repo) to check releases."
            )

        return try {
            val apiUrl = URL("https://api.github.com/repos/$repoSlug/releases/latest")
            val conn = (apiUrl.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Harmonic-Android/$currentVersion")
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            conn.disconnect()

            if (code == 404) {
                return UpdateCheckOutcome.Error(
                    message = "You are using the latest version.",
                    recordCheckTimestamp = true
                )
            }
            if (code !in 200..299) {
                return UpdateCheckOutcome.Error("GitHub returned HTTP $code.")
            }

            val release = parseReleaseJson(body, repoSlug)
                ?: return UpdateCheckOutcome.Error("Could not read release metadata from GitHub.")

            if (isNewerVersion(candidateTag = release.tagName, currentVersion = currentVersion)) {
                UpdateCheckOutcome.UpdateAvailable(release)
            } else {
                UpdateCheckOutcome.UpToDate(
                    currentVersion = currentVersion,
                    latestTag = release.tagName
                )
            }
        } catch (t: Throwable) {
            UpdateCheckOutcome.Error(t.message?.take(120) ?: "Unable to reach GitHub right now.")
        }
    }

    fun parseReleaseJson(rawJson: String, repoSlug: String): GitHubReleaseInfo? {
        return runCatching {
            val obj = JSONObject(rawJson)
            val rawTag = obj.optString("tag_name", "").trim()
            val releaseName = obj.optString("name", "").trim()
            val versionCandidate = if (rawTag.any { it.isDigit() }) rawTag else releaseName.ifBlank { rawTag }
            if (versionCandidate.isBlank()) return null

            val htmlUrl = obj.optString("html_url", "").trim()
                .ifBlank { "https://github.com/$repoSlug/releases/tag/${rawTag.ifBlank { versionCandidate }}" }
            val body = obj.optString("body", "").trim()

            var apkUrl: String? = null
            val assets = obj.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name", "")
                    val download = asset.optString("browser_download_url", "").trim()
                    if (name.endsWith(".apk", ignoreCase = true) && download.isNotBlank()) {
                        apkUrl = download
                        break
                    }
                }
            }

            GitHubReleaseInfo(
                tagName = rawTag.ifBlank { versionCandidate },
                normalizedVersion = normalizeVersionString(versionCandidate),
                releasePageUrl = htmlUrl,
                apkDownloadUrl = apkUrl,
                releaseNotes = body
            )
        }.getOrNull()
    }

    fun normalizeVersionString(raw: String): String {
        val cleaned = raw.trim().removePrefix("v").removePrefix("V").trim()
        if (cleaned.firstOrNull()?.isDigit() == true) return cleaned
        val match = Regex("(\\d+(?:\\.\\d+)+(?:-[A-Za-z0-9.]+)?)").find(cleaned)
        return match?.value ?: cleaned
    }

    fun isNewerVersion(candidateTag: String, currentVersion: String): Boolean {
        val candClean = normalizeVersionString(candidateTag)
        val currClean = normalizeVersionString(currentVersion)
        if (candClean.isBlank() || currClean.isBlank()) return false

        val (candCoreStr, candPre) = splitPreRelease(candClean)
        val (currCoreStr, currPre) = splitPreRelease(currClean)

        val candParts = candCoreStr.split('.').map { it.toIntOrNull() ?: 0 }
        val currParts = currCoreStr.split('.').map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(candParts.size, currParts.size)

        for (i in 0 until maxLen) {
            val c = candParts.getOrElse(i) { 0 }
            val k = currParts.getOrElse(i) { 0 }
            if (c != k) return c > k
        }

        // Same numeric core (e.g., 1.0.0-beta vs 1.0.0): stable release > pre-release
        if (currPre != null && candPre == null) return true
        return false
    }

    private fun splitPreRelease(version: String): Pair<String, String?> {
        val idx = version.indexOf('-')
        return if (idx >= 0) {
            version.substring(0, idx) to version.substring(idx + 1).ifBlank { null }
        } else {
            version to null
        }
    }
}
