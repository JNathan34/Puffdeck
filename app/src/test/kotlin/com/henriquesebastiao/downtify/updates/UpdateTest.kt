package com.henriquesebastiao.downtify.updates

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UpdateTest {
    private val asset = JSONObject()
        .put("name", "Simply-Sound-10.apk")
        .put("browser_download_url", "https://github.com/JNathan34/Simply-Sound/releases/download/v0.5.1/Simply-Sound-10.apk")
        .put("size", 42000000)
        .put("digest", "sha256:" + "a".repeat(64))
    private val data = JSONObject()
        .put("tag_name", "v0.5.1")
        .put("draft", false)
        .put("prerelease", false)
        .put("assets", JSONArray().put(asset).put(JSONObject().put("name", "Simply-Sound-10.apk.sha256")))

    @Test
    fun acceptsOnlyUpgrades() {
        assertEquals(10, parseRelease(data, 9)?.code)
        assertNull(parseRelease(data, 10))
        assertNull(parseRelease(data, 11))
    }

    @Test
    fun ignoresUnpublishedAndPreviewReleases() {
        assertNull(parseRelease(data.put("draft", true), 9))
        assertNull(parseRelease(data.put("draft", false).put("prerelease", true), 9))
    }

    @Test
    fun rejectsOtherRepositories() {
        asset.put("browser_download_url", "https://github.com/other/Simply-Sound/releases/download/v0.5.1/Simply-Sound-10.apk")
        assertThrows(IllegalArgumentException::class.java) { parseRelease(data, 9) }
    }

    @Test
    fun requiresDigestAndBoundedSize() {
        asset.put("size", 500000000)
        assertThrows(IllegalArgumentException::class.java) { parseRelease(data, 9) }
        asset.put("size", 1234).put("digest", "sha256:bad")
        assertThrows(IllegalArgumentException::class.java) { parseRelease(data, 9) }
    }
}
