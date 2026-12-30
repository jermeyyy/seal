package com.jermey.seal.core.pinning

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private val client by lazy { OkHttpClient.Builder().followSslRedirects(false).build() }

internal actual suspend fun downloadPinFile(url: String): ByteArray = suspendCancellableCoroutine { continuation ->
    val call = client.newCall(Request.Builder().url(url).build())
    continuation.invokeOnCancellation { call.cancel() }
    call.enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)

        override fun onResponse(call: Call, response: Response) {
            val result = runCatching { response.use(::readPinFile) }
            result.fold(continuation::resume, continuation::resumeWithException)
        }
    })
}

private fun readPinFile(response: Response): ByteArray {
    if (!response.isSuccessful) throw IOException("Pin server answered with status ${response.code}")
    val source = response.body?.source() ?: throw IOException("Pin server sent no body")
    if (source.request(MAX_PIN_FILE_BYTES + 1L)) throw IOException("Pin file is larger than $MAX_PIN_FILE_BYTES bytes")
    return source.readByteArray()
}
