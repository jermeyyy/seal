package com.jermey.seal.core.x509

import com.jermey.seal.core.asn1.Asn1Parser
import com.jermey.seal.core.asn1.Asn1Tag
import com.jermey.seal.core.asn1.Oid

/**
 * Parses the Authority Information Access (AIA) extension from an X.509 certificate
 * to extract OCSP responder URLs.
 */
internal object AiaExtensionParser {
    /** OID for the AIA extension: 1.3.6.1.5.5.7.1.1 */
    val AIA_OID: Oid = Oid.fromDotNotation("1.3.6.1.5.5.7.1.1")

    /** OID for OCSP access method: 1.3.6.1.5.5.7.48.1 */
    val OCSP_METHOD_OID: Oid = Oid.fromDotNotation("1.3.6.1.5.5.7.48.1")

    /**
     * Extract the OCSP responder URL from a DER-encoded leaf certificate.
     * Returns null if no AIA extension or no OCSP responder is found.
     */
    fun extractOcspResponderUrl(leafCertDer: ByteArray): String? {
        return try {
            val parsed = CertificateParser.parseCertificate(leafCertDer)

            // Find AIA extension
            val aiaExtension = parsed.extensions.find { it.oid == AIA_OID } ?: return null

            // Parse AIA extension value
            // The value is an OCTET STRING containing AuthorityInfoAccessSyntax
            val aiaSequence = Asn1Parser.parse(aiaExtension.value)

            // AuthorityInfoAccessSyntax ::= SEQUENCE SIZE (1..MAX) OF AccessDescription
            for (accessDesc in aiaSequence.children) {
                if (accessDesc.tag != Asn1Tag.SEQUENCE) continue

                // AccessDescription ::= SEQUENCE {
                //     accessMethod    OBJECT IDENTIFIER,
                //     accessLocation  GeneralName
                // }
                val methodOidElement = accessDesc.findChild(Asn1Tag.OID) ?: continue
                val methodOid = Oid.fromDer(methodOidElement.rawValue)

                if (methodOid == OCSP_METHOD_OID) {
                    // accessLocation is a GeneralName.
                    // For URL, it's [6] = uniformResourceIdentifier (IA5String)
                    val uriElement = accessDesc.findChild(Asn1Tag.contextSpecific(6)) ?: continue
                    return uriElement.rawValue.decodeToString()
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }
}
