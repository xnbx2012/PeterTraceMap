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
    val name: String = "",
    @SerialName("body")
    val body: String = "",
    @SerialName("html_url")
    val htmlUrl: String = "",
    @SerialName("published_at")
    val publishedAt: String = "",
    @SerialName("prerelease")
    val isPrerelease: Boolean = false,
    @SerialName("assets")
    val assets: List<GitHubAsset> = emptyList()
)

@Serializable
data class GitHubAsset(
    @SerialName("name")
    val name: String,
    @SerialName("browser_download_url")
    val browserDownloadUrl: String,
    @SerialName("size")
    val size: Long = 0L
)

/**
 * 语义化版本号（修复 1.1 vs v1.1 误判更新的问题）
 */
data class SemVer(val major: Int, val minor: Int, val patch: Int) : Comparable<SemVer> {
    override fun compareTo(other: SemVer): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        return patch.compareTo(other.patch)
    }
}

/**
 * 应用版本信息
 */
data class AppVersion(
    val versionCode: Int,
    val versionName: String
) {
    val semVer: SemVer?
        get() = parseSemVer(versionName)

    /**
     * 严格比较语义化版本号（如 v1.1 与 1.1 相等，返回 false）
     */
    fun isNewerThan(current: AppVersion): Boolean {
        val candidateSem = this.semVer
        val currentSem = current.semVer
        return if (candidateSem != null && currentSem != null) {
            candidateSem > currentSem
        } else {
            versionCode > current.versionCode
        }
    }

    companion object {
        private val SEMVER_REGEX = Regex("^[vV]?(\\d+)(?:\\.(\\d+))?(?:\\.(\\d+))?.*$")

        fun parseSemVer(raw: String): SemVer? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            val match = SEMVER_REGEX.matchEntire(trimmed) ?: return null
            val major = match.groupValues[1].toIntOrNull() ?: return null
            val minor = match.groupValues[2].toIntOrNull() ?: 0
            val patch = match.groupValues[3].toIntOrNull() ?: 0
            return SemVer(major, minor, patch)
        }

        fun fromTag(tag: String): AppVersion? {
            val sem = parseSemVer(tag) ?: return null
            val normalizedName = tag.trim().removePrefix("v").removePrefix("V")
            val code = sem.major * 10000 + sem.minor * 100 + sem.patch
            return AppVersion(versionCode = code, versionName = normalizedName)
        }
    }
}
