package com.jermey.seal.jvm.ocsp

import com.jermey.seal.core.ocsp.OcspFetcher
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * OkHttp-based OCSP fetcher. Uses HTTP POST with content type
 * `application/ocsp-request` per RFC 6960 §A.1.
 *
 * IMPORTANT: Uses a SEPARATE OkHttpClient instance to avoid infinite loops
 * if the app's OkHttp client has CT interceptors attached.
 */
internal class OkHttpOcspFetcher(
    connectTimeout: Duration,
    readTimeout: Duration,
) : OcspFetcher {
    private val client = OkHttpClient.Builder()
        .connectTimeout(connectTimeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)
        .readTimeout(readTimeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)
        .followRedirects(true)
        .build()

    override suspend fun fetch(responderUrl: String, requestBytes: ByteArray): ByteArray? {
        return withContext(Dispatchers.IO) {
            try {
                val mediaType = "application/ocsp-request".toMediaType()
                val request = Request.Builder()
                    .url(responderUrl)
                    .post(requestBytes.toRequestBody(mediaType))
                    .header("Accept", "application/ocsp-response")
                    .build()
                client.newCall(request).execute().use { resp ->
                    if (resp.isSuccessful) {
                        resp.body?.bytes()
                    } else {
                        null
                    }
                }
            } catch (_: Exception) {
                null
            }
        }
    }
}
