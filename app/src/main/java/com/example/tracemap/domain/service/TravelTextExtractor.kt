package com.example.tracemap.domain.service

import com.example.tracemap.domain.model.AdminLevel
import com.example.tracemap.domain.model.PlaceSearchItem
import java.util.Calendar

data class ExtractedPlaceHit(
    val place: PlaceSearchItem,
    val sourceLabel: String,
    val travelDateMillis: Long
)

/**
 * 纯 Kotlin 离线出行短信与日历行程识别引擎。
 * 重点覆盖三类高命中率记录：
 * 1. 运营商跨省/跨市欢迎短信（移动/联通/电信/广电）
 * 2. 12306 高铁/火车票 & 航班值机短信（含主要机场/高铁站映射）
 * 3. 酒店入住 & 景区门票短信 & 系统日历行程
 */
object TravelTextExtractor {

    private val SPAM_OR_OTP_WORDS = listOf(
        "验证码", "动态码", "校验码", "确认码", "取件码", "取餐码",
        "快递", "丰巢", "菜鸟", "外卖", "还款", "扣款", "余额", "信用卡", "理财", "贷款", "透支"
    )

    private val CARRIER_WELCOME_WORDS = listOf(
        "欢迎来到", "欢迎您来到", "欢迎抵达", "欢迎您抵达", "欢迎光临",
        "祝您旅途愉快", "祝您在", "来到美丽", "中国移动欢迎", "中国联通欢迎", "中国电信欢迎", "中国广电欢迎"
    )

    private val TRANSIT_WORDS = listOf(
        "12306", "铁路", "次列车", "车票", "高铁", "动车", "候车", "检票", "发车",
        "航班", "登机", "值机", "机场", "航空", "航站楼", "起飞", "到达"
    )

    private val HOTEL_SCENIC_WORDS = listOf(
        "酒店", "民宿", "客栈", "入住", "退房", "景区", "门票", "预订成功",
        "携程", "去哪儿", "同程", "飞猪", "途家", "华住", "亚朵", "如家", "全季", "汉庭", "维也纳"
    )

    private val CALENDAR_TRAVEL_CUES = listOf(
        "航班", "高铁", "火车", "列车", "动车", "酒店", "民宿", "客栈", "景区",
        "门票", "旅游", "出差", "机场", "站", "飞往", "前往", "自驾", "车次"
    )

    private val PROVINCE_NICKNAMES = listOf(
        "彩云之南" to "云南省",
        "七彩云南" to "云南省",
        "天府之国" to "四川省",
        "壮美广西" to "广西壮族自治区",
        "大美新疆" to "新疆维吾尔自治区",
        "雪域高原" to "西藏自治区",
        "多彩贵州" to "贵州省",
        "水韵江苏" to "江苏省",
        "诗画浙江" to "浙江省",
        "大美青海" to "青海省",
        "灵秀湖北" to "湖北省",
        "好客山东" to "山东省",
        "清新福建" to "福建省",
        "老家河南" to "河南省",
        "魅力湖南" to "湖南省",
        "塞上江南" to "宁夏回族自治区",
        "巴渝" to "重庆市",
        "齐鲁" to "山东省",
        "潇湘" to "湖南省",
        "八闽" to "福建省",
        "荆楚" to "湖北省",
        "赣鄱" to "江西省",
        "三晋" to "山西省",
        "三秦" to "陕西省",
        "岭南" to "广东省",
        "燕赵" to "河北省"
    )

    /** 常用机场 / 枢纽简称 -> 所属城市名 */
    private val AIRPORT_AND_HUB_TO_CITY = mapOf(
        "浦东" to "上海市",
        "虹桥" to "上海市",
        "大兴" to "北京市",
        "首都" to "北京市",
        "白云" to "广州市",
        "宝安" to "深圳市",
        "双流" to "成都市",
        "天府" to "成都市",
        "咸阳" to "西安市",
        "萧山" to "杭州市",
        "禄口" to "南京市",
        "江北" to "重庆市",
        "美兰" to "海口市",
        "凤凰" to "三亚市",
        "两江" to "桂林市",
        "长水" to "昆明市",
        "黄花" to "长沙市",
        "天河" to "武汉市",
        "新郑" to "郑州市",
        "桃仙" to "沈阳市",
        "太平" to "哈尔滨市",
        "胶东" to "青岛市",
        "流亭" to "青岛市",
        "高崎" to "厦门市",
        "长乐" to "福州市",
        "吴圩" to "南宁市",
        "龙洞堡" to "贵阳市",
        "贡嘎" to "拉萨市",
        "地窝堡" to "乌鲁木齐市",
        "天山" to "乌鲁木齐市",
        "遥墙" to "济南市",
        "武宿" to "太原市",
        "正定" to "石家庄市",
        "滨海" to "天津市",
        "周水子" to "大连市",
        "龙嘉" to "长春市",
        "白塔" to "呼和浩特市",
        "中川" to "兰州市",
        "曹家堡" to "西宁市",
        "河东" to "银川市",
        "昌北" to "南昌市",
        "新桥" to "合肥市",
        "硕放" to "无锡市",
        "栎社" to "宁波市",
        "三义" to "丽江市",
        "嘎洒" to "西双版纳傣族自治州",
        "西双版纳" to "西双版纳傣族自治州",
        "黄果树" to "安顺市",
        "荷花" to "张家界市",
        "屯溪" to "黄山市",
        "武夷山" to "武夷山市",
        "敦煌" to "敦煌市",
        "九寨" to "九寨沟县"
    )

