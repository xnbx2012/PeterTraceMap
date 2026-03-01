package com.example.tracemap.data.service

import android.content.Context
import com.example.tracemap.data.model.AppVersion
import com.example.tracemap.data.model.GitHubRelease
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 应用更新检查服务
 */
@Singleton
class UpdateChecker @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    companion object {
        private const val GITHUB_API_RELEASES =
            "https://api.github.com/repos/xnbx2012/PeterTraceMap/releases/latest"
    }

    /**
     * 获取当前应用版本
     */
    fun getCurrentVersion(): AppVersion {
        val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
        val versionCode = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            packageInfo.longVersionCode.toInt()
        } else {
            @Suppress("DEPRECATION")
            packageInfo.versionCode
        }
        val versionName = packageInfo.versionName ?: "1.0"
        return AppVersion(versionCode, versionName)
    }

    /**
     * 检查是否有新版本
     * @return 如果有新版本返回 GitHubRelease 信息，否则返回 null
     */
    suspend fun checkForUpdate(): Result<GitHubRelease?> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(GITHUB_API_RELEASES)
                .header("Accept", "application/vnd.github.v3+json")
                .build()

            val response = client.newCall(request).execute()

            if (!response.isSuccessful) {
                return@withContext Result.failure(
                    IOException("Failed to check for update: ${response.code}")
                )
            }

            val body = response.body?.string()
            if (body.isNullOrBlank()) {
                return@withContext Result.failure(
                    IOException("Empty response from GitHub API")
                )
            }

            val release = json.decodeFromString<GitHubRelease>(body)

            // 跳过预发布版本
            if (release.isPrerelease) {
                return@withContext Result.success(null)
            }

            // 解析最新版本
            val latestVersion = AppVersion.fromTag(release.tagName)
                ?: return@withContext Result.failure(
                    IOException("Failed to parse version: ${release.tagName}")
                )

            // 比较版本
            val currentVersion = getCurrentVersion()
            if (latestVersion.isNewerThan(currentVersion)) {
                return@withContext Result.success(release)
            }

            // 没有新版本
            Result.success(null)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 获取 APK 下载链接（优先选择 debug APK）
     */
    fun getApkDownloadUrl(release: GitHubRelease): String? {
        // 优先查找 app-debug.apk
        val debugApk = release.assets.find {
            it.name.equals("app-debug.apk", ignoreCase = true)
        }

        if (debugApk != null) {
            return debugApk.browserDownloadUrl
        }

        // 查找任何 .apk 文件
        val anyApk = release.assets.find {
            it.name.endsWith(".apk", ignoreCase = true)
        }

        return anyApk?.browserDownloadUrl ?: release.htmlUrl
    }
}
