@file:OptIn(ExperimentalForeignApi::class)

package com.jermey.seal.core.pinning

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.Foundation.NSData
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSURL
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionConfiguration
import platform.Foundation.dataTaskWithURL
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private val session by lazy {
    NSURLSession.sessionWithConfiguration(NSURLSessionConfiguration.ephemeralSessionConfiguration)
}

internal actual suspend fun downloadPinFile(url: String): ByteArray {
    val address = requireNotNull(NSURL.URLWithString(url)) { "Not a URL: $url" }
    val data = suspendCancellableCoroutine<NSData> { continuation ->
        val task = session.dataTaskWithURL(address) { data, response, error ->
            val status = (response as? NSHTTPURLResponse)?.statusCode
            when {
                error != null -> continuation.resumeWithException(IllegalStateException(error.localizedDescription))
                status == null || status !in 200L..299L ->
                    continuation.resumeWithException(IllegalStateException("Pin server answered with status $status"))
                data == null || data.length > MAX_PIN_FILE_BYTES.toULong() ->
                    continuation.resumeWithException(IllegalStateException("Pin file is missing or too large"))
                else -> continuation.resume(data)
            }
        }
        continuation.invokeOnCancellation { task.cancel() }
        task.resume()
    }
    return data.toByteArray()
}
