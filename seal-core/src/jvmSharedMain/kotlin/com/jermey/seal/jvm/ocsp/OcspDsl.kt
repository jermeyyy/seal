package com.jermey.seal.jvm.ocsp

import com.jermey.seal.core.config.OcspConfigurationBuilder
import okhttp3.Interceptor
import okhttp3.OkHttpClient

/**
 * Create a standalone OCSP interceptor with DSL configuration.
 */
public fun ocspInterceptor(
    block: OcspConfigurationBuilder.() -> Unit,
): Interceptor {
    val config = OcspConfigurationBuilder().apply {
        enabled = true
        block()
    }.build()
    return OcspInterceptor(config)
}

/**
 * Install standalone OCSP verification on this OkHttpClient.Builder.
 */
public fun OkHttpClient.Builder.installOcsp(
    block: OcspConfigurationBuilder.() -> Unit,
): OkHttpClient.Builder = addNetworkInterceptor(ocspInterceptor(block))
