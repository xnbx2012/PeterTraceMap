package com.example.tracemap

import com.example.tracemap.domain.model.AdminLevel
import com.example.tracemap.domain.model.PlaceSearchItem
import com.example.tracemap.domain.service.TravelTextExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TravelTextExtractorTest {

    private val places = listOf(
        PlaceSearchItem("156530000", "云南省", "云南", AdminLevel.PROVINCE, "156530000", "云南省", "", "", "", "云南省"),
        PlaceSearchItem("156450000", "广西壮族自治区", "广西", AdminLevel.PROVINCE, "156450000", "广西壮族自治区", "", "", "", "广西壮族自治区"),
        PlaceSearchItem("156450300", "桂林市", "桂林市", AdminLevel.CITY, "156450000", "广西壮族自治区", "156450300", "桂林市", "", "广西壮族自治区 · 桂林市"),
        PlaceSearchItem("156450321", "阳朔县", "阳朔县", AdminLevel.COUNTY, "156450000", "广西壮族自治区", "156450300", "桂林市", "阳朔县", "广西壮族自治区 · 桂林市 · 阳朔县"),
        PlaceSearchItem("156440100", "广州市", "广州市", AdminLevel.CITY, "156440000", "广东省", "156440100", "广州市", "", "广东省 · 广州市"),
        PlaceSearchItem("156310000", "上海市", "上海", AdminLevel.PROVINCE, "156310000", "上海市", "", "", "", "上海市"),
        PlaceSearchItem("156510100", "成都市", "成都市", AdminLevel.CITY, "156510000", "四川省", "156510100", "成都市", "", "四川省 · 成都市")
    )

    private val index = TravelTextExtractor.PlaceIndex(places)

    @Test
    fun carrierWelcomeSms_matchesProvinceNicknameAndCity() {
        val hits1 = TravelTextExtractor.extractFromSms(
            "【中国移动】欢迎您来到彩云之南，祝您旅途愉快！",
            1700000000000L,
            index
        )
        assertTrue(hits1.any { it.place.adminCode == "156530000" })

        val hits2 = TravelTextExtractor.extractFromSms(
            "中国电信欢迎您来到美丽桂林，广西电信祝您游玩开心",
            1700000000000L,
            index
        )
        // Should keep specific city桂林市 and drop redundant province广西
        assertEquals(1, hits2.size)
        assertEquals("156450300", hits2.first().place.adminCode)
    }

    @Test
    fun railway12306Sms_matchesBothStations() {
        val hits = TravelTextExtractor.extractFromSms(
            "【铁路12306】您已购5月2日D2964次广州南-桂林北二等座车票",
            1700000000000L,
            index
        )
        val codes = hits.map { it.place.adminCode }.toSet()
        assertTrue("156440100" in codes)
        assertTrue("156450300" in codes)
    }

    @Test
    fun flightSms_resolvesAirportHubNames() {
        val hits = TravelTextExtractor.extractFromSms(
            "【南方航空】您预订的CZ3521航班将于浦东国际机场起飞，到达天府机场",
            1700000000000L,
            index
        )
        val codes = hits.map { it.place.adminCode }.toSet()
        assertTrue("156310000" in codes)
        assertTrue("156510100" in codes)
    }

    @Test
    fun hotelSms_matchesCountyName() {
        val hits = TravelTextExtractor.extractFromSms(
            "【携程】预订成功！您预订的阳朔县西街精品民宿已确认入住",
            1700000000000L,
            index
        )
        assertEquals(1, hits.size)
        assertEquals("156450321", hits.first().place.adminCode)
    }

    @Test
    fun otpSpamSms_isIgnored() {
        val hits = TravelTextExtractor.extractFromSms(
            "【银行】您的验证码是123456，请勿泄露，当前余额500元",
            1700000000000L,
            index
        )
        assertTrue(hits.isEmpty())
    }

    @Test
    fun calendarEvent_matchesLocationAndTitle() {
        val hits = TravelTextExtractor.extractFromCalendar(
            title = "G1234 高铁出差",
            location = "桂林北站",
            eventStartMillis = 1700000000000L,
            index = index
        )
        assertEquals(1, hits.size)
        assertEquals("156450300", hits.first().place.adminCode)
    }
}
