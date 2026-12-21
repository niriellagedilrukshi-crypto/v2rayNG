package com.v2ray.ang.dto

data class CheckUpdateResult(
    val hasUpdate: Boolean,
    val latestVersion: String? = null,
    val releaseNotes: String? = null,
    val downloadUrl: String? = null,
    val downloadSize: Long = 0,
    val error: String? = null,
    val isPreRelease: Boolean = false,
    val latestBuild: Int = 0
)