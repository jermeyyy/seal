package com.jermey.seal.core.ocsp

import com.jermey.seal.core.asn1.Asn1Element
import com.jermey.seal.core.asn1.Asn1Parser
import com.jermey.seal.core.asn1.Asn1Tag
import com.jermey.seal.core.asn1.Oid
import com.jermey.seal.core.model.RevocationReason
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

/**
 * Result of validating an OCSP response.
 */
internal sealed class OcspValidationResult {
    /** Response is valid and cert status is "good". */
    data class Valid(
        val responseBytes: ByteArray,
        val thisUpdate: Long,
        val nextUpdate: Long?,
    ) : OcspValidationResult() {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Valid) return false
            return responseBytes.contentEquals(other.responseBytes) &&
                thisUpdate == other.thisUpdate &&
                nextUpdate == other.nextUpdate
        }

        override fun hashCode(): Int = responseBytes.contentHashCode()
    }

    /** Response indicates the certificate is revoked. */
    data class Revoked(
        val revocationTime: Long,
        val reason: RevocationReason?,
    ) : OcspValidationResult()

    /** Certificate status is "unknown". */
    data object Unknown : OcspValidationResult()

    /** Response is malformed or has an error status. */
    data class Error(val reason: String) : OcspValidationResult()
}

/**
 * Validates OCSP response status and certificate status per RFC 6960.
 */
internal object OcspResponseValidator {
    /** OCSP nonce extension OID: 1.3.6.1.5.5.7.48.1.2 */
    private val NONCE_OID = Oid.fromDotNotation("1.3.6.1.5.5.7.48.1.2")

    fun validate(responseBytes: ByteArray, expectedNonce: ByteArray? = null): OcspValidationResult {
        return try {
            // 1. Parse outer OCSPResponse
            val ocspResponse = Asn1Parser.parse(responseBytes)

            // 2. Check responseStatus (ENUMERATED, first child)
            val responseStatusElement = ocspResponse.childAt(0)
                ?: return OcspValidationResult.Error("Missing response status")

            // responseStatus is an ENUMERATED
            val statusValue = if (responseStatusElement.rawValue.isNotEmpty()) {
                responseStatusElement.rawValue[0].toInt() and 0xFF
            } else {
                return OcspValidationResult.Error("Empty response status")
            }

            if (statusValue != 0) {
                val statusName = when (statusValue) {
                    1 -> "malformedRequest"
                    2 -> "internalError"
                    3 -> "tryLater"
                    5 -> "sigRequired"
                    6 -> "unauthorized"
                    else -> "unknown($statusValue)"
                }
                return OcspValidationResult.Error("OCSP response status: $statusName")
            }

            // 3. Extract responseBytes [0] EXPLICIT
            val responseBytesWrapper =
                ocspResponse.findChild(Asn1Tag.contextSpecific(0, constructed = true))
                    ?: return OcspValidationResult.Error("Missing response bytes")

            val responseBytesSeq = responseBytesWrapper.findChild(Asn1Tag.SEQUENCE)
                ?: return OcspValidationResult.Error("Invalid response bytes structure")

            // responseBytes contains: responseType (OID) + response (OCTET STRING)
            val responseOctetString = responseBytesSeq.childAt(1)
                ?: return OcspValidationResult.Error("Missing BasicOCSPResponse")

            // 4. Parse BasicOCSPResponse
            val basicOcspResponse = Asn1Parser.parse(responseOctetString.rawValue)

            // 5. Get tbsResponseData (first child of BasicOCSPResponse)
            val tbsResponseData = basicOcspResponse.childAt(0)
                ?: return OcspValidationResult.Error("Missing tbsResponseData")

            // 6. Optional nonce validation from response extensions
            if (expectedNonce != null) {
                validateNonce(tbsResponseData, expectedNonce)
                // Nonce validation is lenient — we don't fail on mismatch
            }

            // 7. Find responses SEQUENCE (contains SingleResponse entries)
            val responsesSeq = findResponsesSequence(tbsResponseData)
                ?: return OcspValidationResult.Error("Missing responses in tbsResponseData")

            // 8. Get first SingleResponse
            val singleResponse = responsesSeq.children.firstOrNull { it.tag == Asn1Tag.SEQUENCE }
                ?: return OcspValidationResult.Error("No SingleResponse found")

            // SingleResponse ::= SEQUENCE {
            //     certID       CertID,            -- [0] SEQUENCE
            //     certStatus   CertStatus,        -- [1] CHOICE: [0]=good, [1]=revoked, [2]=unknown
            //     thisUpdate   GeneralizedTime,   -- [2]
            //     nextUpdate   [0] EXPLICIT GeneralizedTime OPTIONAL
            // }

            // Find certStatus (after CertID SEQUENCE)
            val certStatusElement = singleResponse.childAt(1)
                ?: return OcspValidationResult.Error("Missing certStatus")

            // Parse thisUpdate (index 2)
            val thisUpdateElement = singleResponse.childAt(2)
            val thisUpdate = if (thisUpdateElement != null) {
                parseGeneralizedTime(thisUpdateElement.rawValue)
            } else {
                0L
            }

            // Parse nextUpdate [0] EXPLICIT (optional, index 3)
            val nextUpdateWrapper =
                singleResponse.findChild(Asn1Tag.contextSpecific(0, constructed = true))
            val nextUpdate = if (nextUpdateWrapper != null && nextUpdateWrapper.children.isNotEmpty()) {
                parseGeneralizedTime(nextUpdateWrapper.childAt(0)?.rawValue ?: byteArrayOf())
            } else {
                null
            }

            // Check certStatus tag
            when {
                // Good [0] IMPLICIT NULL
                certStatusElement.tag == Asn1Tag.contextSpecific(0) -> {
                    OcspValidationResult.Valid(
                        responseBytes = responseBytes,
                        thisUpdate = thisUpdate,
                        nextUpdate = nextUpdate,
                    )
                }
                // Revoked [1] IMPLICIT RevokedInfo
                certStatusElement.tag == Asn1Tag.contextSpecific(1, constructed = true) -> {
                    // RevokedInfo ::= SEQUENCE {
                    //     revocationTime GeneralizedTime,
                    //     revocationReason [0] EXPLICIT CRLReason OPTIONAL
                    // }
                    val revocationTimeElement = certStatusElement.childAt(0)
                    val revocationTime = if (revocationTimeElement != null) {
                        parseGeneralizedTime(revocationTimeElement.rawValue)
                    } else {
                        0L
                    }

                    val reasonWrapper =
                        certStatusElement.findChild(Asn1Tag.contextSpecific(0, constructed = true))
                    val reason = if (reasonWrapper != null && reasonWrapper.children.isNotEmpty()) {
                        val reasonValue =
                            reasonWrapper.childAt(0)?.rawValue?.firstOrNull()?.toInt()?.and(0xFF)
                        reasonValue?.let { mapRevocationReason(it) }
                    } else {
                        null
                    }

                    OcspValidationResult.Revoked(
                        revocationTime = revocationTime,
                        reason = reason,
                    )
                }
                // Unknown [2] IMPLICIT NULL
                certStatusElement.tag == Asn1Tag.contextSpecific(2) -> {
                    OcspValidationResult.Unknown
                }
                else -> {
                    OcspValidationResult.Error("Unknown certStatus tag: ${certStatusElement.tag}")
                }
            }
        } catch (e: Exception) {
            OcspValidationResult.Error("Failed to parse OCSP response: ${e.message}")
        }
    }

