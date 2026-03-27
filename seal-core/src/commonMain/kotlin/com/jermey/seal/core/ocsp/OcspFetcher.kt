package com.jermey.seal.core.ocsp

/**
 * Interface for fetching OCSP responses from a CA's OCSP responder.
 */
public interface OcspFetcher {
    /**
     * Fetch an OCSP response from the given responder URL.
     *
     * @param responderUrl The OCSP responder URL (from AIA extension)
     * @param requestBytes DER-encoded OCSP request
     * @return The raw DER-encoded OCSP response bytes, or null on failure
     */
    public suspend fun fetch(responderUrl: String, requestBytes: ByteArray): ByteArray?
}
