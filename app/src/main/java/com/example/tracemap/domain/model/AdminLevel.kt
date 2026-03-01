package com.example.tracemap.domain.model

enum class AdminLevel {
    PROVINCE,
    CITY,
    COUNTY;

    val displayName: String
        get() = when (this) {
            PROVINCE -> "省级"
            CITY -> "市级"
            COUNTY -> "县级"
        }

    val nextLevel: AdminLevel?
        get() = when (this) {
            PROVINCE -> CITY
            CITY -> COUNTY
            COUNTY -> null
        }

    val previousLevel: AdminLevel?
        get() = when (this) {
            CITY -> PROVINCE
            COUNTY -> CITY
            PROVINCE -> null
        }
}