    private fun findResponsesSequence(tbsResponseData: Asn1Element): Asn1Element? {
        // tbsResponseData fields:
        // [0] version (optional, context-specific [0])
        // responderID (CHOICE)
        // producedAt (GeneralizedTime)
        // responses (SEQUENCE OF SingleResponse)
        // [1] responseExtensions (optional, context-specific [1])
        for (child in tbsResponseData.children) {
            if (child.tag == Asn1Tag.SEQUENCE && child.children.isNotEmpty() &&
                child.children.all { it.tag == Asn1Tag.SEQUENCE }
            ) {
                return child
            }
        }
        return null
    }

    private fun validateNonce(tbsResponseData: Asn1Element, expectedNonce: ByteArray) {
        // Look for nonce in response extensions [1]
        val extensionsWrapper =
            tbsResponseData.findChild(Asn1Tag.contextSpecific(1, constructed = true))
                ?: return // Nonce absent from response -> OK (many responders ignore nonces)

        val extensionsSeq = extensionsWrapper.findChild(Asn1Tag.SEQUENCE) ?: return

        for (ext in extensionsSeq.children) {
            if (ext.tag != Asn1Tag.SEQUENCE) continue
            val oidElement = ext.findChild(Asn1Tag.OID) ?: continue
            val oid = Oid.fromDer(oidElement.rawValue)
            if (oid == NONCE_OID) {
                val nonceOctetString = ext.findChild(Asn1Tag.OCTET_STRING) ?: return
                // The nonce value may be doubly wrapped in OCTET STRING
                val nonceValue = try {
                    val inner = Asn1Parser.parse(nonceOctetString.rawValue)
                    if (inner.tag == Asn1Tag.OCTET_STRING) inner.rawValue else nonceOctetString.rawValue
                } catch (_: Exception) {
                    nonceOctetString.rawValue
                }
                if (!nonceValue.contentEquals(expectedNonce)) {
                    // Log warning but do NOT fail — lenient validation
                    println(
                        "SealCT: OCSP nonce mismatch (expected ${expectedNonce.size} bytes, " +
                            "got ${nonceValue.size} bytes)",
                    )
                }
                return
            }
        }
        // Nonce extension not found in response -> OK
    }

    private fun parseGeneralizedTime(bytes: ByteArray): Long {
        return try {
            val timeStr = bytes.decodeToString().trimEnd('Z')
            if (timeStr.length < 14) return 0L
            val year = timeStr.substring(0, 4).toInt()
            val month = timeStr.substring(4, 6).toInt()
            val day = timeStr.substring(6, 8).toInt()
            val hour = timeStr.substring(8, 10).toInt()
            val minute = timeStr.substring(10, 12).toInt()
            val second = timeStr.substring(12, 14).toInt()
            LocalDateTime(year, month, day, hour, minute, second)
                .toInstant(TimeZone.UTC)
                .toEpochMilliseconds()
        } catch (_: Exception) {
            0L
        }
    }

    private fun mapRevocationReason(value: Int): RevocationReason? {
        return when (value) {
            0 -> RevocationReason.UNSPECIFIED
            1 -> RevocationReason.KEY_COMPROMISE
            2 -> RevocationReason.CA_COMPROMISE
            3 -> RevocationReason.AFFILIATION_CHANGED
            4 -> RevocationReason.SUPERSEDED
            5 -> RevocationReason.CESSATION_OF_OPERATION
            6 -> RevocationReason.CERTIFICATE_HOLD
            8 -> RevocationReason.REMOVE_FROM_CRL
            9 -> RevocationReason.PRIVILEGE_WITHDRAWN
            10 -> RevocationReason.AA_COMPROMISE
            else -> null
        }
    }
}
