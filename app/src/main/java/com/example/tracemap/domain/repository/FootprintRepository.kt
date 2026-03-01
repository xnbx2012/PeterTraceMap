package com.example.tracemap.domain.repository

import com.example.tracemap.domain.model.AdminLevel
import com.example.tracemap.domain.model.Footprint
import kotlinx.coroutines.flow.Flow

/**
 * 足迹仓库接口
 */
interface FootprintRepository {
    /**
     * 获取所有足迹
     */
    fun getAllFootprints(): Flow<List<Footprint>>

    /**
     * 获取所有足迹（一次性）
     */
    suspend fun getAllFootprintsOnce(): List<Footprint>

    /**
     * 根据ID获取足迹
     */
    suspend fun getFootprintById(id: Long): Footprint?

    /**
     * 根据行政编码获取足迹
     */
    suspend fun getFootprintByAdminCode(adminCode: String): Footprint?

    /**
     * 获取已访问的行政编码集合
     */
    suspend fun getVisitedAdminCodes(): Set<String>

    /**
     * 根据级别获取足迹
     */
    fun getFootprintsByLevel(level: AdminLevel): Flow<List<Footprint>>

    /**
     * 搜索足迹
     */
    fun searchFootprints(query: String): Flow<List<Footprint>>

    /**
     * 插入足迹
     */
    suspend fun insertFootprint(footprint: Footprint): Long

    /**
     * 更新足迹
     */
    suspend fun updateFootprint(footprint: Footprint)

    /**
     * 删除足迹
     */
    suspend fun deleteFootprint(footprint: Footprint)

    /**
     * 根据ID删除足迹
     */
    suspend fun deleteFootprintById(id: Long)

    /**
     * 删除所有足迹
     */
    suspend fun deleteAllFootprints()

    /**
     * 获取指定级别的数量
     */
    suspend fun getCountByLevel(level: AdminLevel): Int

    /**
     * 检查是否已访问
     */
    suspend fun isVisited(adminCode: String): Boolean

    /**
     * 获取统计信息
     */
    suspend fun getStatistics(): Map<AdminLevel, Int>

    /**
     * 导入足迹
     */
    suspend fun importFootprints(footprints: List<Footprint>)

    /**
     * 获取指定区域的足迹数量（包括该区域下的所有子区域）
     */
    suspend fun getFootprintCountByRegion(adminCode: String): Int
}
