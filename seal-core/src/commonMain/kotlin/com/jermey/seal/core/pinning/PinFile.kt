package com.jermey.seal.core.pinning

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.io.encoding.Base64
import kotlin.time.Instant

/** Seal's built-in pin format. Every failure is an [IllegalArgumentException]. */
internal object PinFile {
    private const val FORMAT = 1
    private val json = Json { ignoreUnknownKeys = true }

    fun parseEnvelope(bytes: ByteArray): SignedPins {
        val file = json.decodeFromString<EnvelopeDto>(bytes.decodeToString())
        return SignedPins(Base64.decode(file.payload), Base64.decode(file.signature))
    }

    fun parsePayload(bytes: ByteArray): PinSet {
        val dto = json.decodeFromString<PayloadDto>(bytes.decodeToString())
        require(dto.format == FORMAT) { "Unsupported pin file format ${dto.format}" }
        return PinSet(
            sequence = dto.sequence,
            hosts = dto.hosts.map { HostPins(it.host, it.current, it.next, it.enforce) },
            refreshAfter = dto.refreshAfter?.let(Instant::parse),
        )
    }

    @Serializable
    private class EnvelopeDto(val payload: String, val signature: String)

    @Serializable
    private class PayloadDto(
        val format: Int,
        val sequence: Long,
        val refreshAfter: String? = null,
        val hosts: List<HostDto>,
    )

    @Serializable
    private class HostDto(
        val host: String,
        val current: List<String>,
        val next: List<String>,
        val enforce: Boolean = true,
    )
}
