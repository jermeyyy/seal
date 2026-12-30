package com.jermey.seal.core.pinning

internal actual suspend fun downloadPinFile(url: String): ByteArray =
    throw UnsupportedOperationException("Certificate pinning isn't possible in browsers")
