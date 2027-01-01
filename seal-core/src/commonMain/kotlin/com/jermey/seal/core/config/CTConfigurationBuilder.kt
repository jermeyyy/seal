package com.jermey.seal.core.config

import com.jermey.seal.core.host.HostMatcher
import com.jermey.seal.core.loglist.LogListCache
import com.jermey.seal.core.loglist.LogListDataSource
import com.jermey.seal.core.model.VerificationResult
import com.jermey.seal.core.policy.CTPolicy
import com.jermey.seal.core.policy.AppleCtPolicy
import com.jermey.seal.core.policy.ChromeCtPolicy
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days

/**
 * URL of the Google CT log list V3, the default of [CTConfigurationBuilder.logListUrl]. Seal doesn't download it.
 */
public const val DEFAULT_LOG_LIST_URL: String =
    "https://www.gstatic.com/ct/log_list/v3/log_list.json"

/**
 * DSL builder for [CTConfiguration].
 *
 * Usage:
 * ```kotlin
 * val config = ctConfiguration {
 *     +"*.example.com"       // include host
 *     -"internal.example.com" // exclude host
 *     policy = ChromeCtPolicy()
 *     failOnError = false    // fail-open (default)
 *     logger = { host, result -> println("CT: $host -> $result") }
 * }
 * ```
 */
public class CTConfigurationBuilder {
    private val hostMatcher: HostMatcher = HostMatcher()

    /** Include a host pattern for CT verification. */
    public operator fun String.unaryPlus() {
        with(hostMatcher) { this@unaryPlus.unaryPlus() }
    }

    /** Exclude a host pattern from CT verification. */
    public operator fun String.unaryMinus() {
        with(hostMatcher) { this@unaryMinus.unaryMinus() }
    }

    /**
     * CT compliance policy. Defaults to [ChromeCtPolicy].
     *
     * Available policies:
     * - [ChromeCtPolicy] — Requires 2+ distinct operators. Judges embedded SCTs and SCTs from the TLS handshake
     *   separately.
     * - [AppleCtPolicy] — Requires 2+ distinct operators. Counts all SCTs together.
     *
     * Example: `policy = AppleCtPolicy()`
     */
    public var policy: CTPolicy = ChromeCtPolicy()

    /** Use Chrome's CT policy (default). See [ChromeCtPolicy]. */
    public fun useChromePolicy() {
        policy = ChromeCtPolicy()
    }

    /** Use Apple's CT policy. See [AppleCtPolicy]. */
    public fun useApplePolicy() {
        policy = AppleCtPolicy()
    }

    /**
     * Whether to refuse connections that fail CT verification. Defaults to `false` (fail-open): failures are only
     * reported to [logger].
     *
     * The OkHttp interceptor checks when the server has answered, so a refused request has already been sent.
     * `CTTrustManager` and the iOS integrations refuse the connection before that.
     *
     * With the built-in log list, `true` is not recommended: that list doesn't update itself, so websites with valid
     * certificates can start to fail as they move to newer logs.
     */
    public var failOnError: Boolean = false

    /** Optional callback to log verification results. */
    public var logger: ((host: String, result: VerificationResult) -> Unit)? = null

    /**
     * Optional callback for diagnostic messages about each verification step, such as which SCTs were found and why one
     * was rejected. Defaults to `null`: the verification steps then log nothing.
     *
     * Use it to find out why a host fails. The wording of the messages can change in any release, so use [logger] to
     * act on results. It can be called from several threads at once, and exceptions it throws are ignored.
     *
     * Example: `debugLogger = { message -> println("SealCT: $message") }`
     */
    public var debugLogger: ((message: String) -> Unit)? = null

    /** Has no effect yet: Seal doesn't download this URL. To supply a log list, set [logListNetworkDataSource]. */
    public var logListUrl: String = DEFAULT_LOG_LIST_URL

    /** Optional cache for lists from [logListNetworkDataSource]. If null, they are kept in memory. */
    public var logListCache: LogListCache? = null

    /**
     * Optional source of a newer log list. If null, Seal uses the list built into it.
     *
     * Seal doesn't check a signature on the list, so the source has to make sure that it is genuine.
     */
    public var logListNetworkDataSource: LogListDataSource? = null

    /**
     * Age at which a cached log list is fetched again from [logListNetworkDataSource]. Defaults to 70 days.
     * If that fails, the old list stays in use.
     */
    public var logListMaxAge: Duration = 70.days

    /**
     * Build the immutable [CTConfiguration].
     */
    public fun build(): CTConfiguration = CTConfiguration(
        hostMatcher = hostMatcher,
        policy = policy,
        failOnError = failOnError,
        logger = logger,
        debugLogger = debugLogger,
        logListUrl = logListUrl,
        logListCache = logListCache,
        logListNetworkDataSource = logListNetworkDataSource,
        logListMaxAge = logListMaxAge,
    )
}

/**
 * Create a [CTConfiguration] using the DSL builder.
 */
public fun ctConfiguration(block: CTConfigurationBuilder.() -> Unit): CTConfiguration {
    return CTConfigurationBuilder().apply(block).build()
}
