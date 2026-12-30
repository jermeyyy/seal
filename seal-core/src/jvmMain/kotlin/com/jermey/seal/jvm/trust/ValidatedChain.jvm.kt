package com.jermey.seal.jvm.trust

import java.security.cert.X509Certificate
import javax.net.ssl.X509TrustManager

/** Java's trust managers don't reveal the chain that they accepted. */
internal actual fun platformValidatedChain(
    trustManager: X509TrustManager,
    sent: List<X509Certificate>,
    host: String,
): List<X509Certificate>? = null
