package com.example.tracemap.util

import android.content.Context
import android.os.Build
import android.os.Environment
import androidx.annotation.RequiresApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileWriter
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 错误日志记录工具
 * 将错误信息写入本地文件，便于问题排查
 */
object ErrorLogger {

    private const val LOG_DIR = "error_logs"
    private const val LOG_FILE_PREFIX = "error_"
    private const val LOG_FILE_EXTENSION = ".log"
    private const val MAX_LOG_FILES = 10 // 最多保留10个日志文件

    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
    private val fileDateFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault())

    /**
     * 记录异常到日志文件
     */
    suspend fun logError(
        context: Context,
        throwable: Throwable,
        additionalInfo: String = ""
    ): File? = withContext(Dispatchers.IO) {
        try {
            val logFile = getLogFile(context)
            val writer = FileWriter(logFile, true) // append mode

            writer.use {
                // 写入时间戳
                it.write("===== ${dateFormat.format(Date())} =====\n")
                it.write("Error: ${throwable.javaClass.simpleName}\n")
                it.write("Message: ${throwable.message}\n")

                // 写入额外信息
                if (additionalInfo.isNotEmpty()) {
                    it.write("Info: $additionalInfo\n")
                }

                // 写入堆栈跟踪
                it.write("Stack Trace:\n")
                throwable.stackTrace.forEach { element ->
                    it.write("    at $element\n")
                }

                // 写入原因（如果有）
                var cause = throwable.cause
                var depth = 0
                while (cause != null && depth < 5) {
                    it.write("Caused by: ${cause.javaClass.simpleName}: ${cause.message}\n")
                    cause.stackTrace.forEach { element ->
                        it.write("        at $element\n")
                    }
                    cause = cause.cause
                    depth++
                }

                it.write("\n")
            }

            // 清理旧日志文件
            cleanOldLogFiles(context)

            logFile
        } catch (e: IOException) {
            e.printStackTrace()
            null
        }
    }

    /**
     * 记录普通日志信息
     */
    suspend fun logInfo(
        context: Context,
        message: String
    ): File? = withContext(Dispatchers.IO) {
        try {
            val logFile = getLogFile(context)
            val writer = FileWriter(logFile, true)

            writer.use {
                it.write("===== ${dateFormat.format(Date())} =====\n")
                it.write("INFO: $message\n\n")
            }

            logFile
        } catch (e: IOException) {
            e.printStackTrace()
            null
        }
    }

    /**
     * 获取日志文件
     */
    private fun getLogFile(context: Context): File {
        val logDir = getLogDirectory(context)
        if (!logDir.exists()) {
            logDir.mkdirs()
        }

        // 使用当天的日期作为文件名
        val fileName = "$LOG_FILE_PREFIX${fileDateFormat.format(Date())}$LOG_FILE_EXTENSION"
        return File(logDir, fileName)
    }

    /**
     * 获取日志目录
     */
    private fun getLogDirectory(context: Context): File {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Android 11+ 使用应用专用目录
            File(context.getExternalFilesDir(null), LOG_DIR)
        } else {
            @Suppress("DEPRECATION")
            File(Environment.getExternalStorageDirectory(), "Android/data/${context.packageName}/files/$LOG_DIR")
        }
    }

    /**
     * 清理旧的日志文件
     */
    private fun cleanOldLogFiles(context: Context) {
        try {
            val logDir = getLogDirectory(context)
            if (!logDir.exists()) return

            val logFiles = logDir.listFiles()
                ?.filter { it.name.startsWith(LOG_FILE_PREFIX) }
                ?.sortedByDescending { it.lastModified() }
                ?: return

            // 删除超过限制数量的旧日志
            if (logFiles.size > MAX_LOG_FILES) {
                logFiles.drop(MAX_LOG_FILES).forEach { it.delete() }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /**
     * 获取最近的日志文件列表
     */
    fun getRecentLogFiles(context: Context): List<File> {
        return try {
            val logDir = getLogDirectory(context)
            if (!logDir.exists()) return emptyList()

            logDir.listFiles()
                ?.filter { it.name.startsWith(LOG_FILE_PREFIX) }
                ?.sortedByDescending { it.lastModified() }
                ?.take(10)
                ?: emptyList()
        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
        }
    }

    /**
     * 读取日志文件内容
     */
    suspend fun readLogFile(file: File): String = withContext(Dispatchers.IO) {
        try {
            file.readText()
        } catch (e: Exception) {
            "无法读取日志文件: ${e.message}"
        }
    }

    /**
     * 清除所有日志
     */
    fun clearAllLogs(context: Context): Boolean {
        return try {
            val logDir = getLogDirectory(context)
            if (logDir.exists()) {
                logDir.listFiles()?.forEach { it.delete() }
            }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    /**
     * 获取日志总大小
     */
    fun getTotalLogSize(context: Context): Long {
        return try {
            val logDir = getLogDirectory(context)
            if (!logDir.exists()) return 0

            logDir.listFiles()
                ?.filter { it.name.startsWith(LOG_FILE_PREFIX) }
                ?.sumOf { it.length() }
                ?: 0
        } catch (e: Exception) {
            e.printStackTrace()
            0
        }
    }
}
