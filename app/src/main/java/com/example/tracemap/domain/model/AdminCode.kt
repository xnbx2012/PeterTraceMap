package com.example.tracemap.domain.model

/**
 * 行政区划编码
 * 格式: 156 + 省级(2位) + 市级(2位) + 县级(2位) + 填充(3位) = 15位
 * 但数据库和GeoJSON中使用12位格式: 156 + 省级(2位) + 市级(2位) + 县级(2位) + 填充(3位)
 */
data class AdminCode(
    val countryCode: String = "156",
    val provinceCode: String,
    val cityCode: String = "00",
    val countyCode: String = "00"
) {
    /**
     * 完整的12位编码，与数据库和GeoJSON中的格式一致
     * 格式: 156 + 省级(2位) + 市级(2位) + 县级(2位) + 填充(3位0)
     * 例如: 156440106000 (广东省广州市天河区)
     */
    val fullCode: String
        get() = String.format("%s%02d%02d%02d000", countryCode, provinceCode.toInt(), cityCode.toInt(), countyCode.toInt())

    /**
     * 省级完整编码 (12位)
     * 例如: 156440000000 (广东省)
     */
    val provinceFullCode: String
        get() = String.format("%s%02d00000000", countryCode, provinceCode.toInt())

    /**
     * 市级完整编码 (12位)
     * 例如: 156440100000 (广州市)
     */
    val cityFullCode: String
        get() = String.format("%s%02d%02d00000", countryCode, provinceCode.toInt(), cityCode.toInt())

    /**
     * 获取父级编码
     */
    fun parentCode(): AdminCode? = when {
        countyCode != "00" -> copy(cityCode = cityCode, countyCode = "00")
        cityCode != "00" -> copy(cityCode = "00", countyCode = "00")
        else -> null
    }

    /**
     * 获取行政级别
     */
    fun getLevel(): AdminLevel = when {
        cityCode == "00" && countyCode == "00" -> AdminLevel.PROVINCE
        countyCode == "00" -> AdminLevel.CITY
        else -> AdminLevel.COUNTY
    }

    companion object {
        fun fromString(code: String): AdminCode {
            require(code.length >= 9) { "Admin code must be at least 9 characters" }
            // 支持12位和9位格式
            return if (code.length >= 12) {
                // 12位格式: 156440106000
                AdminCode(
                    countryCode = code.substring(0, 3),
                    provinceCode = code.substring(3, 5),
                    cityCode = code.substring(5, 7),
                    countyCode = code.substring(7, 9)
                )
            } else {
                // 9位格式: 156440106
                AdminCode(
                    countryCode = code.substring(0, 3),
                    provinceCode = code.substring(3, 5),
                    cityCode = code.substring(5, 7),
                    countyCode = code.substring(7, 9)
                )
            }
        }
    }
}