    private val ROUTE_REGEX = Regex("([\\u4e00-\\u9fa5]{2,8})(?:[-—–~至到]|->)([\\u4e00-\\u9fa5]{2,8})")
    private val FULL_DATE_REGEX = Regex("(20\\d{2})[年./-](\\d{1,2})[月./-](\\d{1,2})日?")
    private val SHORT_DATE_REGEX = Regex("(\\d{1,2})月(\\d{1,2})日")

    private val ADMIN_SUFFIXES = listOf(
        "壮族自治区", "维吾尔自治区", "回族自治区", "自治区", "特别行政区",
        "自治州", "自治县", "自治旗", "林区", "地区", "省", "市", "区", "县", "盟", "旗"
    )

    private val STATION_SUFFIXES = listOf(
        "国际机场", "机场", "高铁站", "火车站", "客运站", "东站", "西站", "南站", "北站", "站", "东", "西", "南", "北"
    )

    /** 过于宽泛的常见汉字地名，仅在带行政后缀或完整匹配时才识别，避免误判 */
    private val AMBIGUOUS_SHORT_NAMES = setOf(
        "中", "东", "南", "西", "北", "和平", "新华", "解放", "人民", "光明", "胜利", "幸福",
        "建设", "红旗", "城关", "城中", "郊区", "城区", "矿区", "中心", "开发", "新建", "友好",
        "复兴", "向阳", "朝阳", "安康", "安全", "长寿", "平安", "兴隆", "吉祥", "永安", "太平",
        "大同", "开元", "长安", "高新", "经济", "新站", "江北", "江南", "河东", "河西", "山西"
    )

    class PlaceIndex(allItems: List<PlaceSearchItem>) {
        val byExactName: Map<String, PlaceSearchItem>
        val byProvinceName: Map<String, PlaceSearchItem>
        val cityAndProvKeywords: List<Pair<String, PlaceSearchItem>>
        val countyKeywords: List<Pair<String, PlaceSearchItem>>

        init {
            val exact = HashMap<String, PlaceSearchItem>(allItems.size * 2)
            val provByName = HashMap<String, PlaceSearchItem>()
            val cityProvList = ArrayList<Pair<String, PlaceSearchItem>>()
            val countyList = ArrayList<Pair<String, PlaceSearchItem>>()

            // Order so city/province take precedence over same-name districts
            val ordered = allItems.sortedBy {
                when (it.level) {
                    AdminLevel.PROVINCE -> 0
                    AdminLevel.CITY -> 1
                    AdminLevel.COUNTY -> 2
                }
            }

            for (item in ordered) {
                exact.putIfAbsent(item.name, item)
                if (item.shortName.length >= 2) {
                    exact.putIfAbsent(item.shortName, item)
                }
                if (item.level == AdminLevel.PROVINCE) {
                    provByName[item.name] = item
                }

                val stripped = stripAdminSuffix(item.name)
                if (stripped.length >= 2) {
                    if (stripped !in AMBIGUOUS_SHORT_NAMES) {
                        exact.putIfAbsent(stripped, item)
                    }
                }

                when (item.level) {
                    AdminLevel.PROVINCE -> {
                        cityProvList.add(item.name to item)
                        if (item.shortName.length >= 2 && item.shortName !in AMBIGUOUS_SHORT_NAMES) {
                            cityProvList.add(item.shortName to item)
                        }
                    }
                    AdminLevel.CITY -> {
                        cityProvList.add(item.name to item)
                        if (stripped.length >= 2 && stripped !in AMBIGUOUS_SHORT_NAMES) {
                            cityProvList.add(stripped to item)
                        }
                    }
                    AdminLevel.COUNTY -> {
                        if (item.name.length >= 3) {
                            countyList.add(item.name to item)
                        }
                    }
                }
            }

            byExactName = exact
            byProvinceName = provByName
            // Longer keywords first so e.g. "乌鲁木齐" matches before shorter fragments
            cityAndProvKeywords = cityProvList.distinctBy { it.first }.sortedByDescending { it.first.length }
            countyKeywords = countyList.distinctBy { it.first }.sortedByDescending { it.first.length }
        }

