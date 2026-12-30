package com.jermey.seal.demo.pinning

import com.jermey.seal.core.pinning.PinningConfigurationBuilder
import com.jermey.seal.core.pinning.PinningResult
import com.jermey.seal.core.pinning.SignedPins
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import kotlinx.coroutines.CancellationException
import kotlin.io.encoding.Base64

const val PINNED_HOST = "www.google.com"

/**
 * Pin files that a real app would download. `scripts/seal-pins.sh` made both.
 *
 * [CORRECT] pins Google's root certificates, and [WRONG] pins keys that don't exist. The signing key was thrown away,
 * so if Google moves to other roots, make a new key and sign both again.
 */
private object PinFiles {
    const val SIGNING_KEY =
        "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAELojPooMhEIbBFNy9aabQRjsflIYE1sqwO8hyliHajCFIHqTUHCUT8p" +
            "D7qK5PFcy+qk2KquTuWi/9lUhZCXcEIg=="

    val CORRECT = SignedPins(
        payload = Base64.decode(
            "eyJmb3JtYXQiOjEsInNlcXVlbmNlIjoxLCJob3N0cyI6W3siaG9zdCI6Ind3dy5nb29nbGUuY29tIiwiY3VycmVudC" +
                "I6WyJzaGEyNTYvaHhxUmxQVHUxYk1TLzBESVRCMVNTdTB2ZDR1LzhsOFRqUGdmYUFwNjNHYz0iLCJzaGEyNTYvbUVm" +
                "bFpUNWVub1IxRnVYTGdZWUdxblZFb1p2bWY5YzJiVkJwaU9qWVEwYz0iXSwibmV4dCI6WyJzaGEyNTYvUVhudDJZSH" +
                "ZkSFIzdEpZbVFJcjBQYW9zcDZ0L25nZ3NFR0Q0UUpaM1EwZz0iXX1dfQ==",
        ),
        signature = Base64.decode(
            "MEQCIDFtI/fxJK/xSoHjczti6PphMDDdZO6tSm5qvqe9Z6gfAiB02jziU1Nzh4UNEulW2Cf+n3LLqZ21gqFgBcX3jx" +
                "qfXQ==",
        ),
    )

    val WRONG = SignedPins(
        payload = Base64.decode(
            "eyJmb3JtYXQiOjEsInNlcXVlbmNlIjoxLCJob3N0cyI6W3siaG9zdCI6Ind3dy5nb29nbGUuY29tIiwiY3VycmVudC" +
                "I6WyJzaGEyNTYvYTRheWMvODAvT0dkYTRCTy8xby9WMGV0cE9xaUx4MUp3QjVTM2JlSFcwcz0iXSwibmV4dCI6WyJz" +
                "aGEyNTYvMUhOZU9pWmVGdTdnUDFseGk1dGRBd0djQjlpMnhSK1EyanBtYnV3VHF6VT0iXX1dfQ==",
        ),
        signature = Base64.decode(
            "MEQCICgIxC3koK2twPR24ZUJt5NhWkbNCtFrPFmE51FRX7wvAiBKYTGYp15OOu78gEbHooupkeJBHmEjeXiPpYts5P" +
                "nx0A==",
        ),
    )

    /** Someone took over the pin server, but doesn't have the signing key. */
    val FORGED = SignedPins(payload = CORRECT.payload, signature = WRONG.signature)
}

enum class PinningScenario(val title: String, val description: String, internal val pins: SignedPins) {
    CorrectPins("Correct pins", "The pins contain the server's root key.", PinFiles.CORRECT),
    WrongPins("Wrong pins", "The server's keys aren't in the pins, as with a fraudulent certificate.", PinFiles.WRONG),
    ForgedPins("Forged pin file", "The signature doesn't belong to the pins, so Seal doesn't use them.", PinFiles.FORGED),
}

/** @property allowed Whether the request went through. */
data class PinningOutcome(val allowed: Boolean, val details: String)

/** Creates a client with certificate pinning, or returns `null` where that isn't possible. */
expect fun createPinnedHttpClient(configure: PinningConfigurationBuilder.() -> Unit): HttpClient?

val isPinningSupported: Boolean = createPinnedHttpClient { pinTo(PinningScenario.CorrectPins) }?.also { it.close() } != null

suspend fun runPinningScenario(scenario: PinningScenario): PinningOutcome {
    var result: PinningResult? = null
    val client = createPinnedHttpClient {
        pinTo(scenario)
        logger = { _, checked -> result = checked }
    } ?: return PinningOutcome(allowed = false, details = "Pinning isn't available here")
    return client.use {
        try {
            val status = it.get("https://$PINNED_HOST/").status
            PinningOutcome(allowed = true, details = "HTTP ${status.value}. ${describe(result)}")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PinningOutcome(allowed = false, details = if (result is PinningResult.Failure) describe(result) else e.message.orEmpty())
        }
    }
}

private fun PinningConfigurationBuilder.pinTo(scenario: PinningScenario) {
    +PINNED_HOST
    signingKey = PinFiles.SIGNING_KEY
    downloadPins { scenario.pins }
}

private fun describe(result: PinningResult?): String = when (result) {
    is PinningResult.Success.Matched -> "A key matches the pins."
    is PinningResult.Failure.Mismatch -> "None of the server's ${result.chainPins.size} keys matches the pins."
    PinningResult.Failure.NoPins -> "There are no pins with a valid signature."
    null -> "The connection wasn't checked."
    else -> result.toString()
}
