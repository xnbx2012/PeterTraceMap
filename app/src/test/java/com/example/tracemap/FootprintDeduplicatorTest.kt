package com.example.tracemap

import com.example.tracemap.data.service.DiscoveredFootprint
import com.example.tracemap.domain.model.AdminLevel
import com.example.tracemap.domain.model.Footprint
import com.example.tracemap.domain.service.FootprintDeduplicator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FootprintDeduplicatorTest {

    private val day1Millis = 1700000000000L
    private val day1Key = FootprintDeduplicator.formatDayKey(day1Millis)
    private val day2Millis = day1Millis + 86_400_000L
    private val day2Key = FootprintDeduplicator.formatDayKey(day2Millis)

    @Test
    fun exactDuplicateSameDay_isSkipped() {
        val existing = listOf(
            Footprint(1, "156450321", "阳朔县", AdminLevel.COUNTY, day1Millis)
        )
        val candidates = listOf(
            DiscoveredFootprint("156450321", "广西 · 桂林 · 阳朔县", "阳朔县", AdminLevel.COUNTY, day1Millis, day1Key)
        )
        val filtered = FootprintDeduplicator.filterNew(candidates, existing)
        assertTrue(filtered.isEmpty())
    }

    @Test
    fun coarserCityOrProvinceSameDay_isSkippedWhenCountyExists() {
        val existing = listOf(
            Footprint(1, "156450321", "阳朔县", AdminLevel.COUNTY, day1Millis)
        )
        val candidates = listOf(
            DiscoveredFootprint("156450300", "广西 · 桂林市", "桂林市", AdminLevel.CITY, day1Millis, day1Key),
            DiscoveredFootprint("156450000", "广西壮族自治区", "广西", AdminLevel.PROVINCE, day1Millis, day1Key)
        )
        val filtered = FootprintDeduplicator.filterNew(candidates, existing)
        assertTrue(filtered.isEmpty())
    }

    @Test
    fun sameBatch_keepsCountyAndDropsCoarserCityAndProvince() {
        val candidates = listOf(
            DiscoveredFootprint("156450000", "广西壮族自治区", "广西", AdminLevel.PROVINCE, day1Millis, day1Key),
            DiscoveredFootprint("156450300", "广西 · 桂林市", "桂林市", AdminLevel.CITY, day1Millis, day1Key),
            DiscoveredFootprint("156450321", "广西 · 桂林 · 阳朔县", "阳朔县", AdminLevel.COUNTY, day1Millis, day1Key)
        )
        val filtered = FootprintDeduplicator.filterNew(candidates, emptyList())
        assertEquals(1, filtered.size)
        assertEquals("156450321", filtered.first().adminCode)
    }

    @Test
    fun samePlaceDifferentDay_isKept() {
        val existing = listOf(
            Footprint(1, "156450321", "阳朔县", AdminLevel.COUNTY, day1Millis)
        )
        val candidates = listOf(
            DiscoveredFootprint("156450321", "广西 · 桂林 · 阳朔县", "阳朔县", AdminLevel.COUNTY, day2Millis, day2Key)
        )
        val filtered = FootprintDeduplicator.filterNew(candidates, existing)
        assertEquals(1, filtered.size)
        assertEquals(day2Key, filtered.first().dayKey)
    }

    @Test
    fun legacy12DigitCode_deduplicatesAgainst9DigitCandidate() {
        val existing = listOf(
            Footprint(1, "156450321000", "阳朔县", AdminLevel.COUNTY, day1Millis)
        )
        val candidates = listOf(
            DiscoveredFootprint("156450321", "广西 · 桂林 · 阳朔县", "阳朔县", AdminLevel.COUNTY, day1Millis, day1Key)
        )
        val filtered = FootprintDeduplicator.filterNew(candidates, existing)
        assertTrue(filtered.isEmpty())
    }
}
