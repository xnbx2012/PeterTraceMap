package com.example.tracemap.data.repository

import com.example.tracemap.data.local.database.FootprintDao
import com.example.tracemap.data.local.entity.FootprintEntity
import com.example.tracemap.domain.model.AdminCode
import com.example.tracemap.domain.model.AdminLevel
import com.example.tracemap.domain.model.Footprint
import com.example.tracemap.domain.repository.FootprintRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 足迹仓库实现
 */
@Singleton
class FootprintRepositoryImpl @Inject constructor(
    private val footprintDao: FootprintDao
) : FootprintRepository {

    override fun getAllFootprints(): Flow<List<Footprint>> {
        return footprintDao.getAllFootprints().map { entities ->
            entities.map { it.toDomainModel() }
        }
    }

    override suspend fun getAllFootprintsOnce(): List<Footprint> {
        return footprintDao.getAllFootprintsOnce().map { it.toDomainModel() }
    }

    override suspend fun getFootprintById(id: Long): Footprint? {
        return footprintDao.getFootprintById(id)?.toDomainModel()
    }

    override suspend fun getFootprintByAdminCode(adminCode: String): Footprint? {
        return footprintDao.getFootprintByAdminCode(adminCode)?.toDomainModel()
    }

    override suspend fun getVisitedAdminCodes(): Set<String> {
        return footprintDao.getVisitedAdminCodes().toSet()
    }

    override fun getFootprintsByLevel(level: AdminLevel): Flow<List<Footprint>> {
        return footprintDao.getFootprintsByLevel(level).map { entities ->
            entities.map { it.toDomainModel() }
        }
    }

    override fun searchFootprints(query: String): Flow<List<Footprint>> {
        return footprintDao.searchFootprints(query).map { entities ->
            entities.map { it.toDomainModel() }
        }
    }

    override suspend fun insertFootprint(footprint: Footprint): Long {
        val entity = FootprintEntity.fromDomainModel(footprint)
        return footprintDao.insertFootprint(entity)
    }

    override suspend fun updateFootprint(footprint: Footprint) {
        val entity = FootprintEntity.fromDomainModel(footprint)
        footprintDao.updateFootprint(entity)
    }

    override suspend fun deleteFootprint(footprint: Footprint) {
        val entity = FootprintEntity.fromDomainModel(footprint)
        footprintDao.deleteFootprint(entity)
    }

    override suspend fun deleteFootprintById(id: Long) {
        footprintDao.deleteFootprintById(id)
    }

    override suspend fun deleteAllFootprints() {
        footprintDao.deleteAllFootprints()
    }

    override suspend fun getCountByLevel(level: AdminLevel): Int {
        return footprintDao.getCountByLevel(level)
    }

    override suspend fun isVisited(adminCode: String): Boolean {
        return footprintDao.isVisited(adminCode)
    }

    override suspend fun getStatistics(): Map<AdminLevel, Int> {
        // 获取所有已访问的行政编码
        val visitedCodes = footprintDao.getVisitedAdminCodes()

        // 用于存储唯一编码的集合
        val provinceCodes = mutableSetOf<String>()
        val cityCodes = mutableSetOf<String>()
        val countyCodes = mutableSetOf<String>()

        // 遍历所有已访问的编码，展开到所有级别
        for (code in visitedCodes) {
            try {
                val adminCode = AdminCode.fromString(code)

                // 根据足迹的级别，将编码添加到相应的集合
                // 同时将父级编码也添加到对应的集合
                when (adminCode.getLevel()) {
                    AdminLevel.COUNTY -> {
                        // 县级足迹：添加县级、市级、省级编码
                        countyCodes.add(adminCode.fullCode)
                        cityCodes.add(adminCode.cityFullCode)
                        provinceCodes.add(adminCode.provinceFullCode)
                    }
                    AdminLevel.CITY -> {
                        // 市级足迹：添加市级、省级编码
                        cityCodes.add(adminCode.cityFullCode)
                        provinceCodes.add(adminCode.provinceFullCode)
                    }
                    AdminLevel.PROVINCE -> {
                        // 省级足迹：只添加省级编码
                        provinceCodes.add(adminCode.provinceFullCode)
                    }
                }
            } catch (e: Exception) {
                // 忽略无效编码
            }
        }

        return mapOf(
            AdminLevel.PROVINCE to provinceCodes.size,
            AdminLevel.CITY to cityCodes.size,
            AdminLevel.COUNTY to countyCodes.size
        )
    }

    override suspend fun importFootprints(footprints: List<Footprint>) {
        val entities = footprints.map { FootprintEntity.fromDomainModel(it) }
        footprintDao.insertFootprints(entities)
    }

    override suspend fun getFootprintCountByRegion(adminCode: String): Int {
        return footprintDao.getFootprintCountByRegion(adminCode)
    }
}
