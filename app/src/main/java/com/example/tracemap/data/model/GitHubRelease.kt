package com.example.tracemap.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * GitHub Release 数据模型
 */
@Serializable
data class GitHubRelease(
    @SerialName("tag_name")
    val tagName: String,
    @SerialName("name")
    val name: String,
    @SerialName("body")
    val body: String,
    @SerialName("html_url")
    val htmlUrl: String,
    @SerialName("published_at")
    val publishedAt: String,
    @SerialName("prerelease")
    val isPrerelease: Boolean,
    @SerialName("assets")
    val assets: List<GitHubAsset>
)

@Serializable
data class GitHubAsset(
    @SerialName("name")
    val name: String,
    @SerialName("browser_download_url")
    val browserDownloadUrl: String,
    @SerialName("size")
    val size: Long
)

/**
 * 应用版本信息
 */
data class AppVersion(
    val versionCode: Int,
    val versionName: String
) {
    companion object {
        /**
         * 从 GitHub release tag 解析版本
         * 例如: v1.0.0 -> (10000, "1.0.0")
         */
        fun fromTag(tag: String): AppVersion? {
            val version = tag.removePrefix("v")
            val parts = version.split(".")
            if (parts.size < 2) return null

            return try {
                val major = parts[0].toIntOrNull() ?: return null
                val minor = parts.getOrNull(1)?.toIntOrNull() ?: 0
                val patch = parts.getOrNull(2)?.toIntOrNull() ?: 0

                // 版本号转换为数字: major * 10000 + minor * 100 + patch
                val versionCode = major * 10000 + minor * 100 + patch
                AppVersion(versionCode, version)
            } catch (e: Exception) {
                null
            }
        }
    }

    /**
     * 比较版本，返回是否比当前版本新
     */
    fun isNewerThan(current: AppVersion): Boolean {
        return versionCode > current.versionCode
    }
}
