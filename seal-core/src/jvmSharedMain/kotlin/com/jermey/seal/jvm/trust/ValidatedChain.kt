package com.jermey.seal.jvm.trust

import java.security.GeneralSecurityException
import java.security.cert.CertPathBuilder
import java.security.cert.CertStore
import java.security.cert.CollectionCertStoreParameters
import java.security.cert.PKIXBuilderParameters
import java.security.cert.PKIXCertPathBuilderResult
import java.security.cert.TrustAnchor
import java.security.cert.X509CertSelector
import java.security.cert.X509Certificate
import javax.net.ssl.X509TrustManager

/**
 * Returns the chain from the server's certificate to a root that [trustManager] trusts, or an empty list.
 *
 * Servers can [send][sent] extra certificates that have nothing to do with their own. Those are left out.
 */
internal fun validatedChain(
    trustManager: X509TrustManager?,
    sent: List<X509Certificate>,
    host: String,
): List<X509Certificate> {
    if (trustManager == null || sent.isEmpty()) return emptyList()
    return platformValidatedChain(trustManager, sent, host) ?: buildChain(trustManager, sent)
}

/** Asks the platform for the chain. Returns `null` if it can't tell, and an empty list if there is no valid chain. */
internal expect fun platformValidatedChain(
    trustManager: X509TrustManager,
    sent: List<X509Certificate>,
    host: String,
): List<X509Certificate>?

private fun buildChain(trustManager: X509TrustManager, sent: List<X509Certificate>): List<X509Certificate> = try {
    val anchors = trustManager.acceptedIssuers.map { TrustAnchor(it, null) }.toSet()
    val parameters = PKIXBuilderParameters(anchors, X509CertSelector().apply { certificate = sent.first() }).apply {
        addCertStore(CertStore.getInstance("Collection", CollectionCertStoreParameters(sent)))
        // The trust manager has already applied the app's or system's revocation rules.
        isRevocationEnabled = false
    }
    val result = CertPathBuilder.getInstance("PKIX").build(parameters) as PKIXCertPathBuilderResult
    val path = result.certPath.certificates.filterIsInstance<X509Certificate>()
    (path + result.trustAnchor.trustedCert).distinct()
} catch (_: GeneralSecurityException) {
    emptyList()
}
