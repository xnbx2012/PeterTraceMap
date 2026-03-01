package com.example.tracemap

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

/**
 * 应用程序入口
 * 初始化全局组件和异常处理
 */
@HiltAndroidApp
class TraceMapApp : Application() {

    override fun onCreate() {
        super.onCreate()

        // 初始化全局异常处理器
        try {
            com.example.tracemap.util.GlobalExceptionHandler.initialize(this)
        } catch (e: Exception) {
            // 初始化失败也要记录，避免闪退
            e.printStackTrace()
        }
    }
}
