package com.example.tracemap

import com.example.tracemap.domain.service.Iso6709Parser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class Iso6709ParserTest {

    @Test
    fun parseStandardLocation_returnsLatLon() {
        val res = Iso6709Parser.parse("+25.2740+110.2990/")
        assertNotNull(res)
        assertEquals(25.2740, res!!.first, 0.0001)
        assertEquals(110.2990, res.second, 0.0001)
    }

    @Test
    fun parseWithAltitude_ignoresAltitude() {
        val res = Iso6709Parser.parse("+39.9042+116.4074+45.2/")
        assertNotNull(res)
        assertEquals(39.9042, res!!.first, 0.0001)
        assertEquals(116.4074, res.second, 0.0001)
    }

    @Test
    fun parseZeroOrInvalid_returnsNull() {
        assertNull(Iso6709Parser.parse("+0.0000+0.0000/"))
        assertNull(Iso6709Parser.parse(""))
        assertNull(Iso6709Parser.parse("not-a-location"))
        assertNull(Iso6709Parser.parse("+95.00+110.00/"))
    }
}
