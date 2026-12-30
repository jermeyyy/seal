package com.jermey.seal.core.pinning

internal const val MAX_PIN_FILE_BYTES: Int = 1024 * 1024

/**
 * Downloads the file behind [PinningConfigurationBuilder.pinServer] with a client that has no pinning of its own.
 * Fails on any status other than 2xx and on files larger than [MAX_PIN_FILE_BYTES].
 */
internal expect suspend fun downloadPinFile(url: String): ByteArray
