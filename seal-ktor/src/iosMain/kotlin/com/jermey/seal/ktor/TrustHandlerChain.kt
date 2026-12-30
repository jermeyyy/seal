package com.jermey.seal.ktor

import com.jermey.seal.ios.urlsession.UrlSessionTrustHandler
import io.ktor.client.engine.darwin.DarwinClientEngineConfig
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UnsafeNumber
import kotlinx.cinterop.convert
import platform.Foundation.NSURLSessionAuthChallengePerformDefaultHandling

/** Adds [handler] in front of the engine's challenge handler. The engine keeps only one, so setting it would drop the other. */
@OptIn(ExperimentalForeignApi::class, UnsafeNumber::class)
internal fun DarwinClientEngineConfig.addTrustHandler(handler: UrlSessionTrustHandler) {
    val next = challengeHandler
    handleChallenge { session, task, challenge, completionHandler ->
        handler.handleChallenge(challenge) { disposition, credential ->
            if (next != null && disposition == NSURLSessionAuthChallengePerformDefaultHandling) {
                next(session, task, challenge, completionHandler)
            } else {
                completionHandler(disposition.convert(), credential)
            }
        }
    }
}
