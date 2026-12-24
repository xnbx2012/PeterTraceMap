package com.example.tracemap.data.service

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
interface AutoCheckInEntryPoint {
    fun autoCheckInManager(): AutoCheckInManager
}

/**
 * 后台低功耗自动打卡 Worker（通过 Hilt EntryPoint 获取单例管理器）。
 */
class AutoCheckInWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val manager = EntryPointAccessors.fromApplication(
                applicationContext,
                AutoCheckInEntryPoint::class.java
            ).autoCheckInManager()
            manager.performCheckInNow()
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
