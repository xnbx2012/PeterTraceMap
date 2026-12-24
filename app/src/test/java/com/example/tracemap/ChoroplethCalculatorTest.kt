package com.example.tracemap

import com.example.tracemap.data.preferences.MapColorMode
import com.example.tracemap.domain.model.AdminLevel
import com.example.tracemap.domain.model.Footprint
import com.example.tracemap.domain.service.ChoroplethCalculator
import com.example.tracemap.domain.service.RegionMeta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChoroplethCalculatorTest {

    private val provs = listOf(
        RegionMeta("156450000", AdminLevel.PROVINCE, "156450000", "156450000", 2)
    )
    private val cities = listOf(
        RegionMeta("156450300", AdminLevel.CITY, "156450000", "156450300", 2)
    )
    private val counties = listOf(
        RegionMeta("156450321", AdminLevel.COUNTY, "156450000", "156450300", 1),
        RegionMeta("156450302", AdminLevel.COUNTY, "156450000", "156450300", 1)
    )

    @Test
    fun countyVisit_rollsUpToCityAndProvinceCoverage() {
        val footprints = listOf(
            Footprint(1, "156450321", "阳朔县", AdminLevel.COUNTY, 1000L)
        )
        val result = ChoroplethCalculator.calculate(
            footprints, provs, cities, counties, MapColorMode.COVERAGE
        )
        val provHeat = result.heatByCode["156450000"]!!
        val cityHeat = result.heatByCode["156450300"]!!
        assertEquals(1, provHeat.visitedCountyCount)
        assertEquals(2, provHeat.totalCountyCount)
        assertEquals(0.5f, provHeat.coverageRatio, 0.001f)
        assertTrue(cityHeat.heatTier >= 3)
        assertEquals(1, result.overallStats.visitedProvinces)
        assertEquals(1, result.overallStats.visitedCities)
        assertEquals(1, result.overallStats.visitedCounties)
    }

    @Test
    fun legacy12DigitCode_isNormalizedCorrectly() {
        val footprints = listOf(
            Footprint(1, "156450321000", "阳朔县", AdminLevel.COUNTY, 1000L)
        )
        val result = ChoroplethCalculator.calculate(
            footprints, provs, cities, counties, MapColorMode.FREQUENCY
        )
        assertEquals(1, result.overallStats.visitedCounties)
        assertTrue(result.heatByCode["156450321"]!!.isVisited)
    }
}
