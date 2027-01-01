package com.jermey.seal.core.config

import com.jermey.seal.core.host.HostMatcher
import com.jermey.seal.core.loglist.LogListCache
import com.jermey.seal.core.loglist.LogListDataSource
import com.jermey.seal.core.model.VerificationResult
import com.jermey.seal.core.policy.CTPolicy
import kotlin.time.Duration

/**
 * Immutable configuration for CT verification.
 * Created via the [CTConfigurationBuilder] DSL.
 */
public class CTConfiguration internal constructor(
    /** Host matcher for include/exclude rules. */
    public val hostMatcher: HostMatcher,
    /** CT compliance policy to evaluate. */
    public val policy: CTPolicy,
    /** Whether to fail-closed (true) or fail-open (false) on verification failures. */
    public val failOnError: Boolean,
    /** Optional logger callback for verification results. */
    public val logger: ((host: String, result: VerificationResult) -> Unit)?,
    /** Optional callback for diagnostic messages about each verification step. */
    public val debugLogger: ((message: String) -> Unit)?,
    /** Has no effect yet. See [CTConfigurationBuilder.logListUrl]. */
    public val logListUrl: String,
    /** Optional cache for lists from [logListNetworkDataSource]. */
    public val logListCache: LogListCache?,
    /** Optional source of a newer log list than the built-in one. */
    public val logListNetworkDataSource: LogListDataSource?,
    /** Age at which a cached log list is fetched again. */
    public val logListMaxAge: Duration,
)