        fun resolveToken(rawToken: String): PlaceSearchItem? {
            val cleaned = rawToken.trim().replace(Regex("T\\d$"), "")
            if (cleaned.length < 2) return null

            // Check airport/hub dictionary first
            for ((hub, cityName) in AIRPORT_AND_HUB_TO_CITY) {
                if (cleaned == hub || cleaned.startsWith(hub) || cleaned.endsWith(hub)) {
                    byExactName[cityName]?.let { return it }
                }
            }

            byExactName[cleaned]?.let { return it }

            var trimmed = cleaned
            for (suf in STATION_SUFFIXES) {
                if (trimmed.endsWith(suf) && trimmed.length > suf.length + 1) {
                    trimmed = trimmed.removeSuffix(suf)
                    break
                }
            }
            if (trimmed.length >= 2) {
                byExactName[trimmed]?.let { return it }
            }
            return null
        }

        fun findMentionedPlaces(text: String, allowProvinceFallback: Boolean): List<PlaceSearchItem> {
            val found = LinkedHashMap<String, PlaceSearchItem>()

            // 1. Check county full names first (e.g. "阳朔县", "香格里拉市", "九寨沟县")
            for ((kw, item) in countyKeywords) {
                if (text.contains(kw)) {
                    found[item.adminCode] = item
                }
            }

            // 2. Check city/province names & hubs
            for ((kw, item) in cityAndProvKeywords) {
                if (item.level == AdminLevel.PROVINCE && !allowProvinceFallback) continue
                if (text.contains(kw)) {
                    // Skip province if a more specific city/county in the same province is already matched
                    if (item.level == AdminLevel.PROVINCE &&
                        found.values.any { it.provinceCode == item.adminCode && it.level != AdminLevel.PROVINCE }
                    ) {
                        continue
                    }
                    found.putIfAbsent(item.adminCode, item)
                }
            }

            return found.values.toList()
        }
    }

    fun extractFromSms(
        body: String,
        receivedMillis: Long,
        index: PlaceIndex
    ): List<ExtractedPlaceHit> {
        val text = body.trim()
        if (text.length < 6) return emptyList()

        val isWelcome = CARRIER_WELCOME_WORDS.any { text.contains(it) }
        val isTransit = TRANSIT_WORDS.any { text.contains(it) }
        val isHotelOrScenic = HOTEL_SCENIC_WORDS.any { text.contains(it) }

        if (!isWelcome && !isTransit && !isHotelOrScenic) return emptyList()

        // Filter out OTP/bank/courier noise unless it's clearly a carrier welcome or ticket SMS
        if (SPAM_OR_OTP_WORDS.any { text.contains(it) } && !isWelcome && !text.contains("12306") && !text.contains("航班")) {
            return emptyList()
        }

        val travelDate = parseTravelDate(text, receivedMillis)
        val hits = LinkedHashMap<String, ExtractedPlaceHit>()

        // 1. Carrier welcome SMS
        if (isWelcome) {
            for ((nick, provName) in PROVINCE_NICKNAMES) {
                if (text.contains(nick)) {
                    index.byProvinceName[provName]?.let { p ->
                        hits.putIfAbsent(p.adminCode, ExtractedPlaceHit(p, "运营商欢迎短信", travelDate))
                    }
                }
            }
            val matched = index.findMentionedPlaces(text, allowProvinceFallback = true)
            for (p in matched) {
                // Prefer most specific place in a welcome message
                hits.putIfAbsent(p.adminCode, ExtractedPlaceHit(p, "运营商欢迎短信", travelDate))
            }
        }

        // 2. Transit SMS (12306 / flights)
        if (isTransit) {
            val label = if (text.contains("12306") || text.contains("列车") || text.contains("高铁") || text.contains("动车")) {
                "铁路出行短信"
            } else {
                "航班出行短信"
            }

            // Route pair matching (e.g. "广州南-桂林北", "北京大兴至成都天府")
            for (m in ROUTE_REGEX.findAll(text)) {
                val left = m.groupValues[1]
                val right = m.groupValues[2]
                // Skip obvious non-place ranges like "08-12" or "上午-下午"
                listOf(left, right).forEach { token ->
                    index.resolveToken(token)?.let { p ->
                        hits.putIfAbsent(p.adminCode, ExtractedPlaceHit(p, label, travelDate))
                    }
                }
            }

            // Airport/hub keyword matching
            for ((hub, cityName) in AIRPORT_AND_HUB_TO_CITY) {
                if (text.contains(hub) && (text.contains("机场") || text.contains("航班") || text.contains("航站楼") || text.contains("起飞") || text.contains("登机") || text.contains("站"))) {
                    index.byExactName[cityName]?.let { p ->
                        hits.putIfAbsent(p.adminCode, ExtractedPlaceHit(p, label, travelDate))
                    }
                }
            }

            // Direct city/county fallback if route regex missed
            if (hits.isEmpty()) {
                for (p in index.findMentionedPlaces(text, allowProvinceFallback = false)) {
                    hits.putIfAbsent(p.adminCode, ExtractedPlaceHit(p, label, travelDate))
                }
            }
        }

        // 3. Hotel / scenic ticket SMS
        if (isHotelOrScenic && hits.isEmpty()) {
            val label = if (text.contains("景区") || text.contains("门票")) "景区门票短信" else "酒店预订短信"
            for (p in index.findMentionedPlaces(text, allowProvinceFallback = false)) {
                hits.putIfAbsent(p.adminCode, ExtractedPlaceHit(p, label, travelDate))
            }
        }

        // Drop broad province hit if we already matched a city/county inside that same province
        val resultList = hits.values.toList()
        return resultList.filter { hit ->
            if (hit.place.level != AdminLevel.PROVINCE) return@filter true
            resultList.none { other ->
                other.place.level != AdminLevel.PROVINCE && other.place.provinceCode == hit.place.adminCode
            }
        }
    }

