package com.jermey.seal.core.ocsp

import com.jermey.seal.core.config.OcspConfiguration
import com.jermey.seal.core.config.OcspFallbackConfiguration
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertTrue

class OcspFallbackOrchestratorTest {

    private val dummyCert = byteArrayOf(0x30, 0x00)

    /** Create a real OcspVerifier — won't be called in disabled/null-issuer tests. */
    private fun createVerifier(): OcspVerifier = OcspVerifier(
        config = OcspConfiguration(enabled = true),
        fetcher = null,
        cache = null,
        sha1Hash = { ByteArray(20) },
    )

    // ── Tests ──────────────────────────────────────────────────────

    @Test
    fun disabledConfigReturnsDisabled() {
        runTest {
            val config = OcspFallbackConfiguration(enabled = false)
            val orchestrator = OcspFallbackOrchestrator(config, createVerifier())

            val result = orchestrator.attemptFallback(dummyCert, dummyCert)
            assertIs<OcspFallbackOrchestrator.FallbackResult.Disabled>(result)
        }
    }

    @Test
    fun nullIssuerReturnsFailed() {
        runTest {
            val config = OcspFallbackConfiguration(enabled = true)
            val orchestrator = OcspFallbackOrchestrator(config, createVerifier())

            val result = orchestrator.attemptFallback(dummyCert, issuerCertDer = null)
            assertIs<OcspFallbackOrchestrator.FallbackResult.Failed>(result)
            assertTrue(result.reason.contains("issuer"))
        }
    }

    @Test
    fun enabledWithNoFetcherReturnsFailed() {
        runTest {
            // OcspVerifier with null fetcher will return Error (no AIA or fetch fails)
            // which maps to FallbackResult.Failed
            val config = OcspFallbackConfiguration(enabled = true)
            val orchestrator = OcspFallbackOrchestrator(config, createVerifier())

            // Using dummy cert without AIA extension — verifier returns Error
            val result = orchestrator.attemptFallback(dummyCert, dummyCert)
            assertIs<OcspFallbackOrchestrator.FallbackResult.Failed>(result)
        }
    }
}
