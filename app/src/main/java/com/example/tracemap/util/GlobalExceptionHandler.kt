package com.example.tracemap.util

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.PrintWriter
import java.io.StringWriter
import java.lang.ref.WeakReference

/**
 * 全局异常处理器
 * 捕获所有未处理的异常，防止应用闪退
 */
class GlobalExceptionHandler private constructor(
    context: Context
) : Thread.UncaughtExceptionHandler {

    private val contextRef = WeakReference(context.applicationContext)
    private val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    companion object {
        @Volatile
        private var instance: GlobalExceptionHandler? = null

        fun initialize(context: Context) {
            if (instance == null) {
                synchronized(this) {
                    if (instance == null) {
                        instance = GlobalExceptionHandler(context)
                        Thread.setDefaultUncaughtExceptionHandler(instance)
                    }
                }
            }
        }

        fun getInstance(): GlobalExceptionHandler? = instance
    }

    override fun uncaughtException(thread: Thread, throwable: Throwable) {
        val context = contextRef.get()

        // 记录异常到日志文件
        if (context != null) {
            val stackTrace = getStackTrace(throwable)
            val deviceInfo = getDeviceInfo()

            scope.launch {
                ErrorLogger.logError(
                    context,
                    throwable,
                    """
                    |
                    |Thread: ${thread.name}
                    |Device Info: $deviceInfo
                    |Stack Trace:
                    |$stackTrace
                    """.trimMargin()
                )
            }
        }

        // 调用默认处理器（显示系统错误对话框）
        defaultHandler?.uncaughtException(thread, throwable)
    }

    /**
     * 获取异常堆栈信息
     */
    private fun getStackTrace(throwable: Throwable): String {
        val stringWriter = StringWriter()
        val printWriter = PrintWriter(stringWriter)
        throwable.printStackTrace(printWriter)
        return stringWriter.toString()
    }

    /**
     * 获取设备信息
     */
    private fun getDeviceInfo(): String {
        return try {
            val context = contextRef.get() ?: return "Context not available"

            """
            |
            |APP Version: ${getAppVersion(context)}
            |Android Version: ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})
            |Device: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}
            |Product: ${android.os.Build.PRODUCT}
            """.trimMargin()
        } catch (e: Exception) {
            "Unable to get device info: ${e.message}"
        }
    }

    /**
     * 获取应用版本号
     */
    private fun getAppVersion(context: Context): String {
        return try {
            val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            "${packageInfo.versionName} (${packageInfo.versionCode})"
        } catch (e: Exception) {
            "Unknown"
        }
    }
}
