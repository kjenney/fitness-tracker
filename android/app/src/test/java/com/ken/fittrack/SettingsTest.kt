package com.ken.fittrack

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Test

class SettingsTest {

    @Test
    fun emptyInputFallsBackToDefault() {
        assertEquals(Net.DEFAULT_BASE_URL, Settings.normalizeBaseUrl("   "))
    }

    @Test
    fun addsTrailingSlash() {
        assertEquals(
            "http://example.com:8000/",
            Settings.normalizeBaseUrl("http://example.com:8000")
        )
    }

    @Test
    fun addsHttpSchemeWhenMissing() {
        assertEquals(
            "http://192.168.0.100:8000/",
            Settings.normalizeBaseUrl("192.168.0.100:8000")
        )
    }

    @Test
    fun keepsExistingSchemeAndTrimsWhitespace() {
        assertEquals(
            "https://my.host.ts.net:8080/",
            Settings.normalizeBaseUrl("  https://my.host.ts.net:8080  ")
        )
    }

    @Test
    fun defaultUrlIsAlreadyNormalized() {
        assertEquals(Net.DEFAULT_BASE_URL, Settings.normalizeBaseUrl(Net.DEFAULT_BASE_URL))
    }

    @Test
    fun setBaseUrlUpdatesAndRebuildsApi() {
        val before = Net.api
        Net.setBaseUrl("http://10.0.2.2:8000")
        assertEquals("http://10.0.2.2:8000/", Net.baseUrl)
        assertNotSame(before, Net.api)
        Net.setBaseUrl(Net.DEFAULT_BASE_URL) // restore for other tests
    }
}