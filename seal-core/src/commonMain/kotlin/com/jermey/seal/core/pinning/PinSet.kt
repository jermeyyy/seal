package com.jermey.seal.core.pinning

import com.jermey.seal.core.host.HostPattern
import kotlin.io.encoding.Base64
import kotlin.time.Instant

private const val PIN_PREFIX = "sha256/"
private const val SHA256_BYTES = 32

/**
 * The pins for all pinned hosts, as published by the pin server.
 *
 * @property sequence Version of these pins. It must grow whenever the pins change: Seal rejects a lower
 * number than it already has, so that old pins can't be replayed.
 * @param hosts The pins for each host.
 * @property refreshAfter When Seal should look for newer pins. Pins stay in force after this time.
 * If `null`, Seal looks once a day.
 * @throws IllegalArgumentException if the same host is listed twice.
 */
public class PinSet(
    public val sequence: Long,
    hosts: List<HostPins>,
    public val refreshAfter: Instant? = null,
) {
    /** The pins for each host. */
    public val hosts: List<HostPins> = hosts.toList()

    init {
        val names = this.hosts.map { it.host }
        require(names.size == names.toSet().size) { "A host is listed more than once" }
    }

    /** Returns the most specific entry for [host]: an exact name, then `*.`, then `**.`, then `**`. */
    internal fun pinsFor(host: String): HostPins? = hosts
        .filter { HostPattern(it.host).matches(host) }
        .maxWithOrNull(compareBy({ -it.host.count { c -> c == '*' } }, { it.host.length }))
}

/**
 * The pins for one host.
 *
 * A pin is the Base64 SHA-256 hash of a certificate's public key (SubjectPublicKeyInfo). Both common spellings
 * are accepted: the plain value that Apple calls `SPKI-SHA256-BASE64`, and the same value prefixed with `sha256/`.
 * A pin may belong to the server's own key or to a CA key in its chain.
 *
 * @param host A host name, or a pattern such as `*.example.com`. See [HostPattern].
 * @param current Pins of the keys in use.
 * @param next Pins of the keys that come next. At least one must differ from [current], so that losing the
 * key in use doesn't lock the app out.
 * @property enforce Set to `false` to switch pinning off for this host without an app release.
 * @throws IllegalArgumentException if the host or a pin is malformed, or a list is empty.
 */
public class HostPins(
    host: String,
    current: Collection<String>,
    next: Collection<String>,
    public val enforce: Boolean = true,
) {
    /** The host name or pattern, in lower case. */
    public val host: String = normalizeHostPattern(host)

    /** Pins of the keys in use, in `sha256/` form. */
    public val current: Set<String> = current.map(::normalizePin).toSet()

    /** Pins of the keys that come next, in `sha256/` form. */
    public val next: Set<String> = next.map(::normalizePin).toSet()

    init {
        require(this.current.isNotEmpty()) { "No current pin for $host" }
        require((this.next - this.current).isNotEmpty()) { "No next pin for $host that differs from its current pins" }
    }

    override fun equals(other: Any?): Boolean = other is HostPins && host == other.host &&
        current == other.current && next == other.next && enforce == other.enforce

    override fun hashCode(): Int = 31 * (31 * (31 * host.hashCode() + current.hashCode()) + next.hashCode()) + enforce.hashCode()

    override fun toString(): String = "HostPins(host=$host, current=$current, next=$next, enforce=$enforce)"
}

internal fun pinOf(sha256: ByteArray): String = PIN_PREFIX + Base64.encode(sha256)

private fun normalizePin(pin: String): String {
    val hash = try {
        Base64.decode(pin.trim().removePrefix(PIN_PREFIX))
    } catch (e: IllegalArgumentException) {
        throw IllegalArgumentException("Not a Base64 SHA-256 pin: $pin", e)
    }
    require(hash.size == SHA256_BYTES) { "Not a SHA-256 pin: $pin" }
    return pinOf(hash)
}

/** Rejects patterns that could never match, such as a full URL, because their host would silently go unpinned. */
internal fun normalizeHostPattern(pattern: String): String {
    val normalized = normalizeHost(pattern.trim())
    val name = if (normalized.startsWith("**.")) normalized.removePrefix("**.") else normalized.removePrefix("*.")
    val labels = name.split('.')
    require(normalized == "**" || labels.all { it.isNotEmpty() && it.none { c -> c.isWhitespace() || c in "*/:" } }) {
        "Not a host name or host pattern: $pattern"
    }
    return normalized
}

internal fun normalizeHost(host: String): String = host.lowercase().removeSuffix(".")
