package com.example.tracemap

import com.example.tracemap.domain.model.AdminLevel
import com.example.tracemap.domain.model.PlaceSearchItem
import com.example.tracemap.domain.service.PlaceSearchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaceSearchEngineTest {

    private val samples = listOf(
        PlaceSearchItem(
            adminCode = "156450000", name = "广西壮族自治区", shortName = "广西",
            level = AdminLevel.PROVINCE, provinceCode = "156450000", provinceName = "广西壮族自治区",
            cityCode = "", cityName = "", countyName = "", displayFullPath = "广西壮族自治区"
        ),
        PlaceSearchItem(
            adminCode = "156450300", name = "桂林市", shortName = "桂林市",
            level = AdminLevel.CITY, provinceCode = "156450000", provinceName = "广西壮族自治区",
            cityCode = "156450300", cityName = "桂林市", countyName = "", displayFullPath = "广西壮族自治区 · 桂林市"
        ),
        PlaceSearchItem(
            adminCode = "156450321", name = "阳朔县", shortName = "阳朔县",
            level = AdminLevel.COUNTY, provinceCode = "156450000", provinceName = "广西壮族自治区",
            cityCode = "156450300", cityName = "桂林市", countyName = "阳朔县",
            displayFullPath = "广西壮族自治区 · 桂林市 · 阳朔县"
        ),
        PlaceSearchItem(
            adminCode = "156110105", name = "朝阳区", shortName = "朝阳区",
            level = AdminLevel.COUNTY, provinceCode = "156110000", provinceName = "北京市",
            cityCode = "156110000", cityName = "", countyName = "朝阳区",
            displayFullPath = "北京市 · 朝阳区"
        ),
        PlaceSearchItem(
            adminCode = "156211300", name = "朝阳市", shortName = "朝阳市",
            level = AdminLevel.CITY, provinceCode = "156210000", provinceName = "辽宁省",
            cityCode = "156211300", cityName = "朝阳市", countyName = "",
            displayFullPath = "辽宁省 · 朝阳市"
        )
    )

    @Test
    fun searchGuilin_ranksGuilinCityFirst() {
        val results = PlaceSearchEngine.search(samples, "桂林")
        assertTrue(results.isNotEmpty())
        assertEquals("156450300", results.first().adminCode)
        assertEquals("广西壮族自治区 · 桂林市", results.first().displayFullPath)
    }

    @Test
    fun searchYangshuo_returnsFullProvinceCityCounty() {
        val results = PlaceSearchEngine.search(samples, "阳朔")
        assertEquals(1, results.size)
        assertEquals("广西壮族自治区 · 桂林市 · 阳朔县", results.first().displayFullPath)
    }

    @Test
    fun searchChaoyang_returnsBothCityAndDistrict() {
        val results = PlaceSearchEngine.search(samples, "朝阳")
        assertEquals(2, results.size)
    }
}
