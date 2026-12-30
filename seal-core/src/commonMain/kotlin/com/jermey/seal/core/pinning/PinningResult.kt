package com.jermey.seal.core.pinning

/** Outcome of checking one connection against the pins. */
public sealed class PinningResult {

    /** The connection may be used. */
    public sealed class Success : PinningResult() {
        /**
         * A key in the certificate chain matches a pin.
         *
         * @property sequence Version of the pins that matched.
         * @property pinsAreOld Whether newer pins are due but the last download failed.
         */
        public data class Matched(public val sequence: Long, public val pinsAreOld: Boolean) : Success()

        /** The app doesn't pin this host. */
        public data object NotPinned : Success()

        /** The published pins switch pinning off for this host. */
        public data object SwitchedOff : Success()

        /** There are no pins yet, and the app chose [PinningConfigurationBuilder.allowWithoutPins]. */
        public data object NoPinsYet : Success()
    }

    /** The connection must not be used, unless the app only reports. */
    public sealed class Failure : PinningResult() {
        /**
         * No key in the certificate chain matches a pin, even after looking for newer pins.
         *
         * @property chainPins The pins of the keys that the server presented, starting with its own.
         */
        public data class Mismatch(public val chainPins: List<String>) : Failure()

        /** No pins have ever been available. */
        public data object NoPins : Failure()

        /** The app pins this host, but the published pins don't list it. */
        public data object HostNotInPins : Failure()

        /** The certificate chain was empty or couldn't be read, or the connection wasn't encrypted. */
        public data class UnreadableChain(public val cause: Throwable?) : Failure()
    }
}

/** Outcome of one attempt to download pins. */
public sealed class PinRefreshResult {
    /** Newer pins are now in use. */
    public data class Updated(public val sequence: Long) : PinRefreshResult()

    /** The server still publishes the pins already in use. */
    public data object Unchanged : PinRefreshResult()

    /** The download worked, but its pins can't be trusted. The pins already in use stay. */
    public data class Rejected(public val reason: PinRejection) : PinRefreshResult()

    /** Downloading or reading the pins failed. The pins already in use stay. */
    public data class Failed(public val cause: Throwable) : PinRefreshResult()
}

/** Why downloaded pins were rejected. */
public enum class PinRejection {
    /** No signing key matches the signature. */
    BAD_SIGNATURE,

    /** The sequence number is lower than that of the pins in use. */
    OLDER_THAN_SAVED,

    /** The pins changed, but their sequence number didn't. */
    SEQUENCE_REUSED,
}
