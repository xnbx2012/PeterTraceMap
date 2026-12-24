package com.example.tracemap.domain.model

/**
 * 行政区划编码（统一规范化为 9 位标准格式: 156 + 2位省 + 2位市 + 2位县）
 * 兼容历史 12 位编码（如 156440106000 -> 156440106）和 6 位国内编码（如 450321 -> 156450321）。
 */
data class AdminCode(
    val countryCode: String = "156",
    val provinceCode: String,
    val cityCode: String = "00",
    val countyCode: String = "00"
) {
    /**
     * 标准 9 位编码: 156450321
     */
    val fullCode: String
        get() = "${countryCode}${provinceCode.padStart(2, '0').take(2)}${cityCode.padStart(2, '0').take(2)}${countyCode.padStart(2, '0').take(2)}"

    val provinceFullCode: String
        get() = "${countryCode}${provinceCode.padStart(2, '0').take(2)}0000"

    val cityFullCode: String
        get() = "${countryCode}${provinceCode.padStart(2, '0').take(2)}${cityCode.padStart(2, '0').take(2)}00"

    fun parentCode(): AdminCode? = when {
        countyCode != "00" -> copy(countyCode = "00")
        cityCode != "00" -> copy(cityCode = "00", countyCode = "00")
        else -> null
    }

    fun getLevel(): AdminLevel = when {
        cityCode == "00" && countyCode == "00" -> AdminLevel.PROVINCE
        countyCode == "00" -> AdminLevel.CITY
        else -> AdminLevel.COUNTY
    }

    companion object {
        fun normalizeCode(raw: String): String {
            val digits = raw.trim().replace("\"", "").filter { it.isDigit() }
            if (digits.isEmpty()) return ""
            return when {
                digits.startsWith("156") && digits.length >= 9 -> digits.substring(0, 9)
                digits.startsWith("156") && digits.length == 6 -> digits + "000"
                digits.startsWith("156") -> digits.padEnd(9, '0').take(9)
                digits.length == 6 -> "156$digits"
                digits.length >= 9 -> digits.substring(0, 9)
                else -> "156${digits.padEnd(6, '0').take(6)}"
            }
        }

        fun fromString(code: String): AdminCode {
            val norm = normalizeCode(code)
            require(norm.length == 9) { "Admin code cannot be normalized: $code" }
            return AdminCode(
                countryCode = norm.substring(0, 3),
                provinceCode = norm.substring(3, 5),
                cityCode = norm.substring(5, 7),
                countyCode = norm.substring(7, 9)
            )
        }
    }
}
