package com.example.tracemap.data.local.database

import androidx.room.*
import com.example.tracemap.data.local.entity.FootprintEntity
import com.example.tracemap.domain.model.AdminLevel
import kotlinx.coroutines.flow.Flow

/**
 * 足迹数据访问对象
 */
@Dao
interface FootprintDao {

    /**
     * 获取所有足迹
     */
    @Query("SELECT * FROM footprints ORDER BY visitDate DESC")
    fun getAllFootprints(): Flow<List<FootprintEntity>>

    /**
     * 获取所有足迹（一次性）
     */
    @Query("SELECT * FROM footprints ORDER BY visitDate DESC")
    suspend fun getAllFootprintsOnce(): List<FootprintEntity>

    /**
     * 根据ID获取足迹
     */
    @Query("SELECT * FROM footprints WHERE id = :id")
    suspend fun getFootprintById(id: Long): FootprintEntity?

    /**
     * 根据行政编码获取足迹
     */
    @Query("SELECT * FROM footprints WHERE adminCode = :adminCode LIMIT 1")
    suspend fun getFootprintByAdminCode(adminCode: String): FootprintEntity?

    /**
     * 获取已访问的行政编码集合
     */
    @Query("SELECT adminCode FROM footprints")
    suspend fun getVisitedAdminCodes(): List<String>

    /**
     * 根据级别获取足迹
     */
    @Query("SELECT * FROM footprints WHERE level = :level ORDER BY visitDate DESC")
    fun getFootprintsByLevel(level: AdminLevel): Flow<List<FootprintEntity>>

    /**
     * 搜索足迹（按名称）
     */
    @Query("SELECT * FROM footprints WHERE adminName LIKE '%' || :query || '%' ORDER BY visitDate DESC")
    fun searchFootprints(query: String): Flow<List<FootprintEntity>>

    /**
     * 插入足迹
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFootprint(footprint: FootprintEntity): Long

    /**
     * 批量插入足迹
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFootprints(footprints: List<FootprintEntity>)

    /**
     * 更新足迹
     */
    @Update
    suspend fun updateFootprint(footprint: FootprintEntity)

    /**
     * 删除足迹
     */
    @Delete
    suspend fun deleteFootprint(footprint: FootprintEntity)

    /**
     * 根据ID删除足迹
     */
    @Query("DELETE FROM footprints WHERE id = :id")
    suspend fun deleteFootprintById(id: Long)

    /**
     * 删除所有足迹
     */
    @Query("DELETE FROM footprints")
    suspend fun deleteAllFootprints()

    /**
     * 获取统计信息
     */
    @Query("SELECT COUNT(*) FROM footprints WHERE level = :level")
    suspend fun getCountByLevel(level: AdminLevel): Int

    /**
     * 获取最早访问日期
     */
    @Query("SELECT MIN(visitDate) FROM footprints")
    suspend fun getEarliestVisitDate(): Long?

    /**
     * 获取最晚访问日期
     */
    @Query("SELECT MAX(visitDate) FROM footprints")
    suspend fun getLatestVisitDate(): Long?

    /**
     * 检查是否已访问某个区域
     */
    @Query("SELECT EXISTS(SELECT 1 FROM footprints WHERE adminCode = :adminCode)")
    suspend fun isVisited(adminCode: String): Boolean

    /**
     * 获取省份下的所有足迹
     */
    @Query("SELECT * FROM footprints WHERE adminCode LIKE :provinceCode || '%' ORDER BY visitDate DESC")
    fun getFootprintsByProvince(provinceCode: String): Flow<List<FootprintEntity>>

    /**
     * 获取城市下的所有足迹
     */
    @Query("SELECT * FROM footprints WHERE adminCode LIKE :provinceCode || :cityCode || '%' ORDER BY visitDate DESC")
    fun getFootprintsByCity(provinceCode: String, cityCode: String): Flow<List<FootprintEntity>>

    /**
     * 获取指定区域的足迹数量（包括该区域下的所有子区域）
     */
    @Query("""
        SELECT COUNT(*) FROM footprints
        WHERE adminCode LIKE :adminCode || '%'
    """)
    suspend fun getFootprintCountByRegion(adminCode: String): Int
}
