package com.example.tracemap

import com.example.tracemap.data.model.AppVersion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppVersionTest {

    @Test
    fun sameVersion_withAndWithoutVPrefix_isNotNewer() {
        val current = AppVersion(versionCode = 2, versionName = "1.1")
        val latest = AppVersion.fromTag("v1.1")!!
        assertFalse(latest.isNewerThan(current))
    }

    @Test
    fun sameVersion_patchZero_isNotNewer() {
        val current = AppVersion(versionCode = 2, versionName = "1.1")
        val latest = AppVersion.fromTag("v1.1.0")!!
        assertFalse(latest.isNewerThan(current))
    }

    @Test
    fun higherPatch_isNewer() {
        val current = AppVersion(versionCode = 2, versionName = "1.1")
        val latest = AppVersion.fromTag("v1.1.1")!!
        assertTrue(latest.isNewerThan(current))
    }

    @Test
    fun higherMinor_isNewer() {
        val current = AppVersion(versionCode = 2, versionName = "1.1")
        val latest = AppVersion.fromTag("v1.2")!!
        assertTrue(latest.isNewerThan(current))
    }

    @Test
    fun lowerVersion_isNotNewer() {
        val current = AppVersion(versionCode = 5, versionName = "2.0")
        val latest = AppVersion.fromTag("v1.9.9")!!
        assertFalse(latest.isNewerThan(current))
    }

    @Test
    fun parseSemVer_handlesCommonFormats() {
        val sem = AppVersion.parseSemVer("V1.12.3-beta")!!
        assertEquals(1, sem.major)
        assertEquals(12, sem.minor)
        assertEquals(3, sem.patch)
    }
}
