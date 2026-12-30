package com.jermey.seal.core.pinning

import com.jermey.seal.core.crypto.CryptoVerifier
import com.jermey.seal.core.model.SignatureAlgorithm
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlin.io.encoding.Base64
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Deterministic stand-in for platform crypto, so that the rules can be tested on every target.
 * Real keys and hashes are covered by the JVM tests.
 */
internal object FakeCrypto : CryptoVerifier {
    override fun sha256(data: ByteArray): ByteArray {
        val out = ByteArray(32)
        data.forEachIndexed { i, b -> out[i % 32] = (out[i % 32] * 31 + b + i).toByte() }
        return out
    }

    override fun verifySignature(
        publicKeyBytes: ByteArray,
        data: ByteArray,
        signature: ByteArray,
        algorithm: SignatureAlgorithm,
    ): Boolean = signature.contentEquals(sign(publicKeyBytes, data))

    fun sign(publicKeyBytes: ByteArray, data: ByteArray): ByteArray = sha256(publicKeyBytes + data)
}

internal class MutableClock(var time: Instant = Instant.parse("2027-01-01T00:00:00Z")) : Clock {
    override fun now(): Instant = time
}

internal class FakePinStore(var bytes: ByteArray? = null) : PinStore {
    override suspend fun read(): ByteArray? = bytes
    override suspend fun write(bytes: ByteArray) {
        this.bytes = bytes
    }
}

internal fun der(tag: Int, vararg content: ByteArray): ByteArray {
    val body = content.fold(ByteArray(0)) { acc, part -> acc + part }
    require(body.size < 128)
    return byteArrayOf(tag.toByte(), body.size.toByte()) + body
}

private val EC_OID = byteArrayOf(0x2A, 0x86.toByte(), 0x48, 0xCE.toByte(), 0x3D, 0x02, 0x01)

/** A minimal EC SubjectPublicKeyInfo whose key bits are derived from [name]. */
internal fun fakeKey(name: String): ByteArray =
    der(0x30, der(0x30, der(0x06, EC_OID)), der(0x03, byteArrayOf(0) + name.encodeToByteArray()))

/** A minimal certificate, just complete enough for its public key to be read. */
internal fun fakeCertificate(keyName: String): ByteArray {
    val empty = der(0x30)
    val tbs = der(0x30, der(0x02, byteArrayOf(1)), empty, empty, empty, empty, fakeKey(keyName))
    return der(0x30, tbs, empty, der(0x03, byteArrayOf(0)))
}

internal fun fakePin(keyName: String): String = "sha256/" + Base64.encode(FakeCrypto.sha256(fakeKey(keyName)))

internal const val HOST: String = "api.example.com"
internal val SIGNING_KEY: ByteArray = fakeKey("signing")
internal val BACKUP_KEY: ByteArray = fakeKey("backup")

internal fun pinFilePayload(
    sequence: Long = 1,
    host: String = HOST,
    current: String = "server",
    next: String = "upcoming",
    refreshAfter: String? = null,
    enforce: Boolean = true,
): ByteArray = """
    {"format":1,"sequence":$sequence,"unknownField":true,
     ${if (refreshAfter != null) "\"refreshAfter\":\"$refreshAfter\"," else ""}
     "hosts":[{"host":"$host","current":["${fakePin(current)}"],"next":["${fakePin(next)}"],"enforce":$enforce}]}
""".trimIndent().encodeToByteArray()

internal fun signed(payload: ByteArray, key: ByteArray = SIGNING_KEY): SignedPins =
    SignedPins(payload, FakeCrypto.sign(key, payload))

/** A verifier for [HOST] that uses [FakeCrypto], for tests of code that only passes certificates on. */
internal fun pinnedTestVerifier(configure: PinningConfigurationBuilder.() -> Unit): CertificatePinVerifier =
    CertificatePinVerifier(
        configuration = pinningConfiguration {
            +HOST
            signingKey = Base64.encode(SIGNING_KEY)
            configure()
        },
        crypto = FakeCrypto,
        clock = MutableClock(),
        scope = CoroutineScope(Dispatchers.Default),
    )
