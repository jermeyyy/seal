package com.jermey.seal.jvm.trust

import android.net.http.X509TrustManagerExtensions
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.X509TrustManager

internal actual fun platformValidatedChain(
    trustManager: X509TrustManager,
    sent: List<X509Certificate>,
    host: String,
): List<X509Certificate>? {
    val extensions = try {
        X509TrustManagerExtensions(trustManager)
    } catch (_: IllegalArgumentException) {
        return null // An app's own trust manager that lacks Android's extra method.
    }
    return try {
        extensions.checkServerTrusted(sent.toTypedArray(), "RSA", host)
    } catch (_: CertificateException) {
        emptyList()
    }
}