    fun extractFromCalendar(
        title: String,
        location: String,
        eventStartMillis: Long,
        index: PlaceIndex
    ): List<ExtractedPlaceHit> {
        val locText = location.trim()
        val titleText = title.trim()
        val hits = LinkedHashMap<String, ExtractedPlaceHit>()

        if (locText.isNotEmpty()) {
            index.resolveToken(locText)?.let {
                hits[it.adminCode] = ExtractedPlaceHit(it, "系统日历", eventStartMillis)
            }
            if (hits.isEmpty()) {
                for (p in index.findMentionedPlaces(locText, allowProvinceFallback = false)) {
                    hits.putIfAbsent(p.adminCode, ExtractedPlaceHit(p, "系统日历", eventStartMillis))
                }
            }
        }

        if (hits.isEmpty() && titleText.isNotEmpty() && CALENDAR_TRAVEL_CUES.any { titleText.contains(it) }) {
            for (m in ROUTE_REGEX.findAll(titleText)) {
                listOf(m.groupValues[1], m.groupValues[2]).forEach { token ->
                    index.resolveToken(token)?.let { p ->
                        hits.putIfAbsent(p.adminCode, ExtractedPlaceHit(p, "系统日历", eventStartMillis))
                    }
                }
            }
            if (hits.isEmpty()) {
                for (p in index.findMentionedPlaces(titleText, allowProvinceFallback = false)) {
                    hits.putIfAbsent(p.adminCode, ExtractedPlaceHit(p, "系统日历", eventStartMillis))
                }
            }
        }

        return hits.values.toList()
    }

    private fun parseTravelDate(text: String, fallbackMillis: Long): Long {
        val cal = Calendar.getInstance().apply { timeInMillis = fallbackMillis }
        FULL_DATE_REGEX.find(text)?.let { m ->
            val y = m.groupValues[1].toIntOrNull()
            val mo = m.groupValues[2].toIntOrNull()
            val d = m.groupValues[3].toIntOrNull()
            if (y != null && mo != null && d != null && mo in 1..12 && d in 1..31) {
                cal.set(y, mo - 1, d, 12, 0, 0)
                return cal.timeInMillis
            }
        }
        SHORT_DATE_REGEX.find(text)?.let { m ->
            val mo = m.groupValues[1].toIntOrNull()
            val d = m.groupValues[2].toIntOrNull()
            if (mo != null && d != null && mo in 1..12 && d in 1..31) {
                cal.set(Calendar.MONTH, mo - 1)
                cal.set(Calendar.DAY_OF_MONTH, d)
                cal.set(Calendar.HOUR_OF_DAY, 12)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                return cal.timeInMillis
            }
        }
        return fallbackMillis
    }

    private fun stripAdminSuffix(name: String): String {
        for (s in ADMIN_SUFFIXES) {
            if (name.endsWith(s) && name.length > s.length + 1) {
                return name.removeSuffix(s)
            }
        }
        return name
    }
}
