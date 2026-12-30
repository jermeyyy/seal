package com.jermey.seal.core.pinning

import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PinningConfigurationTest {
    private val key = Base64.encode(SIGNING_KEY)

    private fun PinningConfigurationBuilder.valid() {
        +HOST
        signingKey = key
        pinServer = "https://pins.example.com/pins.json"
    }

    @Test
    fun blocksByDefault() {
        val config = pinningConfiguration { valid() }
        assertFalse(config.reportOnly)
        assertFalse(config.allowWithoutPins)
        assertTrue(config.hostMatcher.matches(HOST))
        assertFalse(config.hostMatcher.matches("other.example.com"))
    }

    @Test
    fun requiresAtLeastOneHost() {
        assertFailsWith<IllegalArgumentException> {
            pinningConfiguration {
                -"internal.example.com"
                signingKey = key
                pinServer = "https://pins.example.com/pins.json"
            }
        }
    }

    @Test
    fun requiresSigningKey() {
        assertFailsWith<IllegalArgumentException> { pinningConfiguration { valid(); signingKey = null } }
    }

    @Test
    fun rejectsUnusableSigningKeys() {
        listOf("garbage!", Base64.encode(byteArrayOf(1, 2, 3))).forEach { bad ->
            assertFailsWith<IllegalArgumentException>(bad) { pinningConfiguration { valid(); signingKey = bad } }
            assertFailsWith<IllegalArgumentException>(bad) { pinningConfiguration { valid(); backupSigningKey = bad } }
        }
    }

    @Test
    fun acceptsPemKey() {
        pinningConfiguration {
            valid()
            signingKey = "-----BEGIN PUBLIC KEY-----\n${key.chunked(20).joinToString("\n")}\n-----END PUBLIC KEY-----\n"
        }
    }

    @Test
    fun requiresExactlyOneDownloadSource() {
        assertFailsWith<IllegalArgumentException> { pinningConfiguration { valid(); pinServer = null } }
        assertFailsWith<IllegalArgumentException> {
            pinningConfiguration { valid(); downloadPins { signed(pinFilePayload()) } }
        }
    }

    @Test
    fun rejectsPinServerWithoutHttps() {
        assertFailsWith<IllegalArgumentException> {
            pinningConfiguration { valid(); pinServer = "http://pins.example.com/pins.json" }
        }
    }
}
