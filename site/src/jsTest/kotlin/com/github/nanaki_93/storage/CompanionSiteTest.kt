package com.github.nanaki_93.storage

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.assertFalse

class CompanionSiteTest {
    @Test fun onlyDedicatedHostingOriginsAreAccepted() {
        assertEquals("https://study-123.web.app/", companionOrigin(" https://study-123.web.app "))
        for (text in listOf("https://hiragame-f25ba.web.app/", "http://study.web.app", "https://study.web.app:8443",
            "https://user@study.web.app", "https://study.web.app/login", "https://study.web.app/?code=abc",
            "https://study.web.app/#token", "https://study.web.app.evil.test", "https://a.b.web.app", "javascript:alert(1)"))
            assertNull(companionOrigin(text))
    }

    @Test fun linkIsRemovableAndIndependentOfSavedProgress() {
        val data = mutableMapOf("hiragame:state" to "unchanged")
        val store = CompanionSite(object : BrowserStoragePlatform {
            override fun acquire() = object : BrowserStorageArea {
                override val identity = data
                override fun getItem(key: String) = data[key]
                override fun setItem(key: String, value: String) { data[key] = value }
            }
            override fun listen(onChange: (BrowserStorageChange) -> Unit) = StoreSubscription {}
        })
        assertTrue(store.save("https://study-123.web.app"))
        assertFalse(store.save("https://study-123.web.app/#token"))
        assertEquals("https://study-123.web.app/", store.read())
        assertTrue(store.save(null))
        assertNull(store.read())
        assertEquals("unchanged", data["hiragame:state"])
    }
}
