package com.jermey.seal.core.ocsp

import com.jermey.seal.core.config.OcspConfiguration
import com.jermey.seal.core.model.CertStatus
import com.jermey.seal.core.model.OcspVerificationResult
import com.jermey.seal.core.parser.OcspResponseParser
import com.jermey.seal.core.x509.AiaExtensionParser
import kotlin.time.Clock

/**
 * Core OCSP verification engine.
 * Internal — used by both standalone interceptor and fallback orchestrator.
 */
internal class OcspVerifier(
    private val config: OcspConfiguration,
    private val fetcher: OcspFetcher?,
    private val cache: OcspCache?,
    private val sha1Hash: (ByteArray) -> ByteArray,
    private val clock: Clock = Clock.System,
) {
    suspend fun verify(
        leafCertDer: ByteArray,
        issuerCertDer: ByteArray,
    ): OcspVerificationResult {
        // 1. Generate cache key
        val cacheKey = generateCacheKey(leafCertDer)

        // 2. Check cache
        val cached = cache?.get(cacheKey)
        if (cached != null) {
            return processOcspResponse(cached.responseBytes)
        }

        // 3. Extract OCSP responder URL
        val responderUrl = AiaExtensionParser.extractOcspResponderUrl(leafCertDer)
            ?: return OcspVerificationResult.Error("No OCSP responder URL in certificate AIA extension")

        // 4. Build OCSP request
        val ocspRequest = try {
            OcspRequestBuilder.buildRequest(leafCertDer, issuerCertDer, sha1Hash, config.includeNonce)
        } catch (e: Exception) {
            return OcspVerificationResult.Error("Failed to build OCSP request: ${e.message}")
        }

        // 5. Fetch OCSP response
        val responseBytes = fetcher?.fetch(responderUrl, ocspRequest.requestBytes)
            ?: return OcspVerificationResult.Error("OCSP fetch failed or fetcher not available")

        // 6. Validate response
        val validationResult = OcspResponseValidator.validate(responseBytes, expectedNonce = ocspRequest.nonce)
        when (validationResult) {
            is OcspValidationResult.Revoked -> return OcspVerificationResult.Revoked(
                revocationTime = validationResult.revocationTime,
                reason = validationResult.reason,
            )
            is OcspValidationResult.Error -> return OcspVerificationResult.Error(validationResult.reason)
            is OcspValidationResult.Unknown -> return OcspVerificationResult.Valid(
                certStatus = CertStatus.UNKNOWN,
                scts = emptyList(),
                thisUpdate = 0L,
                nextUpdate = null,
            )
            is OcspValidationResult.Valid -> { /* continue */ }
        }

        // 7. Cache the valid response
        @Suppress("USELESS_CAST") // Smart-casting sealed when branches can lose the type
        val validResult = validationResult as OcspValidationResult.Valid
        cache?.put(
            cacheKey,
            CachedOcspResponse(
                responseBytes = responseBytes,
                fetchedAt = clock.now(),
            ),
        )

        // 8. Extract SCTs and return
        return processOcspResponse(responseBytes, validResult)
    }

    private fun processOcspResponse(
        responseBytes: ByteArray,
        validResult: OcspValidationResult.Valid? = null,
    ): OcspVerificationResult {
        val scts = if (config.extractScts) {
            try {
                OcspResponseParser.extractScts(responseBytes)
            } catch (_: Exception) {
                emptyList()
            }
        } else {
            emptyList()
        }

        // If processing a cached response, we need to validate it first
        if (validResult == null) {
            val validation = OcspResponseValidator.validate(responseBytes)
            return when (validation) {
                is OcspValidationResult.Valid -> OcspVerificationResult.Valid(
                    certStatus = CertStatus.GOOD,
                    scts = scts,
                    thisUpdate = validation.thisUpdate,
                    nextUpdate = validation.nextUpdate,
                )
                is OcspValidationResult.Revoked -> OcspVerificationResult.Revoked(
                    revocationTime = validation.revocationTime,
                    reason = validation.reason,
                )
                is OcspValidationResult.Unknown -> OcspVerificationResult.Valid(
                    certStatus = CertStatus.UNKNOWN,
                    scts = emptyList(),
                    thisUpdate = 0L,
                    nextUpdate = null,
                )
                is OcspValidationResult.Error -> OcspVerificationResult.Error(validation.reason)
            }
        }

        return OcspVerificationResult.Valid(
            certStatus = CertStatus.GOOD,
            scts = scts,
            thisUpdate = validResult.thisUpdate,
            nextUpdate = validResult.nextUpdate,
        )
    }

    private fun generateCacheKey(certDer: ByteArray): OcspCacheKey {
        val hash = sha1Hash(certDer)
        val hex = hash.joinToString("") { byte ->
            val i = byte.toInt() and 0xFF
            val hi = i shr 4
            val lo = i and 0x0F
            "${hi.digitToChar(16)}${lo.digitToChar(16)}"
        }
        return OcspCacheKey(hex)
    }
}
