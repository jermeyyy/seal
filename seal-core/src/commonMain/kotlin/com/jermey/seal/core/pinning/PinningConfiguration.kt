package com.jermey.seal.core.pinning

import com.jermey.seal.core.host.HostMatcher
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Immutable pinning settings. Create them with [pinningConfiguration]. */
public class PinningConfiguration internal constructor(
    /** Selects the hosts that must be pinned. */
    public val hostMatcher: HostMatcher,
    /** Whether failures are only reported, and never block. */
    public val reportOnly: Boolean,
    /** Whether connections are allowed until the first pins arrive. */
    public val allowWithoutPins: Boolean,
    internal val signingKeys: List<SigningKey>,
    internal val download: suspend () -> SignedPins,
    internal val parse: suspend (ByteArray) -> PinSet,
    internal val bundledPins: SignedPins?,
    internal val pinStore: PinStore,
    internal val downloadTimeout: Duration,
    internal val logger: ((host: String, result: PinningResult) -> Unit)?,
    internal val onRefresh: ((PinRefreshResult) -> Unit)?,
)

/**
 * DSL builder for [PinningConfiguration].
 *
 * With your own API:
 * ```kotlin
 * pinningConfiguration {
 *     +"api.example.com"
 *     signingKey = "MFkwEwYHKoZIzj0C..."
 *     downloadPins {
 *         val response = plainClient.get("https://api.example.com/v2/security")
 *         SignedPins(response.bodyAsBytes(), Base64.decode(response.headers["X-Signature"]!!))
 *     }
 *     parsePins { payload -> myFormat(payload) }
 * }
 * ```
 *
 * With a file in Seal's built-in format, set [pinServer] instead of both lambdas.
 */
public class PinningConfigurationBuilder {
    private val includes = mutableListOf<String>()
    private val excludes = mutableListOf<String>()
    private var download: (suspend () -> SignedPins)? = null
    private var parse: suspend (ByteArray) -> PinSet = PinFile::parsePayload

    /** Pin a host, or all hosts matching a pattern such as `*.example.com`. At least one is required. */
    public operator fun String.unaryPlus() {
        includes += normalizeHostPattern(this)
    }

    /** Leave out a host that a pattern would otherwise pin. */
    public operator fun String.unaryMinus() {
        excludes += normalizeHostPattern(this)
    }

    /** Public key that signs the pins: an EC P-256 or RSA key, as PEM or as the Base64 text inside a PEM file. Required. */
    public var signingKey: String? = null

    /** A second accepted key, so that you can recover if you lose or leak the first. */
    public var backupSigningKey: String? = null

    /** HTTPS address of a pin file in Seal's built-in format. Use this or [downloadPins], not both. */
    public var pinServer: String? = null

    /** Signed pins shipped with the app, used until newer ones are downloaded. */
    public var bundledPins: SignedPins? = null

    /** Where downloaded pins are kept. By default they are forgotten when the app stops. */
    public var pinStore: PinStore? = null

    /** How long one download, including both lambdas, may take. */
    public var downloadTimeout: Duration = 10.seconds

    /** Allow connections until the first pins arrive. Off by default, because those connections are unprotected. */
    public var allowWithoutPins: Boolean = false

    /** Report failures through [logger] without blocking. Useful for a first rollout. */
    public var reportOnly: Boolean = false

    /** Called with the result for each checked connection. */
    public var logger: ((host: String, result: PinningResult) -> Unit)? = null

    /** Called after each attempt to download pins. */
    public var onRefresh: ((PinRefreshResult) -> Unit)? = null

    /**
     * Downloads the pins from any API. An exception counts as a failed download, and Seal keeps the pins it has.
     *
     * Use a client that isn't pinned by this configuration, or the download will wait for itself and time out.
     */
    public fun downloadPins(block: suspend () -> SignedPins) {
        download = block
    }

    /**
     * Reads the pins from a payload in your own format. Runs only on payloads whose signature is valid.
     *
     * Without it, Seal reads the payload in its built-in format.
     */
    public fun parsePins(block: suspend (payload: ByteArray) -> PinSet) {
        parse = block
    }

    /**
     * Builds the configuration.
     *
     * @throws IllegalArgumentException if a setting is missing or unusable.
     */
    public fun build(): PinningConfiguration {
        require(includes.isNotEmpty()) { "Add at least one host to pin, such as +\"api.example.com\"" }
        val keys = listOf(requireNotNull(signingKey) { "signingKey is required" }) + listOfNotNull(backupSigningKey)
        val server = pinServer
        require((server == null) != (download == null)) { "Set either pinServer or downloadPins" }
        require(server == null || server.startsWith("https://", ignoreCase = true)) { "pinServer must use https" }
        require(downloadTimeout.isPositive()) { "downloadTimeout must be positive" }
        return PinningConfiguration(
            hostMatcher = HostMatcher().apply {
                includes.forEach { +it }
                excludes.forEach { -it }
            },
            reportOnly = reportOnly,
            allowWithoutPins = allowWithoutPins,
            signingKeys = keys.map(SigningKey::parse),
            download = download ?: { SignedPins.fromFile(downloadPinFile(server!!)) },
            parse = parse,
            bundledPins = bundledPins,
            pinStore = pinStore ?: InMemoryPinStore(),
            downloadTimeout = downloadTimeout,
            logger = logger,
            onRefresh = onRefresh,
        )
    }
}

/** Creates a [PinningConfiguration] with the DSL builder. */
public fun pinningConfiguration(block: PinningConfigurationBuilder.() -> Unit): PinningConfiguration =
    PinningConfigurationBuilder().apply(block).build()
