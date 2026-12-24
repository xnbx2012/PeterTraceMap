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
 * 应用更新检查服务（修复语义版本比较：1.1 与 v1.1 正确识别为已是最新）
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

    fun getCurrentVersion(): AppVersion {
        val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
        val versionCode = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            packageInfo.longVersionCode.toInt()
        } else {
            @Suppress("DEPRECATION")
            packageInfo.versionCode
        }
        val versionName = packageInfo.versionName ?: "2.1"
        return AppVersion(versionCode, versionName)
    }

    suspend fun checkForUpdate(): Result<GitHubRelease?> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(GITHUB_API_RELEASES)
                .header("Accept", "application/vnd.github.v3+json")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IOException("检查更新失败 (HTTP ${response.code})")
                    )
                }

                val body = response.body?.string()
                if (body.isNullOrBlank()) {
                    return@withContext Result.failure(
                        IOException("服务器返回为空")
                    )
                }

                val release = json.decodeFromString<GitHubRelease>(body)
                if (release.isPrerelease) {
                    return@withContext Result.success(null)
                }

                val latestVersion = AppVersion.fromTag(release.tagName)
                    ?: return@withContext Result.failure(
                        IOException("无法解析版本号: ${release.tagName}")
                    )

                val currentVersion = getCurrentVersion()
                if (latestVersion.isNewerThan(currentVersion)) {
                    Result.success(release)
                } else {
                    Result.success(null)
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun getApkDownloadUrl(release: GitHubRelease): String {
        val debugApk = release.assets.find {
            it.name.equals("app-debug.apk", ignoreCase = true)
        }
        if (debugApk != null) return debugApk.browserDownloadUrl

        val signedApk = release.assets.find {
            it.name.endsWith(".apk", ignoreCase = true) && !it.name.contains("unsigned", ignoreCase = true)
        }
        if (signedApk != null) return signedApk.browserDownloadUrl

        val anyApk = release.assets.find {
            it.name.endsWith(".apk", ignoreCase = true)
        }
        return anyApk?.browserDownloadUrl ?: release.htmlUrl
    }
}
