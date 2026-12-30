package com.jermey.seal.core.pinning

/**
 * Keeps the last downloaded pins between app launches.
 *
 * The bytes are opaque. Seal verifies their signature again after reading them, so the storage doesn't have to be
 * trusted. Give each app and each pinning configuration its own store.
 */
public interface PinStore {
    /** Returns the bytes last passed to [write], or `null` if there are none. */
    public suspend fun read(): ByteArray?

    /** Replaces the stored bytes. */
    public suspend fun write(bytes: ByteArray)
}

/** Forgets the pins when the app stops. */
internal class InMemoryPinStore : PinStore {
    private var bytes: ByteArray? = null
    override suspend fun read(): ByteArray? = bytes
    override suspend fun write(bytes: ByteArray) {
        this.bytes = bytes
    }
}
