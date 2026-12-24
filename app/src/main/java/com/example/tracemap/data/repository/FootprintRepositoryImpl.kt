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
 * 足迹仓库实现（统一规范化 9 位编码，并兼容历史 12 位记录）
 */
@Singleton
class FootprintRepositoryImpl @Inject constructor(
    private val footprintDao: FootprintDao
) : FootprintRepository {

    private fun normalizeFootprint(footprint: Footprint): Footprint {
        val normCode = AdminCode.normalizeCode(footprint.adminCode)
        val level = try {
            AdminCode.fromString(normCode).getLevel()
        } catch (_: Exception) {
            footprint.level
        }
        return footprint.copy(adminCode = normCode, level = level)
    }

    override fun getAllFootprints(): Flow<List<Footprint>> {
        return footprintDao.getAllFootprints().map { entities ->
            entities.map { normalizeFootprint(it.toDomainModel()) }
        }
    }

    override suspend fun getAllFootprintsOnce(): List<Footprint> {
        return footprintDao.getAllFootprintsOnce().map { normalizeFootprint(it.toDomainModel()) }
    }

    override suspend fun getFootprintById(id: Long): Footprint? {
        return footprintDao.getFootprintById(id)?.toDomainModel()?.let(::normalizeFootprint)
    }

    override suspend fun getFootprintByAdminCode(adminCode: String): Footprint? {
        val norm = AdminCode.normalizeCode(adminCode)
        return footprintDao.getFootprintByAdminCode(norm)?.toDomainModel()?.let(::normalizeFootprint)
    }

    override suspend fun getVisitedAdminCodes(): Set<String> {
        return footprintDao.getVisitedAdminCodes().map { AdminCode.normalizeCode(it) }.toSet()
    }

    override fun getFootprintsByLevel(level: AdminLevel): Flow<List<Footprint>> {
        return footprintDao.getFootprintsByLevel(level).map { entities ->
            entities.map { normalizeFootprint(it.toDomainModel()) }
        }
    }

    override fun searchFootprints(query: String): Flow<List<Footprint>> {
        return footprintDao.searchFootprints(query).map { entities ->
            entities.map { normalizeFootprint(it.toDomainModel()) }
        }
    }

    override suspend fun insertFootprint(footprint: Footprint): Long {
        val normalized = normalizeFootprint(footprint)
        return footprintDao.insertFootprint(FootprintEntity.fromDomainModel(normalized))
    }

    override suspend fun updateFootprint(footprint: Footprint) {
        val normalized = normalizeFootprint(footprint)
        footprintDao.updateFootprint(FootprintEntity.fromDomainModel(normalized))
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
        val norm = AdminCode.normalizeCode(adminCode)
        return footprintDao.isVisited(norm)
    }

    override suspend fun getStatistics(): Map<AdminLevel, Int> {
        val visitedCodes = footprintDao.getVisitedAdminCodes()
        val provinceCodes = mutableSetOf<String>()
        val cityCodes = mutableSetOf<String>()
        val countyCodes = mutableSetOf<String>()

        for (raw in visitedCodes) {
            try {
                val adminCode = AdminCode.fromString(raw)
                when (adminCode.getLevel()) {
                    AdminLevel.COUNTY -> {
                        countyCodes.add(adminCode.fullCode)
                        cityCodes.add(adminCode.cityFullCode)
                        provinceCodes.add(adminCode.provinceFullCode)
                    }
                    AdminLevel.CITY -> {
                        cityCodes.add(adminCode.cityFullCode)
                        provinceCodes.add(adminCode.provinceFullCode)
                    }
                    AdminLevel.PROVINCE -> {
                        provinceCodes.add(adminCode.provinceFullCode)
                    }
                }
            } catch (_: Exception) {
                // Ignore invalid codes
            }
        }

        return mapOf(
            AdminLevel.PROVINCE to provinceCodes.size,
            AdminLevel.CITY to cityCodes.size,
            AdminLevel.COUNTY to countyCodes.size
        )
    }

    override suspend fun importFootprints(footprints: List<Footprint>) {
        val entities = footprints.map { FootprintEntity.fromDomainModel(normalizeFootprint(it)) }
        footprintDao.insertFootprints(entities)
    }

    override suspend fun getFootprintCountByRegion(adminCode: String): Int {
        val norm = AdminCode.normalizeCode(adminCode)
        val prefix = when {
            norm.endsWith("0000") -> norm.substring(0, 5)
            norm.endsWith("00") -> norm.substring(0, 7)
            else -> norm
        }
        return footprintDao.getFootprintCountByRegion(prefix)
    }
}
