package com.v2ray.ang.handler

import com.v2ray.ang.AppConfig
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.dto.CheckUpdateResult
import com.v2ray.ang.dto.GitHubRelease
import com.v2ray.ang.dto.UrlContentRequest
import com.v2ray.ang.util.HttpUtil
import com.v2ray.ang.util.JsonUtil
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Checks OUR GitHub Releases (debug-N prereleases). The running
 * build number is embedded at build time
 * (BuildConfig.BUILD_NUMBER, fed from the Actions run number; 0 locally).
 */
object UpdateCheckerManager {
    suspend fun checkForUpdate(includePreRelease: Boolean = true): CheckUpdateResult = withContext(Dispatchers.IO) {
        val url = AppConfig.APP_API_URL + "?per_page=20"

        var response = HttpUtil.getUrlContent(
            UrlContentRequest(url = url, timeout = 8000)
        )
        if (response.isNullOrEmpty()) {
            response = HttpUtil.getUrlContent(
                UrlContentRequest(
                    url = url,
                    timeout = 8000,
                    httpPort = SettingsManager.getHttpPort(),
                    proxyUsername = SettingsManager.getSocksUsername(),
                    proxyPassword = SettingsManager.getSocksPassword()
                )
            ) ?: throw IllegalStateException("Failed to get response")
        }

        val releases = JsonUtil.fromJsonSafe(response, Array<GitHubRelease>::class.java)
            ?: throw IllegalStateException("Failed to parse releases")

        val latest = releases
            .mapNotNull { release ->
                val number = release.tagName.removePrefix("debug-").toIntOrNull()
                if (release.tagName.startsWith("debug-") && number != null) number to release else null
            }
            .maxByOrNull { it.first }
            ?: return@withContext CheckUpdateResult(hasUpdate = false)

        val (latestBuild, latestRelease) = latest
        LogUtil.i(
            AppConfig.TAG,
            "Latest build: $latestBuild (current: ${BuildConfig.BUILD_NUMBER})"
        )

        if (latestBuild > BuildConfig.BUILD_NUMBER) {
            // Prefer the current asset name (NexVPN_<version>_arm64-v8a.apk);
            // still recognize the pre-1.0.0 name (…-fdroid_arm64-v8a.apk)
            // so updates keep working across the rename.
            val asset = latestRelease.assets.firstOrNull {
                it.name.startsWith("NexVPN_", true) && it.name.contains("arm64", true)
            } ?: latestRelease.assets.firstOrNull {
                it.name.contains("fdroid", true) && it.name.contains("arm64", true)
            } ?: latestRelease.assets.firstOrNull { it.name.endsWith(".apk", true) }
            CheckUpdateResult(
                hasUpdate = true,
                latestVersion = "Build $latestBuild",
                releaseNotes = latestRelease.body,
                downloadUrl = asset?.browserDownloadUrl,
                downloadSize = asset?.size ?: 0,
                isPreRelease = latestRelease.prerelease
            )
        } else {
            CheckUpdateResult(hasUpdate = false)
        }
    }
}
