package com.jermey.seal.core.pinning

/**
 * A pin payload together with its signature.
 *
 * Seal verifies the signature over the exact [payload] bytes, before anything reads them.
 *
 * @param payload The signed bytes, exactly as they were signed. Any format works with
 * [PinningConfigurationBuilder.parsePins].
 * @param signature For an EC key, an ECDSA signature with SHA-256 in DER form, which is what OpenSSL produces.
 * For an RSA key, an RSA PKCS#1 v1.5 signature with SHA-256.
 */
public class SignedPins(
    payload: ByteArray,
    signature: ByteArray,
) {
    /** The signed bytes. */
    public val payload: ByteArray = payload.copyOf()

    /** The signature over [payload]. */
    public val signature: ByteArray = signature.copyOf()

    public companion object {
        /**
         * Reads Seal's built-in pin file: a JSON object with a Base64 `payload` and a Base64 `signature`.
         *
         * @throws IllegalArgumentException if [bytes] isn't such a file.
         */
        public fun fromFile(bytes: ByteArray): SignedPins = PinFile.parseEnvelope(bytes)
    }
}
