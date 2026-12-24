package com.rubikscan2.updater

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(
    val tagName: String,
    val version: SemVer,
    val releaseNotes: String,
    val apkUrl: String,
    val apkSizeBytes: Long,
    val sha256Url: String?,
    val htmlUrl: String,
)

object GithubUpdateChecker {
    private const val TIMEOUT_MS = 8000

    /**
     * Pure JSON parser for GitHub Releases `/releases/latest` response.
     * Returns UpdateInfo if a newer SemVer release with an `.apk` asset exists, else null.
     */
    fun parseLatestReleaseJson(json: String, currentVersionRaw: String): UpdateInfo? {
        val current = SemVer.parse(currentVersionRaw) ?: return null
        val obj = JSONObject(json)
        if (obj.optBoolean("draft", false) || obj.optBoolean("prerelease", false)) {
            return null
        }

        val tagName = obj.optString("tag_name").trim()
        val remoteVersion = SemVer.parse(tagName) ?: return null
        if (!remoteVersion.isNewerThan(current)) {
            return null
        }

        val assets = obj.optJSONArray("assets") ?: return null
        var apkUrl: String? = null
        var apkSize = 0L
        var sha256Url: String? = null

        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name")
            val dlUrl = asset.optString("browser_download_url")
            if (name.endsWith(".apk", ignoreCase = true) && dlUrl.isNotBlank()) {
                apkUrl = dlUrl
                apkSize = asset.optLong("size", 0L)
            } else if (name.endsWith(".sha256", ignoreCase = true) && dlUrl.isNotBlank()) {
                sha256Url = dlUrl
            }
        }

        val resolvedApk = apkUrl ?: return null
        return UpdateInfo(
            tagName = tagName,
            version = remoteVersion,
            releaseNotes = obj.optString("body", "").ifBlank { "Bản cập nhật mới $tagName" },
            apkUrl = resolvedApk,
            apkSizeBytes = apkSize,
            sha256Url = sha256Url,
            htmlUrl = obj.optString("html_url", ""),
        )
    }

    suspend fun checkForUpdate(repo: String, currentVersion: String): Result<UpdateInfo?> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = URL("https://api.github.com/repos/$repo/releases/latest")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = TIMEOUT_MS
                    readTimeout = TIMEOUT_MS
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "RubikScan2-Android/$currentVersion")
                }
                try {
                    val code = conn.responseCode
                    if (code == 404) return@runCatching null // No release published yet
                    if (code !in 200..299) {
                        throw IllegalStateException("GitHub API trả về HTTP $code")
                    }
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    parseLatestReleaseJson(body, currentVersion)
                } finally {
                    conn.disconnect()
                }
            }
        }
}
