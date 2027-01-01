package com.henriquesebastiao.downtify.feature.social

import com.henriquesebastiao.downtify.core.network.NetworkJson
import com.henriquesebastiao.downtify.core.network.dto.ServerInfoDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SocialAccessTest {
    @Test
    fun distinguishDisabledFromUnknownSupport() {
        fun support(json: String) = NetworkJson.decodeFromString<ServerInfoDto>(json).capabilities.social
        assertEquals(null, support("{}"))
        assertEquals(true, support("""{"capabilities":{"social":true}}"""))
        assertEquals(false, support("""{"capabilities":{"social":false}}"""))
        assertTrue(socialAccessMessage(403, false, "Friends").contains("disabled"))
    }

    @Test
    fun httpErrorsAreNotVersionChecks() {
        for (code in listOf(400, 403, 404, 405)) {
            for (support in listOf(true, false, null)) {
                val result = socialAccessMessage(code, support, "Profiles")
                assertFalse(result.contains("update", ignoreCase = true))
                if (support != false) assertTrue(result.contains(code.toString()))
            }
        }
    }
}
