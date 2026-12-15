package com.litera.app.domain.util

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName

data class GitHubReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long
)

data class GitHubReleaseInfo(
    val tagName: String,
    val version: String,
    val title: String,
    val changelog: String,
    val apkAsset: GitHubReleaseAsset?
)

private data class GitHubReleaseJsonDto(
    @SerializedName("tag_name") val tagName: String? = null,
    @SerializedName("name") val name: String? = null,
    @SerializedName("body") val body: String? = null,
    @SerializedName("draft") val draft: Boolean = false,
    @SerializedName("prerelease") val prerelease: Boolean = false,
    @SerializedName("assets") val assets: List<GitHubAssetJsonDto>? = null
)

private data class GitHubAssetJsonDto(
    @SerializedName("name") val name: String? = null,
    @SerializedName("browser_download_url") val browserDownloadUrl: String? = null,
    @SerializedName("size") val size: Long = 0L
)

object GitHubReleaseParser {

    private val gson = Gson()

    fun normalizeTagVersion(tagName: String?): String? {
        val raw = tagName?.trim()?.removePrefix("v")?.removePrefix("V")?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val match = Regex("""^(\d+(?:\.\d+)*)""").find(raw) ?: return null
        return match.groupValues[1]
    }

    fun parseLatestReleaseJson(rawJson: String): GitHubReleaseInfo? {
        if (rawJson.isBlank()) return null
        val dto = runCatching { gson.fromJson(rawJson, GitHubReleaseJsonDto::class.java) }.getOrNull()
            ?: return null
        if (dto.draft || dto.prerelease) return null
        val tag = dto.tagName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val version = normalizeTagVersion(tag) ?: return null

        val apk = dto.assets.orEmpty().firstOrNull { asset ->
            val assetName = asset.name?.trim().orEmpty()
            val url = asset.browserDownloadUrl?.trim().orEmpty()
            assetName.endsWith(".apk", ignoreCase = true) && url.isNotEmpty()
        }?.let { asset ->
            GitHubReleaseAsset(
                name = asset.name!!.trim(),
                downloadUrl = asset.browserDownloadUrl!!.trim(),
                sizeBytes = asset.size.coerceAtLeast(0L)
            )
        }

        return GitHubReleaseInfo(
            tagName = tag,
            version = version,
            title = dto.name?.trim()?.takeIf { it.isNotEmpty() } ?: "Litera v$version",
            changelog = dto.body?.trim().orEmpty(),
            apkAsset = apk
        )
    }

    fun findAvailableUpdate(
        release: GitHubReleaseInfo?,
        currentVersion: String
    ): GitHubReleaseInfo? {
        if (release == null || release.apkAsset == null) return null
        return if (AppVersionComparator.isNewer(release.version, currentVersion)) release else null
    }
}
