package com.jermey.seal.jvm.trust

import com.jermey.seal.core.config.CTConfiguration
import com.jermey.seal.core.config.CTConfigurationBuilder
import com.jermey.seal.core.config.ctConfiguration
import java.security.KeyStore
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/** Creates [CTTrustManager]s on top of the system's default trust manager. */
public object CTTrustManagerFactory {
    /** Creates a trust manager with the DSL builder. */
    public fun create(block: CTConfigurationBuilder.() -> Unit = {}): CTTrustManager {
        val config = ctConfiguration(block)
        return create(config)
    }

    /** Creates a trust manager from an existing [configuration]. */
    public fun create(configuration: CTConfiguration): CTTrustManager {
        val systemTrustManager = getSystemTrustManager()
        return CTTrustManager(systemTrustManager, configuration)
    }

    private fun getSystemTrustManager(): X509TrustManager {
        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        factory.init(null as KeyStore?)
        return factory.trustManagers
            .filterIsInstance<X509TrustManager>()
            .first()
    }
}
