@file:OptIn(ExperimentalForeignApi::class)

package com.jermey.seal.core.pinning

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSMutableData
import platform.Foundation.NSURL
import platform.Foundation.NSURLResponse
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionConfiguration
import platform.Foundation.NSURLSessionDataDelegateProtocol
import platform.Foundation.NSURLSessionDataTask
import platform.Foundation.NSURLSessionResponseAllow
import platform.Foundation.NSURLSessionResponseCancel
import platform.Foundation.NSURLSessionResponseDisposition
import platform.Foundation.NSURLSessionTask
import platform.Foundation.appendData
import platform.Foundation.dataTaskWithURL
import platform.darwin.NSObject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal actual suspend fun downloadPinFile(url: String): ByteArray {
    val address = requireNotNull(NSURL.URLWithString(url)) { "Not a URL: $url" }
    return suspendCancellableCoroutine { continuation ->
        val session = NSURLSession.sessionWithConfiguration(
            configuration = NSURLSessionConfiguration.ephemeralSessionConfiguration,
            delegate = PinFileReceiver(continuation),
            delegateQueue = null,
        )
        val task = session.dataTaskWithURL(address)
        continuation.invokeOnCancellation { task.cancel() }
        task.resume()
        // Releases the session and its delegate once the task is done.
        session.finishTasksAndInvalidate()
    }
}

/** Stops the download as soon as it is too large, so that a server can't fill the memory. */
private class PinFileReceiver(
    private val continuation: CancellableContinuation<ByteArray>,
) : NSObject(), NSURLSessionDataDelegateProtocol {
    private val received = NSMutableData()
    private var problem: String? = null

    override fun URLSession(
        session: NSURLSession,
        dataTask: NSURLSessionDataTask,
        didReceiveResponse: NSURLResponse,
        completionHandler: (NSURLSessionResponseDisposition) -> Unit,
    ) {
        val status = (didReceiveResponse as? NSHTTPURLResponse)?.statusCode
        if (status == null || status !in 200L..299L) problem = "Pin server answered with status $status"
        completionHandler(if (problem == null) NSURLSessionResponseAllow else NSURLSessionResponseCancel)
    }

    override fun URLSession(session: NSURLSession, dataTask: NSURLSessionDataTask, didReceiveData: NSData) {
        if (problem != null) return
        if (received.length + didReceiveData.length > MAX_PIN_FILE_BYTES.toULong()) {
            problem = "Pin file is larger than $MAX_PIN_FILE_BYTES bytes"
            dataTask.cancel()
        } else {
            received.appendData(didReceiveData)
        }
    }

    override fun URLSession(session: NSURLSession, task: NSURLSessionTask, didCompleteWithError: NSError?) {
        val failure = problem ?: didCompleteWithError?.localizedDescription
        if (failure == null) {
            continuation.resume(received.toByteArray())
        } else {
            continuation.resumeWithException(IllegalStateException(failure))
        }
    }
}
