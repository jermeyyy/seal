# OCSP Implementation Plan — Layered Architecture

> **Feature**: Standalone OCSP verification + CT fallback mechanism for Certificate Transparency  
> **Scope**: Android, JVM Desktop (`jvmSharedMain` + `androidMain` + `jvmMain` source sets), Ktor plugin (`seal-ktor`)  
> **Status**: Implementation plan — ready for development

---

## Table of Contents

1. [Overview](#overview)
2. [Architecture Diagram](#architecture-diagram)
3. [Phase 1: Configuration Model](#phase-1-configuration-model)
4. [Phase 2: ASN.1 Extensions — AIA Parser & OCSP Request Builder](#phase-2-asn1-extensions)
5. [Phase 3: OCSP Cache Infrastructure](#phase-3-ocsp-cache-infrastructure)
6. [Phase 4: OCSP HTTP Fetcher](#phase-4-ocsp-http-fetcher)
7. [Phase 5: Core OCSP Verification](#phase-5-core-ocsp-verification)
8. [Phase 6A: Ktor Plugin Integration](#phase-6a-ktor-plugin-integration)
9. [Phase 6: Testing](#phase-6-testing)
10. [Phase 7: Documentation & Demo](#phase-7-documentation--demo)
11. [Dependency Graph](#dependency-graph)
12. [New File Inventory](#new-file-inventory)
13. [Modified File Inventory](#modified-file-inventory)
14. [Resolved Decisions & Future Enhancements](#resolved-decisions--future-enhancements)

---

## Overview

The OCSP mechanism is usable in **three modes**:

| Mode | Description | Entry Points |
|------|-------------|-------------|
| **OCSP-only (standalone)** | Independent OCSP revocation checking + SCT extraction | `OcspInterceptor`, `installOcsp {}`, `OcspVerifier` API |
| **CT-only** | Existing CT verification (no change) | `CertificateTransparencyInterceptor`, `installCertificateTransparency {}` |
| **CT + OCSP fallback** | CT verification with OCSP fallback when no valid SCTs found; OCSP SCTs feed back into CT policy evaluation | `ocspFallback {}` block inside CT config |

### Standalone OCSP Features

- **Certificate revocation checking** — verify the cert isn't revoked via OCSP response status
- **SCT extraction** — extract SCTs from OCSP response extensions (for CT purposes)
- **Programmatic API** — standalone `OcspVerifier` class for direct use
- **OkHttp integration** — `OcspInterceptor` (separate from `CertificateTransparencyInterceptor`)
- **Ktor integration** — `installOcsp {}` plugin (separate from `installCertificateTransparency {}`)

### CT + OCSP Integrated

- OCSP fallback config nested inside CT config (`ocspFallback {}` block)
- CT interceptor/plugin attempts OCSP when CT policy evaluation fails
- OCSP SCTs are merged with existing SCTs and the CT policy is re-evaluated

### Key Principles

- **Opt-in**: All OCSP features are disabled by default (preserves current behavior)
- **Fail-open default**: Consistent with the library's existing fail-open philosophy
- **Single core engine**: `OcspVerifier` is used by both standalone interceptor AND CT fallback orchestrator
- **Shared infrastructure**: Single `OcspFetcher`, single cache infrastructure across all modes
- **Reuse existing code**: `OcspResponseParser` for response parsing, `SctListParser` for SCT extraction, `Asn1Parser`/`Oid` for DER parsing, OkHttp for HTTP
- **Platform scope**: `jvmSharedMain` for the HTTP fetcher and OkHttp interceptor, `commonMain` for ASN.1 parsing, config, cache interfaces, and verification engine
- **No Bouncy Castle**: All ASN.1 work uses the existing pure-Kotlin DER parser

### High-Level Flow — Standalone OCSP

```
HTTPS connection established
    │
    ├─ Extract certificate chain from TLS handshake
    │
    ├─ Check OCSP cache → cache hit? → parse cached response
    │
    ├─ Extract OCSP responder URL from leaf cert AIA extension
    │
    ├─ Build DER-encoded OCSP request
    │
    ├─ HTTP POST to OCSP responder (OkHttp, with timeouts)
    │
    ├─ Validate OCSP response (status = successful)
    │
    ├─ Cache the OCSP response
    │
    ├─ Check certificate revocation status
    │   ├─ GOOD → continue
    │   ├─ REVOKED → block (if configured) or report
    │   └─ UNKNOWN → continue (fail-open)
    │
    ├─ Extract SCTs from OCSP response extensions (if extractScts enabled)
    │
    └─ Return OcspVerificationResult
```

### High-Level Flow — CT + OCSP Fallback

```
CT verification fails (NoScts / TooFewSctsTrusted / etc.)
    │
    ├─ Is OCSP fallback enabled? No → return original failure
    │
    ├─ OcspFallbackOrchestrator delegates to OcspVerifier
    │
    ├─ OcspVerifier runs (same flow as standalone above)
    │
    ├─ If Certificate Revoked → return CertificateRevoked
    │
    ├─ Extract SCTs from OCSP response
    │
    ├─ Merge new OCSP SCTs with existing SCTs
    │
    └─ Re-run CT policy evaluation with merged SCTs
        │
        ├─ Pass → VerificationResult.Success.OcspFallbackVerified
        └─ Fail → apply OcspFailurePolicy to decide final result
```

---

## Architecture Diagram

```
┌──────────────────────────────────────────────────────────────────────────────────┐
│ commonMain                                                                      │
│                                                                                 │
│  ┌──────────────────────────┐   ┌───────────────────────────┐                   │
│  │ config/                   │   │ model/                     │                   │
│  │                           │   │                            │                   │
│  │ OcspConfiguration         │   │ OcspVerificationResult     │                   │
│  │ OcspConfigurationBuilder  │   │   .Valid (certStatus,      │                   │
│  │                           │   │     scts, timestamps)      │                   │
│  │ OcspFallbackConfiguration │   │   .Revoked (time, reason)  │                   │
│  │ OcspFallbackConfig-       │   │   .Error (msg, cause)      │                   │
│  │   Builder                 │   │                            │                   │
│  │                           │   │ CertStatus                 │                   │
│  │ OcspFailurePolicy         │   │ RevocationReason           │                   │
│  │                           │   │                            │                   │
│  │ (CTConfiguration gets     │   └───────────────────────────┘                   │
│  │  ocspFallback {} block)   │                                                   │
│  └──────────────────────────┘                                                    │
│                                                                                  │
│  ┌──────────────────────────────────────────────┐   ┌─────────────────────────┐  │
│  │ ocsp/                                         │   │ x509/                    │  │
│  │                                               │   │                          │  │
│  │ OcspVerifier (core engine)                    │   │ AiaExtensionParser       │  │
│  │   - used by standalone interceptor            │   │ (extract OCSP responder  │  │
│  │   - used by CT fallback orchestrator          │   │  URL from cert)          │  │
│  │                                               │   │                          │  │
│  │ OcspFallbackOrchestrator                      │   └─────────────────────────┘  │
│  │   (wraps OcspVerifier for CT integration)     │                                │
│  │                                               │                                │
│  │ OcspCache (interface)                         │                                │
│  │ InMemoryOcspCache                             │                                │
│  │ CompositeOcspCache                            │                                │
│  │ CachedOcspResponse                            │                                │
│  │                                               │                                │
│  │ OcspRequestBuilder                            │                                │
│  │ OcspResponseValidator                         │                                │
│  │ OcspFetcher (interface)                       │                                │
│  └──────────────────────────────────────────────┘                                │
│                                                                                  │
│  ┌──────────────────────────────────────────────┐                                │
│  │ verification/                                 │                                │
│  │                                               │                                │
│  │ CertificateTransparencyVerifier               │                                │
│  │   .verify() ← OCSP fallback hook             │                                │
│  └──────────────────────────────────────────────┘                                │
└──────────────────────────────────────────────────────────────────────────────────┘

┌──────────────────────────────────────────────────────────────────────────────────┐
│ jvmSharedMain                                                                    │
│                                                                                  │
│  ┌──────────────────────────────────────────────┐                                │
│  │ ocsp/                                         │                                │
│  │                                               │                                │
│  │ OkHttpOcspFetcher (actual OcspFetcher impl)   │                                │
│  │ OcspInterceptor (standalone OkHttp OCSP)      │                                │
│  │   - uses OcspVerifier directly                │                                │
│  │   - separate from CertificateTransparency-    │                                │
│  │     Interceptor                               │                                │
│  └──────────────────────────────────────────────┘                                │
│                                                                                  │
│  ┌──────────────────────────────────────────────┐                                │
│  │ okhttp/                                       │                                │
│  │                                               │                                │
│  │ CertificateTransparencyInterceptor            │                                │
│  │   (updated: wires OcspFallbackOrchestrator)   │                                │
│  └──────────────────────────────────────────────┘                                │
└──────────────────────────────────────────────────────────────────────────────────┘

┌──────────────────────────────────────────────────────────────────────────────────┐
│ androidMain                                                                      │
│  ┌──────────────────────────────────────────────┐                                │
│  │ ocsp/                                         │                                │
│  │ AndroidDiskOcspCache                          │                                │
│  └──────────────────────────────────────────────┘                                │
└──────────────────────────────────────────────────────────────────────────────────┘

┌──────────────────────────────────────────────────────────────────────────────────┐
│ jvmMain                                                                          │
│  ┌──────────────────────────────────────────────┐                                │
│  │ ocsp/                                         │                                │
│  │ JvmDiskOcspCache                              │                                │
│  └──────────────────────────────────────────────┘                                │
└──────────────────────────────────────────────────────────────────────────────────┘

┌──────────────────────────────────────────────────────────────────────────────────┐
│ seal-ktor / commonMain                                                           │
│  ┌──────────────────────────────────────────────┐                                │
│  │ OcspVerificationPlugin (standalone Ktor OCSP) │                                │
│  │   installOcsp {} extension                    │                                │
│  │                                               │                                │
│  │ CertificateTransparencyPlugin (updated)       │                                │
│  │   + ocspFallback {} block                     │                                │
│  └──────────────────────────────────────────────┘                                │
└──────────────────────────────────────────────────────────────────────────────────┘
```

---

## Phase 1: Configuration Model

**Goal**: Define all OCSP configuration types — both standalone and CT fallback — and integrate them into the existing configuration system.

### Task 1.1: Create `OcspFailurePolicy` enum

**File**: `seal-core/src/commonMain/kotlin/com/jermey/seal/core/config/OcspFailurePolicy.kt` (new)

```kotlin
package com.jermey.seal.core.config

/**
 * Controls behavior when the OCSP fallback itself fails
 * (e.g., network error, invalid response, no SCTs in response).
 */
public enum class OcspFailurePolicy {
    /** Fail verification if OCSP fallback fails. */
    STRICT,
    /** Pass verification even if OCSP fallback fails (fail-open). */
    LENIENT,
    /** Follow the top-level [CTConfiguration.failOnError] setting. */
    FOLLOW_FAIL_ON_ERROR,
}
```

- **Complexity**: Small
- **Dependencies**: None
- **Acceptance criteria**: Enum compiles, has 3 values, is `public`

### Task 1.2: Create `CertStatus` and `RevocationReason` enums

**File**: `seal-core/src/commonMain/kotlin/com/jermey/seal/core/model/OcspTypes.kt` (new)

```kotlin
package com.jermey.seal.core.model

/**
 * OCSP certificate status per RFC 6960.
 */
public enum class CertStatus { GOOD, REVOKED, UNKNOWN }

/**
 * Revocation reason codes per RFC 5280 §5.3.1.
 */
public enum class RevocationReason {
    UNSPECIFIED,
    KEY_COMPROMISE,
    CA_COMPROMISE,
    AFFILIATION_CHANGED,
    SUPERSEDED,
    CESSATION_OF_OPERATION,
    CERTIFICATE_HOLD,
    REMOVE_FROM_CRL,
    PRIVILEGE_WITHDRAWN,
    AA_COMPROMISE,
}
```

- **Complexity**: Small
- **Dependencies**: None
- **Acceptance criteria**: Enums compile, all RFC-defined values present, `public`

### Task 1.3: Create `OcspVerificationResult` sealed class

**File**: `seal-core/src/commonMain/kotlin/com/jermey/seal/core/model/OcspVerificationResult.kt` (new)

```kotlin
package com.jermey.seal.core.model

/**
 * Result of standalone OCSP verification.
 */
public sealed class OcspVerificationResult {
    /** OCSP response is valid and certificate is not revoked. */
    public data class Valid(
        public val certStatus: CertStatus,
        public val scts: List<SignedCertificateTimestamp>,
        public val thisUpdate: Long,
        public val nextUpdate: Long?,
    ) : OcspVerificationResult()

    /** Certificate is revoked according to the OCSP response. */
    public data class Revoked(
        public val revocationTime: Long,
        public val reason: RevocationReason?,
    ) : OcspVerificationResult()

    /** OCSP verification failed (network, parsing, no AIA, etc.). */
    public data class Error(
        public val message: String,
        public val cause: Throwable? = null,
    ) : OcspVerificationResult()
}
```

- **Complexity**: Small
- **Dependencies**: Task 1.2
- **Acceptance criteria**: Sealed class compiles, subtypes hold all necessary fields, `public` with `explicitApi()`

### Task 1.4: Create standalone `OcspConfiguration` and builder

**File**: `seal-core/src/commonMain/kotlin/com/jermey/seal/core/config/OcspConfiguration.kt` (new)

```kotlin
package com.jermey.seal.core.config

import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

/**
 * Configuration for active OCSP requests (shared between standalone and fallback modes).
 */
public data class ActiveOcspRequestsConfig(
    public val enabled: Boolean = true,
    public val connectTimeout: Duration = 5.seconds,
    public val readTimeout: Duration = 10.seconds,
)

/**
 * Configuration for OCSP response caching.
 */
public data class OcspCacheConfig(
    public val inMemory: Boolean = true,
    public val disk: Boolean = true,
    public val ttl: Duration = 24.hours,
)

/**
 * Standalone OCSP verification configuration.
 * Used directly by [OcspVerifier], [OcspInterceptor], and the Ktor OCSP plugin.
 * Also reused internally by [OcspFallbackConfiguration].
 */
public data class OcspConfiguration(
    /** Whether OCSP verification is enabled. */
    public val enabled: Boolean = false,
    /** Whether to check certificate revocation status. */
    public val checkRevocation: Boolean = true,
    /** Whether to extract SCTs from OCSP response extensions. */
    public val extractScts: Boolean = true,
    /** Active OCSP request settings (timeouts, enabled). */
    public val activeRequests: ActiveOcspRequestsConfig = ActiveOcspRequestsConfig(),
    /** OCSP response cache settings. */
    public val cache: OcspCacheConfig = OcspCacheConfig(),
    /** Whether to include a nonce in OCSP requests. */
    public val includeNonce: Boolean = true,
    /** Whether to fail the connection on OCSP errors (fail-open by default). */
    public val failOnError: Boolean = false,
)
```

**File**: `seal-core/src/commonMain/kotlin/com/jermey/seal/core/config/OcspConfigurationBuilder.kt` (new)

```kotlin
package com.jermey.seal.core.config

import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

public class ActiveOcspRequestsConfigBuilder {
    public var enabled: Boolean = true
    public var connectTimeout: Duration = 5.seconds
    public var readTimeout: Duration = 10.seconds

    public fun build(): ActiveOcspRequestsConfig = ActiveOcspRequestsConfig(
        enabled = enabled,
        connectTimeout = connectTimeout,
        readTimeout = readTimeout,
    )
}

public class OcspCacheConfigBuilder {
    public var inMemory: Boolean = true
    public var disk: Boolean = true
    public var ttl: Duration = 24.hours

    public fun build(): OcspCacheConfig = OcspCacheConfig(
        inMemory = inMemory,
        disk = disk,
        ttl = ttl,
    )
}

/**
 * DSL builder for standalone [OcspConfiguration].
 */
public class OcspConfigurationBuilder {
    public var enabled: Boolean = false
    public var checkRevocation: Boolean = true
    public var extractScts: Boolean = true
    public var includeNonce: Boolean = true
    public var failOnError: Boolean = false

    private var activeRequestsConfig = ActiveOcspRequestsConfig()
    private var cacheConfig = OcspCacheConfig()

    public fun activeRequests(block: ActiveOcspRequestsConfigBuilder.() -> Unit) {
        activeRequestsConfig = ActiveOcspRequestsConfigBuilder().apply(block).build()
    }

    public fun cache(block: OcspCacheConfigBuilder.() -> Unit) {
        cacheConfig = OcspCacheConfigBuilder().apply(block).build()
    }

    public fun build(): OcspConfiguration = OcspConfiguration(
        enabled = enabled,
        checkRevocation = checkRevocation,
        extractScts = extractScts,
        activeRequests = activeRequestsConfig,
        cache = cacheConfig,
        includeNonce = includeNonce,
        failOnError = failOnError,
    )
}
```

DSL usage (standalone mode):

```kotlin
ocspInterceptor {
    enabled = true
    checkRevocation = true
    extractScts = true
    includeNonce = true
    failOnError = false
    activeRequests {
        connectTimeout = 5.seconds
        readTimeout = 10.seconds
    }
    cache {
        inMemory = true
        disk = true
        ttl = 24.hours
    }
}
```

- **Complexity**: Medium
- **Dependencies**: None
- **Acceptance criteria**: DSL compiles, all properties configurable, defaults match specification, `build()` produces correct config

### Task 1.5: Create `OcspFallbackConfiguration` and builder

**File**: `seal-core/src/commonMain/kotlin/com/jermey/seal/core/config/OcspFallbackConfiguration.kt` (new)

The fallback config wraps/reuses `OcspConfiguration` internally and adds fallback-specific settings.

```kotlin
package com.jermey.seal.core.config

/**
 * Configuration for OCSP fallback within CT verification.
 * Wraps [OcspConfiguration] and adds CT-fallback-specific behavior.
 */
public data class OcspFallbackConfiguration(
    /** Whether OCSP fallback is enabled within CT verification. */
    public val enabled: Boolean = false,
    /** The underlying OCSP verification configuration (shared settings). */
    public val ocspConfig: OcspConfiguration = OcspConfiguration(),
    /** Behavior when OCSP fallback itself fails. */
    public val failurePolicy: OcspFailurePolicy = OcspFailurePolicy.FOLLOW_FAIL_ON_ERROR,
)
```

**File**: `seal-core/src/commonMain/kotlin/com/jermey/seal/core/config/OcspFallbackConfigurationBuilder.kt` (new)

```kotlin
package com.jermey.seal.core.config

/**
 * DSL builder for [OcspFallbackConfiguration].
 * Delegates OCSP-specific settings to [OcspConfigurationBuilder].
 */
public class OcspFallbackConfigurationBuilder {
    public var enabled: Boolean = false
    public var failurePolicy: OcspFailurePolicy = OcspFailurePolicy.FOLLOW_FAIL_ON_ERROR

    private var ocspConfigBuilder = OcspConfigurationBuilder().apply {
        // When used as fallback, OCSP is auto-enabled when fallback is enabled
        // and revocation checking is typically secondary to SCT extraction
        checkRevocation = true
        extractScts = true
    }

    /** Configure the underlying OCSP verification settings. */
    public fun ocsp(block: OcspConfigurationBuilder.() -> Unit) {
        ocspConfigBuilder.apply(block)
    }

    /** Shortcut: configure active request timeouts. */
    public fun activeRequests(block: ActiveOcspRequestsConfigBuilder.() -> Unit) {
        ocspConfigBuilder.activeRequests(block)
    }

    /** Shortcut: configure cache settings. */
    public fun cache(block: OcspCacheConfigBuilder.() -> Unit) {
        ocspConfigBuilder.cache(block)
    }

    public fun build(): OcspFallbackConfiguration = OcspFallbackConfiguration(
        enabled = enabled,
        ocspConfig = ocspConfigBuilder.build().copy(enabled = enabled),
        failurePolicy = failurePolicy,
    )
}
```

DSL usage (CT + OCSP fallback):

```kotlin
ctConfiguration {
    ocspFallback {
        enabled = true
        failurePolicy = OcspFailurePolicy.FOLLOW_FAIL_ON_ERROR
        activeRequests {
            connectTimeout = 5.seconds
            readTimeout = 10.seconds
        }
        cache {
            inMemory = true
            disk = true
            ttl = 24.hours
        }
    }
}
```

- **Complexity**: Medium
- **Dependencies**: Tasks 1.1, 1.4
- **Acceptance criteria**: `OcspFallbackConfiguration` reuses `OcspConfiguration` internally. DSL compiles. Defaults match specification.

### Task 1.6: Integrate into `CTConfiguration` and `CTConfigurationBuilder`

**Files to modify**:
- `seal-core/src/commonMain/kotlin/com/jermey/seal/core/config/CTConfiguration.kt`
- `seal-core/src/commonMain/kotlin/com/jermey/seal/core/config/CTConfigurationBuilder.kt`

**Changes to `CTConfiguration`**:
- Add property: `public val ocspFallback: OcspFallbackConfiguration = OcspFallbackConfiguration()`
- Add it to the constructor parameter list

**Changes to `CTConfigurationBuilder`**:
- Add private field: `private var ocspFallbackConfig: OcspFallbackConfiguration = OcspFallbackConfiguration()`
- Add DSL function:
  ```kotlin
  public fun ocspFallback(block: OcspFallbackConfigurationBuilder.() -> Unit) {
      ocspFallbackConfig = OcspFallbackConfigurationBuilder().apply(block).build()
  }
  ```
- Update `build()` to include `ocspFallback = ocspFallbackConfig`

- **Complexity**: Small
- **Dependencies**: Tasks 1.1–1.5
- **Acceptance criteria**: Existing tests still pass. New DSL syntax works. `CTConfiguration` carries the OCSP config through to the verifier.

---

## Phase 2: ASN.1 Extensions

**Goal**: Parse AIA extension from certificates to extract OCSP responder URLs, build DER-encoded OCSP requests, and parse OCSP response fields for revocation checking.

### Task 2.1: Add DER encoding utilities to ASN.1 package

**File**: `seal-core/src/commonMain/kotlin/com/jermey/seal/core/asn1/Asn1Encoder.kt` (new)

The existing `Asn1Parser` only decodes DER. We need a minimal encoder for building OCSP requests.

```kotlin
package com.jermey.seal.core.asn1

/**
 * Minimal ASN.1 DER encoder for building structured DER content.
 */
internal object Asn1Encoder {
    /** Encode tag + length + value into a DER TLV. */
    fun encodeTlv(tag: Asn1Tag, value: ByteArray): ByteArray

    /** Encode a SEQUENCE wrapping the given content bytes. */
    fun encodeSequence(vararg elements: ByteArray): ByteArray

    /** Encode an OCTET STRING. */
    fun encodeOctetString(value: ByteArray): ByteArray

    /** Encode an OID from an Oid instance. */
    fun encodeOid(oid: Oid): ByteArray

    /** Encode an INTEGER from a ByteArray (big-endian, already 2's complement). */
    fun encodeInteger(value: ByteArray): ByteArray

    /** Encode DER length octets. */
    fun encodeLength(length: Int): ByteArray

    /** Encode a BIT STRING with zero unused bits. */
    fun encodeBitString(value: ByteArray): ByteArray

    /** Encode a context-specific tag wrapping content. */
    fun encodeContextSpecific(tagNumber: Int, constructed: Boolean, content: ByteArray): ByteArray

    /** Encode NULL. */
    fun encodeNull(): ByteArray
}
```

- **Complexity**: Medium
- **Dependencies**: None (uses existing `Asn1Tag`, `Oid`)
- **Acceptance criteria**: Can produce valid DER TLV structures. Roundtrip test: encode then decode with `Asn1Parser` produces equivalent elements.

### Task 2.2: Create AIA extension parser

**File**: `seal-core/src/commonMain/kotlin/com/jermey/seal/core/x509/AiaExtensionParser.kt` (new)

Parses the Authority Information Access (AIA) X.509 extension to extract OCSP responder URLs.

AIA extension structure (OID `1.3.6.1.5.5.7.1.1`):
```
AuthorityInfoAccessSyntax ::= SEQUENCE SIZE (1..MAX) OF AccessDescription
AccessDescription ::= SEQUENCE {
    accessMethod    OBJECT IDENTIFIER,
    accessLocation  GeneralName
}
```

OCSP method OID: `1.3.6.1.5.5.7.48.1`

```kotlin
package com.jermey.seal.core.x509

import com.jermey.seal.core.asn1.Asn1Element
import com.jermey.seal.core.asn1.Asn1Parser
import com.jermey.seal.core.asn1.Oid

/**
 * Parses the Authority Information Access (AIA) extension from an X.509 certificate
 * to extract OCSP responder URLs.
 */
internal object AiaExtensionParser {
    /** OID for the AIA extension: 1.3.6.1.5.5.7.1.1 */
    val AIA_OID: Oid = Oid.fromDotNotation("1.3.6.1.5.5.7.1.1")

    /** OID for OCSP access method: 1.3.6.1.5.5.7.48.1 */
    val OCSP_METHOD_OID: Oid = Oid.fromDotNotation("1.3.6.1.5.5.7.48.1")

    /**
     * Extract the OCSP responder URL from a DER-encoded leaf certificate.
     * Returns null if no AIA extension or no OCSP responder is found.
     */
    fun extractOcspResponderUrl(leafCertDer: ByteArray): String? {
        // 1. Parse certificate, get extensions
        // 2. Find AIA extension by OID
        // 3. Parse AIA sequence, look for AccessDescription with OCSP method OID
        // 4. Extract the accessLocation (GeneralName, tag [6] = uniformResourceIdentifier)
        // 5. Decode as IA5String (UTF-8/ASCII URL)
    }
}
```

- **Complexity**: Medium
- **Dependencies**: None (uses existing `CertificateParser`, `Asn1Parser`, `Oid`, `CertificateExtension`)
- **Acceptance criteria**: Given a real certificate with AIA extension, correctly extracts the OCSP responder URL. Returns `null` for certs without AIA.

### Task 2.3: Create OCSP request builder

**File**: `seal-core/src/commonMain/kotlin/com/jermey/seal/core/ocsp/OcspRequestBuilder.kt` (new)

Builds a DER-encoded OCSP request per RFC 6960.

OCSP request structure:
```
OCSPRequest ::= SEQUENCE {
    tbsRequest TBSRequest
}
TBSRequest ::= SEQUENCE {
    version    [0] EXPLICIT Version DEFAULT v1,
    requestList SEQUENCE OF Request
}
Request ::= SEQUENCE {
    reqCert CertID
}
CertID ::= SEQUENCE {
    hashAlgorithm  AlgorithmIdentifier,  -- SHA-1 or SHA-256
    issuerNameHash OCTET STRING,
    issuerKeyHash  OCTET STRING,
    serialNumber   INTEGER
}
```

```kotlin
package com.jermey.seal.core.ocsp

/**
 * Result of building an OCSP request.
 * @property requestBytes DER-encoded OCSP request
 * @property nonce The nonce included in the request, null if nonce was disabled
 */
data class OcspRequest(
    val requestBytes: ByteArray,
    val nonce: ByteArray?,
)

/**
 * Builds DER-encoded OCSP requests per RFC 6960.
 */
internal object OcspRequestBuilder {
    fun buildRequest(
        leafCertDer: ByteArray,
        issuerCertDer: ByteArray,
        sha1Hash: (ByteArray) -> ByteArray,
        includeNonce: Boolean = true,
    ): OcspRequest {
        // 1. Parse leaf cert → extract serialNumber
        // 2. Parse issuer cert → extract subject name (DER) and subjectPublicKeyInfo
        // 3. Hash issuer name with SHA-1 → issuerNameHash
        // 4. Hash issuer public key (raw bits from SPKI) with SHA-1 → issuerKeyHash
        // 5. Build CertID SEQUENCE
        // 6. Wrap in Request → TBSRequest → OCSPRequest
        // 7. If includeNonce, generate random 16-byte nonce, add as request extension
        //    (OID 1.3.6.1.5.5.7.48.1.2)
        // 8. DER-encode and return OcspRequest with requestBytes and nonce
    }
}
```

**Note**: SHA-1 hashing for CertID requires a platform-provided hash function. Since `OcspRequestBuilder` lives in `commonMain`, it takes a `sha1Hash` function parameter. The `OcspVerifier` (and downstream callers in jvmSharedMain) will supply `MessageDigest.getInstance("SHA-1")::digest`.

- **Complexity**: Large
- **Dependencies**: Task 2.1 (Asn1Encoder)
- **Acceptance criteria**: Produces a valid OCSP request that a real OCSP responder can process. Can verify by decoding the output with `Asn1Parser` and checking structure matches RFC 6960. When `includeNonce` is true, the request includes a nonce extension with a 16-byte random value.

### Task 2.4: Add OCSP response status parsing for revocation checking

**File to modify**: Existing OCSP response parsing code (or extend `OcspResponseValidator`)

Add the ability to parse:
- OCSP response status (successful, malformedRequest, internalError, tryLater, sigRequired, unauthorized)
- Certificate status within BasicOCSPResponse: good `[0]`, revoked `[1]`, unknown `[2]`
- Revocation info from revoked status: revocation time, `RevocationReason` extraction from `CRLReason` extension
- `thisUpdate` and `nextUpdate` timestamps from `SingleResponse`

```
SingleResponse ::= SEQUENCE {
    certID       CertID,
    certStatus   CertStatus,
    thisUpdate   GeneralizedTime,
    nextUpdate   [0] EXPLICIT GeneralizedTime OPTIONAL,
    ...
}
CertStatus ::= CHOICE {
    good    [0] IMPLICIT NULL,
    revoked [1] IMPLICIT RevokedInfo,
    unknown [2] IMPLICIT UnknownInfo
}
RevokedInfo ::= SEQUENCE {
    revocationTime    GeneralizedTime,
    revocationReason  [0] EXPLICIT CRLReason OPTIONAL
}
```

- **Complexity**: Medium
- **Dependencies**: Uses existing ASN.1 parser
- **Acceptance criteria**: Can correctly distinguish good/revoked/unknown status. Extracts revocation time and reason from revoked responses. Extracts `thisUpdate`/`nextUpdate` timestamps.

### Task 2.5: Investigate and fix OcspResponseParser bug

**File**: Find and review `OcspResponseParser` in commonMain

The existing `OcspResponseParser.collectScts()` may have a bug where it passes raw OCSP response bytes directly to `SctListParser.parse()`, which expects SCT list bytes (not a full OCSP response). This task investigates and fixes the issue.

**Steps**:
1. Locate `OcspResponseParser` and read the `collectScts()` method
2. Trace the bytes passed to `SctListParser.parse()` — confirm whether they are the raw OCSP response or the extracted SCT list extension value
3. If confirmed as a bug: extract the SCT list extension bytes (OID `1.3.6.1.4.1.11129.2.4.5`) from the OCSP response before passing to `SctListParser.parse()`
4. Add/update unit tests to verify correct SCT extraction from OCSP responses

- **Complexity**: Small
- **Dependencies**: None
- **Acceptance criteria**: `OcspResponseParser.collectScts()` correctly extracts SCT list bytes from the OCSP response extension before passing to `SctListParser.parse()`. Unit tests verify correct parsing.

---

## Phase 3: OCSP Cache Infrastructure

**Goal**: Create a caching layer for OCSP responses, keyed by certificate identity, with configurable in-memory and disk persistence. Cache is shared across all OCSP modes (standalone + fallback).

### Task 3.1: Define `OcspCache` interface and `CachedOcspResponse` model

**File**: `seal-core/src/commonMain/kotlin/com/jermey/seal/core/ocsp/OcspCache.kt` (new)

```kotlin
package com.jermey.seal.core.ocsp

import kotlinx.datetime.Instant

/**
 * Cache key for OCSP responses, derived from the certificate's identity.
 * Uses the SHA-256 hash of the leaf certificate's DER encoding for uniqueness.
 */
public class OcspCacheKey(public val certHash: String) {
    override fun equals(other: Any?): Boolean =
        other is OcspCacheKey && certHash == other.certHash
    override fun hashCode(): Int = certHash.hashCode()
    override fun toString(): String = "OcspCacheKey($certHash)"
}

/**
 * A cached OCSP response with metadata.
 */
public class CachedOcspResponse(
    /** Raw DER-encoded OCSP response bytes. */
    public val responseBytes: ByteArray,
    /** When this response was fetched/cached. */
    public val fetchedAt: Instant,
)

/**
 * Cache interface for storing OCSP responses.
 */
public interface OcspCache {
    /** Retrieve a cached OCSP response, or null if not cached or expired. */
    public suspend fun get(key: OcspCacheKey): CachedOcspResponse?

    /** Store an OCSP response in the cache. */
    public suspend fun put(key: OcspCacheKey, response: CachedOcspResponse)

    /** Clear all cached responses. */
    public suspend fun clear()
}
```

- **Complexity**: Small
- **Dependencies**: None
- **Acceptance criteria**: Interface compiles with `explicitApi()`, models are usable

### Task 3.2: Create `InMemoryOcspCache`

**File**: `seal-core/src/commonMain/kotlin/com/jermey/seal/core/ocsp/InMemoryOcspCache.kt` (new)

```kotlin
package com.jermey.seal.core.ocsp

import kotlin.time.Duration
import kotlinx.datetime.Clock

/**
 * In-memory OCSP response cache with TTL-based expiration.
 */
internal class InMemoryOcspCache(
    private val ttl: Duration,
    private val clock: Clock = Clock.System,
) : OcspCache {
    private val mutex = kotlinx.coroutines.sync.Mutex()
    private val cache = mutableMapOf<OcspCacheKey, CachedOcspResponse>()

    override suspend fun get(key: OcspCacheKey): CachedOcspResponse? = mutex.withLock {
        val entry = cache[key] ?: return@withLock null
        val age = clock.now() - entry.fetchedAt
        if (age > ttl) {
            cache.remove(key)
            return@withLock null
        }
        entry
    }

    override suspend fun put(key: OcspCacheKey, response: CachedOcspResponse) = mutex.withLock {
        cache[key] = response
    }

    override suspend fun clear() = mutex.withLock {
        cache.clear()
    }
}
```

- **Complexity**: Small
- **Dependencies**: Task 3.1
- **Thread safety**: Uses `kotlinx.coroutines.sync.Mutex` to guard all map access (`get()`, `put()`, `clear()`), ensuring safe concurrent access across all KMP targets.
- **Acceptance criteria**: Entries expire after TTL. Get returns null for expired/missing entries. Concurrent access is thread-safe.

### Task 3.3: Create `AndroidDiskOcspCache`

**File**: `seal-core/src/androidMain/kotlin/com/jermey/seal/core/ocsp/AndroidDiskOcspCache.kt` (new)

Follows the same pattern as `AndroidDiskLogListCache` — stores files in a `ct-ocsp-cache/` subdirectory.

```kotlin
package com.jermey.seal.core.ocsp

import java.io.File
import kotlin.time.Duration
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant

/**
 * Disk-based OCSP response cache for Android.
 * Each cached response is stored as a pair of files:
 * - `{certHash}.der` — raw OCSP response bytes
 * - `{certHash}.meta` — metadata (fetchedAt timestamp)
 */
internal class AndroidDiskOcspCache(
    cacheDir: File,
    private val ttl: Duration,
    private val clock: Clock = Clock.System,
) : OcspCache {
    private val cacheDirectory = File(cacheDir, "ct-ocsp-cache")

    override suspend fun get(key: OcspCacheKey): CachedOcspResponse? { /* ... */ }
    override suspend fun put(key: OcspCacheKey, response: CachedOcspResponse) { /* ... */ }
    override suspend fun clear() { /* ... */ }
}
```

- **Complexity**: Medium
- **Dependencies**: Task 3.1
- **Acceptance criteria**: Persists across process restarts. TTL-based expiration. Silently handles I/O errors.

### Task 3.4: Create `CompositeOcspCache`

**File**: `seal-core/src/commonMain/kotlin/com/jermey/seal/core/ocsp/CompositeOcspCache.kt` (new)

Chains in-memory and disk caches (read-through, write-through).

```kotlin
package com.jermey.seal.core.ocsp

/**
 * Composite cache that checks memory first, then disk.
 * Writes go to both layers.
 */
internal class CompositeOcspCache(
    private val memoryCache: OcspCache?,
    private val diskCache: OcspCache?,
) : OcspCache {
    override suspend fun get(key: OcspCacheKey): CachedOcspResponse? {
        // Try memory first
        memoryCache?.get(key)?.let { return it }
        // Try disk, promote to memory on hit
        diskCache?.get(key)?.let { response ->
            memoryCache?.put(key, response)
            return response
        }
        return null
    }

    override suspend fun put(key: OcspCacheKey, response: CachedOcspResponse) {
        memoryCache?.put(key, response)
        diskCache?.put(key, response)
    }

    override suspend fun clear() {
        memoryCache?.clear()
        diskCache?.clear()
    }
}
```

- **Complexity**: Small
- **Dependencies**: Tasks 3.1–3.3, 3.5
- **Acceptance criteria**: Memory-first reads. Write-through to both layers. Handles null layers gracefully.

### Task 3.5: Create `JvmDiskOcspCache`

**File**: `seal-core/src/jvmMain/kotlin/com/jermey/seal/core/ocsp/JvmDiskOcspCache.kt` (new)

Disk-based OCSP cache for JVM Desktop. Similar to `AndroidDiskOcspCache` but uses standard JVM file I/O without any Android `Context` dependency.

```kotlin
package com.jermey.seal.core.ocsp

import java.io.File
import kotlin.time.Duration
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant

/**
 * Disk-based OCSP response cache for JVM Desktop.
 * Uses system temp directory or a configurable directory.
 * Each cached response is stored as a pair of files:
 * - `{certHash}.der` — raw OCSP response bytes
 * - `{certHash}.meta` — metadata (fetchedAt timestamp)
 */
internal class JvmDiskOcspCache(
    cacheDir: File = File(System.getProperty("java.io.tmpdir"), "seal-ocsp-cache"),
    private val ttl: Duration,
    private val clock: Clock = Clock.System,
) : OcspCache {
    private val cacheDirectory = cacheDir

    override suspend fun get(key: OcspCacheKey): CachedOcspResponse? { /* ... */ }
    override suspend fun put(key: OcspCacheKey, response: CachedOcspResponse) { /* ... */ }
    override suspend fun clear() { /* ... */ }
}
```

- **Complexity**: Small
- **Dependencies**: Task 3.1 (OcspCache interface)
- **Acceptance criteria**: Persists across process restarts. TTL-based expiration. Silently handles I/O errors. Uses system temp dir by default, configurable via constructor.

---

## Phase 4: OCSP HTTP Fetcher

**Goal**: Create the HTTP client that makes active OCSP requests to a CA's OCSP responder using OkHttp. Shared between standalone and fallback modes.

### Task 4.1: Define `OcspFetcher` interface

**File**: `seal-core/src/commonMain/kotlin/com/jermey/seal/core/ocsp/OcspFetcher.kt` (new)

```kotlin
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
```

- **Complexity**: Small
- **Dependencies**: None
- **Acceptance criteria**: Interface compiles with `explicitApi()`

### Task 4.2: Create `OkHttpOcspFetcher` implementation

**File**: `seal-core/src/jvmSharedMain/kotlin/com/jermey/seal/jvm/ocsp/OkHttpOcspFetcher.kt` (new)

```kotlin
package com.jermey.seal.jvm.ocsp

import com.jermey.seal.core.ocsp.OcspFetcher
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import kotlin.time.Duration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * OkHttp-based OCSP fetcher. Uses HTTP POST with content type
 * `application/ocsp-request` per RFC 6960 §A.1.
 */
internal class OkHttpOcspFetcher(
    connectTimeout: Duration,
    readTimeout: Duration,
) : OcspFetcher {
    private val client = OkHttpClient.Builder()
        .connectTimeout(connectTimeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)
        .readTimeout(readTimeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)
        .followRedirects(true)
        .build()

    override suspend fun fetch(responderUrl: String, requestBytes: ByteArray): ByteArray? {
        return withContext(Dispatchers.IO) {
            try {
                val mediaType = "application/ocsp-request".toMediaType()
                val request = Request.Builder()
                    .url(responderUrl)
                    .post(requestBytes.toRequestBody(mediaType))
                    .header("Accept", "application/ocsp-response")
                    .build()
                val response = client.newCall(request).execute()
                if (response.isSuccessful) {
                    response.body?.bytes()
                } else {
                    null
                }
            } catch (_: Exception) {
                null
            }
        }
    }
}
```

**Important**: The `OkHttpClient` created here is a **separate** instance with its own timeout configuration — it must NOT reuse the app's OkHttp client which might have CT interceptors attached (infinite loop risk).

- **Complexity**: Medium
- **Dependencies**: Task 4.1
- **Acceptance criteria**: Sends HTTP POST with correct content type. Respects timeouts. Returns null on any error. Does not propagate exceptions.

---

## Phase 5: Core OCSP Verification

**Goal**: Build the core OCSP verification engine (`OcspVerifier`) that supports both standalone use and CT fallback integration. This is a significant expansion from the original plan.

### Task 5.1: Create `OcspResponseValidator`

**File**: `seal-core/src/commonMain/kotlin/com/jermey/seal/core/ocsp/OcspResponseValidator.kt` (new)

Validates an OCSP response before extracting SCTs from it. Now returns richer results including revocation info and timestamps for standalone use.

```kotlin
package com.jermey.seal.core.ocsp

import com.jermey.seal.core.asn1.Asn1Parser
import com.jermey.seal.core.model.CertStatus
import com.jermey.seal.core.model.RevocationReason

/**
 * Result of validating an OCSP response.
 */
internal sealed class OcspValidationResult {
    /** Response is valid and cert status is "good". */
    data class Valid(
        val responseBytes: ByteArray,
        val thisUpdate: Long,
        val nextUpdate: Long?,
    ) : OcspValidationResult()

    /** Response indicates the certificate is revoked. */
    data class Revoked(
        val revocationTime: Long,
        val reason: RevocationReason?,
    ) : OcspValidationResult()

    /** Certificate status is "unknown". */
    data object Unknown : OcspValidationResult()

    /** Response is malformed or has an error status. */
    data class Error(val reason: String) : OcspValidationResult()
}

/**
 * Validates OCSP response status and certificate status per RFC 6960.
 *
 * OCSP response status codes:
 * - 0 = successful
 * - 1 = malformedRequest
 * - 2 = internalError
 * - 3 = tryLater
 * - 5 = sigRequired
 * - 6 = unauthorized
 *
 * Certificate status (inside BasicOCSPResponse):
 * - [0] = good
 * - [1] = revoked (includes revocation time + optional reason)
 * - [2] = unknown
 */
internal object OcspResponseValidator {
    fun validate(responseBytes: ByteArray, expectedNonce: ByteArray? = null): OcspValidationResult {
        // 1. Parse outer OCSPResponse
        // 2. Check responseStatus enumerated value (must be 0 = successful)
        // 3. Parse BasicOCSPResponse from responseBytes
        // 4. Find SingleResponse for our cert
        // 5. Extract thisUpdate and nextUpdate timestamps
        // 6. Check certStatus: [0]=good, [1]=revoked, [2]=unknown
        // 7. If revoked: extract revocationTime and optional RevocationReason from CRLReason
        // 8. If expectedNonce provided: extract nonce from response extensions
        //    - Nonce absent from response → OK (many responders ignore nonces)
        //    - Nonce present but doesn't match → log warning (do NOT fail)
        // 9. Return appropriate result
    }
}
```

- **Complexity**: Medium
- **Dependencies**: Task 2.4 (OCSP response status parsing)
- **Acceptance criteria**: Correctly identifies successful/good, revoked (with time/reason), unknown, and error responses. Handles malformed responses gracefully. Optional nonce validation: does NOT fail if nonce is absent from response; logs a warning if nonce is present but doesn't match.

### Task 5.2a: Create `OcspVerifier` — reusable core OCSP engine

**File**: `seal-core/src/commonMain/kotlin/com/jermey/seal/core/ocsp/OcspVerifier.kt` (new)

The reusable core engine that performs the full OCSP verification flow. Used by both the standalone `OcspInterceptor` and the CT `OcspFallbackOrchestrator`.

```kotlin
package com.jermey.seal.core.ocsp

import com.jermey.seal.core.config.OcspConfiguration
import com.jermey.seal.core.model.OcspVerificationResult
import com.jermey.seal.core.model.CertStatus
import com.jermey.seal.core.model.RevocationReason
import com.jermey.seal.core.parser.OcspResponseParser
import com.jermey.seal.core.x509.AiaExtensionParser
import kotlinx.datetime.Clock

/**
 * Core OCSP verification engine. Combines:
 * AIA lookup → cache check → OCSP request build → fetch → validate → extract SCTs.
 *
 * Used by both [OcspFallbackOrchestrator] (CT fallback mode) and
 * standalone [OcspInterceptor] / Ktor plugin.
 */
internal class OcspVerifier(
    private val config: OcspConfiguration,
    private val fetcher: OcspFetcher?,
    private val cache: OcspCache?,
    /** Platform-provided SHA-1 hash function for OCSP request building. */
    private val sha1Hash: (ByteArray) -> ByteArray,
    private val clock: Clock = Clock.System,
) {
    /**
     * Perform OCSP verification for the given certificate.
     *
     * @param leafCertDer DER-encoded leaf certificate
     * @param issuerCertDer DER-encoded issuer certificate
     * @return [OcspVerificationResult] describing the outcome
     */
    suspend fun verify(
        leafCertDer: ByteArray,
        issuerCertDer: ByteArray,
    ): OcspVerificationResult {
        // 1. Generate cache key from leaf cert hash
        val cacheKey = generateCacheKey(leafCertDer)

        // 2. Check cache
        val cached = cache?.get(cacheKey)
        if (cached != null) {
            return processOcspResponse(cached.responseBytes)
        }

        // 3. Extract OCSP responder URL from AIA extension
        val responderUrl = AiaExtensionParser.extractOcspResponderUrl(leafCertDer)
            ?: return OcspVerificationResult.Error("No OCSP responder URL in certificate AIA extension")

        // 4. Build OCSP request (with optional nonce)
        val ocspRequest = OcspRequestBuilder.buildRequest(
            leafCertDer, issuerCertDer, sha1Hash, config.includeNonce
        )

        // 5. Fetch OCSP response
        val responseBytes = fetcher?.fetch(responderUrl, ocspRequest.requestBytes)
            ?: return OcspVerificationResult.Error("OCSP fetch failed or fetcher not available")

        // 6. Validate response (with optional nonce verification)
        val validationResult = OcspResponseValidator.validate(
            responseBytes, expectedNonce = ocspRequest.nonce
        )
        when (validationResult) {
            is OcspValidationResult.Revoked -> return OcspVerificationResult.Revoked(
                revocationTime = validationResult.revocationTime,
                reason = validationResult.reason,
            )
            is OcspValidationResult.Error -> return OcspVerificationResult.Error(validationResult.reason)
            is OcspValidationResult.Unknown -> return OcspVerificationResult.Valid(
                certStatus = CertStatus.UNKNOWN,
                scts = emptyList(),
                thisUpdate = 0L,
                nextUpdate = null,
            )
            is OcspValidationResult.Valid -> { /* continue */ }
        }

        // 7. Cache the valid response
        cache?.put(cacheKey, CachedOcspResponse(
            responseBytes = responseBytes,
            fetchedAt = clock.now(),
        ))

        // 8. Extract SCTs and return result
        return processOcspResponse(responseBytes, validationResult as OcspValidationResult.Valid)
    }

    private fun processOcspResponse(
        responseBytes: ByteArray,
        validResult: OcspValidationResult.Valid? = null,
    ): OcspVerificationResult {
        val scts = if (config.extractScts) {
            OcspResponseParser.extractScts(responseBytes)
        } else {
            emptyList()
        }
        return OcspVerificationResult.Valid(
            certStatus = CertStatus.GOOD,
            scts = scts,
            thisUpdate = validResult?.thisUpdate ?: 0L,
            nextUpdate = validResult?.nextUpdate,
        )
    }

    private fun generateCacheKey(certDer: ByteArray): OcspCacheKey {
        val hash = sha1Hash(certDer)
        val hex = hash.joinToString("") { "%02x".format(it) }
        return OcspCacheKey(hex)
    }
}
```

- **Complexity**: Large
- **Dependencies**: Tasks 2.2, 2.3, 3.1–3.4, 4.1, 5.1
- **Acceptance criteria**: Full OCSP verification flow works end-to-end. Cache hits skip network. Failed fetches return `Error`. Revoked certs return `Revoked`. Usable by both standalone interceptor and fallback orchestrator.

### Task 5.2b: Create `OcspFallbackOrchestrator`

**File**: `seal-core/src/commonMain/kotlin/com/jermey/seal/core/ocsp/OcspFallbackOrchestrator.kt` (new)

Thin wrapper over `OcspVerifier` that handles CT-specific concerns: SCT merging, re-evaluation, and failure policy. Coordinates the entire OCSP fallback flow.

```kotlin
package com.jermey.seal.core.ocsp

import com.jermey.seal.core.config.OcspFallbackConfiguration
import com.jermey.seal.core.model.SignedCertificateTimestamp
import com.jermey.seal.core.parser.OcspResponseParser
import com.jermey.seal.core.x509.AiaExtensionParser

/**
 * Orchestrates the OCSP fallback: AIA lookup → cache check → OCSP request → 
 * response validation → SCT extraction.
 */
internal class OcspFallbackOrchestrator(
    private val config: OcspFallbackConfiguration,
    private val verifier: OcspVerifier,
) {
    /**
     * Sealed result type for the fallback attempt.
     */
    sealed class FallbackResult {
        /** OCSP fallback produced additional SCTs. */
        data class SctsFound(val scts: List<SignedCertificateTimestamp>) : FallbackResult()
        /** OCSP response was valid but contained no SCTs. */
        data object NoSctsInResponse : FallbackResult()
        /** Certificate was found to be revoked via OCSP. */
        data object CertificateRevoked : FallbackResult()
        /** OCSP fallback failed (network error, no AIA, etc.). */
        data class Failed(val reason: String) : FallbackResult()
        /** OCSP fallback is disabled. */
        data object Disabled : FallbackResult()
    }

    /**
     * Attempt to retrieve additional SCTs via OCSP fallback.
     *
     * @param leafCertDer DER-encoded leaf certificate
     * @param issuerCertDer DER-encoded issuer certificate (may be null)
     * @return FallbackResult describing the outcome
     */
    /**
     * Attempt to retrieve additional SCTs via OCSP fallback.
     * Delegates OCSP verification to [OcspVerifier] and handles CT-specific
     * concerns (SCT merging, result mapping).
     *
     * @param leafCertDer DER-encoded leaf certificate
     * @param issuerCertDer DER-encoded issuer certificate (may be null)
     * @return FallbackResult describing the outcome
     */
    suspend fun attemptFallback(
        leafCertDer: ByteArray,
        issuerCertDer: ByteArray?,
    ): FallbackResult {
        if (!config.enabled) return FallbackResult.Disabled
        if (issuerCertDer == null) return FallbackResult.Failed("No issuer certificate available")

        // Delegate full OCSP verification to the reusable OcspVerifier
        return when (val result = verifier.verify(leafCertDer, issuerCertDer)) {
            is OcspVerificationResult.Revoked -> FallbackResult.CertificateRevoked
            is OcspVerificationResult.Error -> FallbackResult.Failed(result.message)
            is OcspVerificationResult.Valid -> {
                if (result.scts.isNotEmpty()) {
                    FallbackResult.SctsFound(result.scts)
                } else {
                    FallbackResult.NoSctsInResponse
                }
            }
        }
    }
}
```

- **Complexity**: Medium (reduced from Large — verification logic now in `OcspVerifier`)
- **Dependencies**: Task 5.2a (`OcspVerifier`)
- **Acceptance criteria**: Delegates to `OcspVerifier` for OCSP flow. Maps `OcspVerificationResult` to CT-specific `FallbackResult`. Disabled config returns `Disabled`. Revoked certs return `CertificateRevoked`. SCTs extracted and passed through.

### Task 5.3: Add new `VerificationResult` subtypes

**File to modify**: `seal-core/src/commonMain/kotlin/com/jermey/seal/core/model/VerificationResult.kt`

Add to `VerificationResult.Success`:

```kotlin
/** CT policy satisfied after OCSP fallback provided additional SCTs. */
public data class OcspFallbackVerified(
    public val validScts: List<SctVerificationResult.Valid>,
    public val ocspSctsCount: Int,
) : Success()
```

Add to `VerificationResult.Failure`:

```kotlin
/** Certificate is revoked according to OCSP response. */
public data object CertificateRevoked : Failure()
```

- **Complexity**: Small
- **Dependencies**: None
- **Acceptance criteria**: New sealed subtypes compile. Existing pattern matches in interceptor/trust manager handle new types (need to add branches to when-expressions in logging).

### Task 5.4: Integrate OCSP fallback into `CertificateTransparencyVerifier`

**File to modify**: `seal-core/src/commonMain/kotlin/com/jermey/seal/core/verification/CertificateTransparencyVerifier.kt`

**Changes**:

1. **Constructor**: Accept an optional `OcspFallbackOrchestrator`:
   ```kotlin
   public class CertificateTransparencyVerifier internal constructor(
       private val cryptoVerifier: CryptoVerifier,
       private val logListService: LogListService,
       private val policy: CTPolicy,
       private val ocspFallbackOrchestrator: OcspFallbackOrchestrator? = null,
   )
   ```

2. **`verify()` method**: After the policy evaluation (Step 5) produces a `Failure` result, insert:
   ```kotlin
   // Step 6: OCSP fallback (if enabled and policy check failed)
   if (result is VerificationResult.Failure && ocspFallbackOrchestrator != null) {
       val fallbackResult = ocspFallbackOrchestrator.attemptFallback(leafCertDer, issuerCertDer)
       when (fallbackResult) {
           is OcspFallbackOrchestrator.FallbackResult.SctsFound -> {
               // Merge OCSP SCTs with existing SCTs and re-evaluate
               val mergedScts = allScts + fallbackResult.scts
               val mergedResults = mergedScts.map { sct ->
                   verifySct(sct, logServersByLogId, leafCertDer, issuerCertDer)
               }
               val mergedPolicyResult = policy.evaluate(certificateLifetimeDays, mergedResults)
               if (mergedPolicyResult is VerificationResult.Success.Trusted) {
                   return VerificationResult.Success.OcspFallbackVerified(
                       validScts = mergedResults.filterIsInstance<SctVerificationResult.Valid>(),
                       ocspSctsCount = fallbackResult.scts.size,
                   )
               }
               // Still failed even with OCSP SCTs — fall through to failure handling
           }
           is OcspFallbackOrchestrator.FallbackResult.CertificateRevoked -> {
               return VerificationResult.Failure.CertificateRevoked
           }
           // NoSctsInResponse, Failed, Disabled — fall through
           else -> { /* no-op */ }
       }
   }
   ```

3. **Also handle the `NoScts` early return**: When `allScts.isEmpty()`, instead of immediately returning `NoScts`, attempt OCSP fallback first:
   ```kotlin
   if (allScts.isEmpty()) {
       if (ocspFallbackOrchestrator != null) {
           // Try OCSP fallback before giving up
           val fallbackResult = ocspFallbackOrchestrator.attemptFallback(leafCertDer, issuerCertDer)
           // ... similar handling as above
       }
       return VerificationResult.Failure.NoScts
   }
   ```

- **Complexity**: Large
- **Dependencies**: Tasks 5.2, 5.3
- **Acceptance criteria**: OCSP fallback triggered only when verification fails. Merged SCTs re-evaluated by existing policy. New result types returned correctly. Existing behavior unchanged when OCSP fallback is null/disabled.

### Task 5.5: Wire up `OcspFallbackOrchestrator` in entry points

**Files to modify**:
- `seal-core/src/jvmSharedMain/kotlin/com/jermey/seal/jvm/okhttp/CertificateTransparencyInterceptor.kt`
- `seal-core/src/jvmSharedMain/kotlin/com/jermey/seal/jvm/trust/CTTrustManager.kt`

**Changes to `CertificateTransparencyInterceptor`**:

In the `verifier` property initialization, construct `OcspFallbackOrchestrator` from `configuration.ocspFallback` and pass it to `CertificateTransparencyVerifier`:

```kotlin
private val ocspFallbackOrchestrator: OcspFallbackOrchestrator? = run {
    val ocspConfig = configuration.ocspFallback
    if (!ocspConfig.enabled) return@run null

    val cache = buildOcspCache(ocspConfig)
    val fetcher = OkHttpOcspFetcher(ocspConfig.connectTimeout, ocspConfig.readTimeout)

    val verifier = OcspVerifier(
        config = ocspConfig.ocspConfig,
        fetcher = fetcher,
        cache = cache,
        sha1Hash = { bytes -> java.security.MessageDigest.getInstance("SHA-1").digest(bytes) },
    )

    OcspFallbackOrchestrator(
        config = ocspConfig,
        verifier = verifier,
    )
}

private val verifier = CertificateTransparencyVerifier(
    cryptoVerifier = ...,
    logListService = ...,
    policy = configuration.policy,
    ocspFallbackOrchestrator = ocspFallbackOrchestrator,
)
```

Also update the when-expression for result logging to handle new result types (`OcspFallbackVerified`, `CertificateRevoked`).

**Changes to `CTTrustManager`**: Same pattern — construct orchestrator from config and pass to verifier.

- **Complexity**: Medium
- **Dependencies**: Tasks 1.4, 4.2, 5.4
- **Acceptance criteria**: End-to-end flow works through OkHttp interceptor. Configuration is respected. Cache is constructed from config flags.

### Task 5.6: Handle `OcspFailurePolicy` in the interceptor/trust manager

**Files to modify**: Same as Task 5.5

When OCSP fallback is enabled but fails, the `OcspFailurePolicy` determines the final behavior:

```kotlin
// After OCSP fallback produces a Failed/NoSctsInResponse result:
val shouldFail = when (configuration.ocspFallback.failurePolicy) {
    OcspFailurePolicy.STRICT -> true
    OcspFailurePolicy.LENIENT -> false
    OcspFailurePolicy.FOLLOW_FAIL_ON_ERROR -> configuration.failOnError
}
```

This logic should be in the verifier's `verify()` method, or more precisely, the decision of whether the failure policy promotes a failure to a pass should be in the verifier. The interceptor/trust manager already handles `VerificationResult.Failure` + `failOnError`.

**Recommended approach**: Keep failure policy handling in the verifier. If policy is `LENIENT` and OCSP fallback failed, return a new success type like `VerificationResult.Success.OcspFallbackLenient` to distinguish it from a true CT pass.

- **Complexity**: Small
- **Dependencies**: Task 5.5
- **Acceptance criteria**: `STRICT` causes verification failure. `LENIENT` causes pass-through. `FOLLOW_FAIL_ON_ERROR` delegates to the top-level `failOnError`.

### Task 5.7: Create standalone `OcspInterceptor` (OkHttp)

**File**: `seal-core/src/jvmSharedMain/kotlin/com/jermey/seal/jvm/ocsp/OcspInterceptor.kt` (new)

Standalone OkHttp interceptor for OCSP verification, separate from `CertificateTransparencyInterceptor`. Follows the same pattern as the CT interceptor.

```kotlin
package com.jermey.seal.jvm.ocsp

import com.jermey.seal.core.config.OcspConfiguration
import com.jermey.seal.core.model.OcspVerificationResult
import com.jermey.seal.core.ocsp.OcspVerifier
import com.jermey.seal.core.ocsp.CompositeOcspCache
import com.jermey.seal.core.ocsp.InMemoryOcspCache
import okhttp3.Interceptor
import okhttp3.Response
import java.util.logging.Logger

/**
 * OkHttp interceptor for standalone OCSP verification.
 * Performs OCSP revocation checking and optional SCT extraction
 * independently of Certificate Transparency verification.
 *
 * Usage:
 * ```kotlin
 * val client = OkHttpClient.Builder()
 *     .addNetworkInterceptor(ocspInterceptor {
 *         enabled = true
 *         checkRevocation = true
 *     })
 *     .build()
 * ```
 */
internal class OcspInterceptor(
    private val configuration: OcspConfiguration,
) : Interceptor {
    private val logger = Logger.getLogger("OcspInterceptor")

    private val verifier: OcspVerifier = run {
        val cache = buildOcspCache(configuration)
        val fetcher = OkHttpOcspFetcher(
            connectTimeout = configuration.activeRequests.connectTimeout,
            readTimeout = configuration.activeRequests.readTimeout,
        )
        OcspVerifier(
            config = configuration,
            fetcher = fetcher,
            cache = cache,
            sha1Hash = { bytes -> java.security.MessageDigest.getInstance("SHA-1").digest(bytes) },
        )
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)

        if (!configuration.enabled) return response

        val host = request.url.host

        // Extract certificate chain from TLS handshake
        val connection = chain.connection() ?: return response
        val peerCertificates = connection.handshake()?.peerCertificates
            ?: return response
        if (peerCertificates.size < 2) return response

        val leafCertDer = peerCertificates[0].encoded
        val issuerCertDer = peerCertificates[1].encoded

        // Run OCSP verification (blocking on I/O dispatcher internally)
        val result = kotlinx.coroutines.runBlocking {
            verifier.verify(leafCertDer, issuerCertDer)
        }

        // Handle result
        when (result) {
            is OcspVerificationResult.Valid -> {
                logger.info("OCSP verification passed for $host " +
                    "(status=${result.certStatus}, scts=${result.scts.size})")
            }
            is OcspVerificationResult.Revoked -> {
                logger.warning("OCSP: certificate revoked for $host " +
                    "(time=${result.revocationTime}, reason=${result.reason})")
                if (configuration.failOnError) {
                    response.close()
                    throw javax.net.ssl.SSLPeerUnverifiedException(
                        "Certificate revoked for $host"
                    )
                }
            }
            is OcspVerificationResult.Error -> {
                logger.warning("OCSP verification error for $host: ${result.message}")
                if (configuration.failOnError) {
                    response.close()
                    throw javax.net.ssl.SSLPeerUnverifiedException(
                        "OCSP verification failed for $host: ${result.message}"
                    )
                }
            }
        }

        return response
    }

    private fun buildOcspCache(config: OcspConfiguration): CompositeOcspCache {
        val memoryCache = if (config.cache.inMemory) {
            InMemoryOcspCache(ttl = config.cache.ttl)
        } else null
        // Disk cache is wired per-platform in OcspDsl.kt
        return CompositeOcspCache(memoryCache = memoryCache, diskCache = null)
    }
}
```

- **Complexity**: Medium
- **Dependencies**: Tasks 1.4, 4.2, 5.2a
- **Acceptance criteria**: Implements OkHttp `Interceptor`. Uses `OcspVerifier` for verification. Handles all result types with appropriate logging. Respects `failOnError`. Same pattern as `CertificateTransparencyInterceptor`.

### Task 5.8: Create standalone OCSP DSL functions

**File**: `seal-core/src/jvmSharedMain/kotlin/com/jermey/seal/jvm/ocsp/OcspDsl.kt` (new)

Top-level DSL functions for creating standalone OCSP interceptors, matching the existing `certificateTransparencyInterceptor {}` and `installCertificateTransparency {}` pattern.

```kotlin
package com.jermey.seal.jvm.ocsp

import com.jermey.seal.core.config.OcspConfigurationBuilder
import okhttp3.OkHttpClient

/**
 * Create a standalone [OcspInterceptor] with DSL configuration.
 *
 * ```kotlin
 * val interceptor = ocspInterceptor {
 *     enabled = true
 *     checkRevocation = true
 *     extractScts = true
 *     failOnError = false
 *     activeRequests {
 *         connectTimeout = 5.seconds
 *         readTimeout = 10.seconds
 *     }
 *     cache {
 *         inMemory = true
 *         disk = true
 *         ttl = 24.hours
 *     }
 * }
 * ```
 */
public fun ocspInterceptor(
    block: OcspConfigurationBuilder.() -> Unit,
): OcspInterceptor {
    val config = OcspConfigurationBuilder().apply {
        // Default enabled=true for standalone use (user is explicitly
        // creating an OCSP interceptor, so they want it enabled)
        enabled = true
        block()
    }.build()
    return OcspInterceptor(config)
}

/**
 * Install a standalone OCSP verification interceptor on this [OkHttpClient.Builder].
 *
 * ```kotlin
 * val client = OkHttpClient.Builder()
 *     .installOcsp {
 *         checkRevocation = true
 *         failOnError = false
 *     }
 *     .build()
 * ```
 */
public fun OkHttpClient.Builder.installOcsp(
    block: OcspConfigurationBuilder.() -> Unit,
): OkHttpClient.Builder = addNetworkInterceptor(ocspInterceptor(block))
```

- **Complexity**: Small
- **Dependencies**: Tasks 1.4, 5.7
- **Acceptance criteria**: `ocspInterceptor {}` creates configured `OcspInterceptor` with `enabled = true` by default. `OkHttpClient.Builder.installOcsp {}` adds the interceptor as a network interceptor. Matches existing CT DSL patterns.

---

## Phase 6A: Ktor Plugin Integration

**Goal**: Create a standalone OCSP Ktor HttpClient plugin (`installOcsp {}`) and verify that the CT + OCSP fallback works through the existing Ktor CT plugin.

### Task 6A.1: Create `OcspVerificationPlugin` in seal-ktor

**File**: `seal-ktor/src/commonMain/kotlin/com/jermey/seal/ktor/OcspVerificationPlugin.kt` (new)

New Ktor HttpClient plugin for standalone OCSP verification, mirroring the existing `CertificateTransparency` plugin pattern.

```kotlin
package com.jermey.seal.ktor

import com.jermey.seal.core.config.OcspConfiguration
import com.jermey.seal.core.config.OcspConfigurationBuilder
import io.ktor.client.*
import io.ktor.client.plugins.*

/**
 * Ktor HttpClient plugin for standalone OCSP verification.
 *
 * Usage:
 * ```kotlin
 * val client = HttpClient {
 *     installOcsp {
 *         checkRevocation = true
 *         failOnError = false
 *     }
 * }
 * ```
 */
public val OcspVerification: ClientPlugin<OcspConfigurationBuilder> = createClientPlugin(
    name = "OcspVerification",
    createConfiguration = { OcspConfigurationBuilder().apply { enabled = true } },
) {
    val config = pluginConfig.build()
    installPlatformOcsp(config)
}

/**
 * Install standalone OCSP verification on this [HttpClient].
 */
public fun HttpClientConfig<*>.installOcsp(
    block: OcspConfigurationBuilder.() -> Unit = {},
) {
    install(OcspVerification) {
        enabled = true
        block()
    }
}
```

- **Complexity**: Medium
- **Dependencies**: Task 1.4, Task 5.7
- **Acceptance criteria**: Plugin installs correctly. Configuration DSL works. Delegates to platform-specific `installPlatformOcsp`. Matches `CertificateTransparency` plugin pattern.

### Task 6A.2: Create `expect`/`actual` `installPlatformOcsp` functions

**Files** (new):
- `seal-ktor/src/commonMain/kotlin/com/jermey/seal/ktor/PlatformOcsp.kt` — `internal expect fun installPlatformOcsp(config: OcspConfiguration)`
- `seal-ktor/src/androidMain/kotlin/com/jermey/seal/ktor/PlatformOcsp.android.kt` — delegates to OkHttp `OcspInterceptor` via engine config
- `seal-ktor/src/jvmMain/kotlin/com/jermey/seal/ktor/PlatformOcsp.jvm.kt` — delegates to OkHttp `OcspInterceptor` via engine config
- `seal-ktor/src/iosMain/kotlin/com/jermey/seal/ktor/PlatformOcsp.ios.kt` — no-op (iOS handles OCSP natively via SecTrust)
- `seal-ktor/src/wasmJsMain/kotlin/com/jermey/seal/ktor/PlatformOcsp.wasmJs.kt` — no-op (browser handles OCSP natively)

```kotlin
// commonMain
package com.jermey.seal.ktor

import com.jermey.seal.core.config.OcspConfiguration

internal expect fun installPlatformOcsp(config: OcspConfiguration)
```

```kotlin
// androidMain / jvmMain
package com.jermey.seal.ktor

import com.jermey.seal.core.config.OcspConfiguration
import com.jermey.seal.jvm.ocsp.OcspInterceptor

internal actual fun installPlatformOcsp(config: OcspConfiguration) {
    // Delegates to OkHttp OcspInterceptor via engine configuration
    // Similar to how installPlatformCt delegates to CertificateTransparencyInterceptor
}
```

```kotlin
// iosMain / wasmJsMain
package com.jermey.seal.ktor

import com.jermey.seal.core.config.OcspConfiguration

internal actual fun installPlatformOcsp(config: OcspConfiguration) {
    // No-op: platform handles OCSP natively
}
```

- **Complexity**: Medium
- **Dependencies**: Task 6A.1, Task 5.7
- **Acceptance criteria**: All 4 platform actuals compile. Android/JVM delegate to `OcspInterceptor`. iOS/wasmJs are no-ops.

### Task 6A.3: Verify CT + OCSP fallback works through Ktor CT plugin

**Scope**: Verification task (test + documentation)

The `ocspFallback {}` block was added to `CTConfigurationBuilder` in Task 1.6. The existing `CertificateTransparency` Ktor plugin uses `CTConfigurationBuilder` as its config type. On Android/JVM, `installPlatformCt` delegates to `CertificateTransparencyInterceptor`, which (after Task 5.5) wires up the `OcspFallbackOrchestrator`.

**Verify**:
1. `ocspFallback {}` DSL block compiles inside `installCertificateTransparency {}` in Ktor context
2. Configuration propagates through Ktor → `installPlatformCt` → OkHttp interceptor → verifier
3. OCSP fallback triggers when CT verification fails

**Add test**: `seal-ktor/src/jvmTest/kotlin/com/jermey/seal/ktor/OcspFallbackKtorTest.kt`

- **Complexity**: Small
- **Dependencies**: Tasks 1.6, 5.5, 6A.1
- **Acceptance criteria**: Integration test passes. `ocspFallback {}` config flows through Ktor CT plugin to the OkHttp interceptor.

---

## Phase 6: Testing

### Task 6.1: Unit tests for `Asn1Encoder`

**File**: `seal-core/src/commonTest/kotlin/com/jermey/seal/core/asn1/Asn1EncoderTest.kt` (new)

- Encode SEQUENCE, OID, INTEGER, OCTET STRING, NULL
- Roundtrip: encode → decode with `Asn1Parser` → assert equal
- Verify DER length encoding for short and long forms
- **Complexity**: Medium

### Task 6.2: Unit tests for `AiaExtensionParser`

**File**: `seal-core/src/commonTest/kotlin/com/jermey/seal/core/x509/AiaExtensionParserTest.kt` (new)

- Parse a real certificate with AIA extension → extract OCSP URL
- Parse a certificate without AIA extension → return null
- Parse a certificate with AIA but no OCSP method → return null
- Use hex-encoded test certificate data
- **Complexity**: Medium

### Task 6.3: Unit tests for `OcspRequestBuilder`

**File**: `seal-core/src/commonTest/kotlin/com/jermey/seal/core/ocsp/OcspRequestBuilderTest.kt` (new)

- Build request from known test certificates
- Verify DER structure matches RFC 6960
- Verify CertID fields (issuerNameHash, issuerKeyHash, serialNumber)
- **Complexity**: Medium

### Task 6.4: Unit tests for `OcspResponseValidator`

**File**: `seal-core/src/commonTest/kotlin/com/jermey/seal/core/ocsp/OcspResponseValidatorTest.kt` (new)

- Valid response with "good" cert status → `Valid`
- Response with "revoked" cert status → `Revoked`
- Response with error status (malformedRequest, etc.) → `Error`
- Malformed response bytes → `Error`
- **Complexity**: Medium

### Task 6.5: Unit tests for `OcspFallbackOrchestrator`

**File**: `seal-core/src/commonTest/kotlin/com/jermey/seal/core/ocsp/OcspFallbackOrchestratorTest.kt` (new)

- Disabled config → returns `Disabled`
- Cache hit → returns cached SCTs without fetching
- Successful fetch → returns SCTs, caches response
- Fetch failure → returns `Failed`
- No AIA in cert → returns `Failed`
- Certificate revoked → returns `CertificateRevoked`
- Use mock `OcspFetcher` and `OcspCache`
- **Complexity**: Large

### Task 6.6: Unit tests for `InMemoryOcspCache`

**File**: `seal-core/src/commonTest/kotlin/com/jermey/seal/core/ocsp/InMemoryOcspCacheTest.kt` (new)

- Put and get → returns entry
- TTL expiration → returns null
- Clear → empties cache
- **Complexity**: Small

### Task 6.7: Integration tests for OCSP fallback end-to-end

**File**: `seal-core/src/jvmSharedTest/kotlin/com/jermey/seal/jvm/ocsp/OcspFallbackIntegrationTest.kt` (new)

- Interceptor with OCSP fallback enabled, test server serving cert without embedded SCTs
- Verify OCSP fallback is attempted
- Verify cache wireing works end-to-end
- **Complexity**: Large

### Task 6.8: Unit tests for `OcspFallbackConfiguration` and DSL builder

**File**: `seal-core/src/commonTest/kotlin/com/jermey/seal/core/config/OcspFallbackConfigurationBuilderTest.kt` (new)

- Default values match specification
- All properties configurable via DSL
- Nested `stapled {}`, `activeRequests {}`, `cache {}` blocks work
- Integration with `ctConfiguration { ocspFallback { ... } }`
- **Complexity**: Small

### Task 6.9: Update existing `CertificateTransparencyVerifierTest`

**File to modify**: `seal-core/src/commonTest/kotlin/com/jermey/seal/core/verification/CertificateTransparencyVerifierTest.kt`

- Add test: verifier with null orchestrator behaves identically to current behavior
- Add test: verifier with disabled OCSP fallback behaves identically to current behavior
- Add test: failed CT verification triggers OCSP fallback
- Add test: OCSP fallback SCTs merged and re-evaluated
- Add test: OCSP revoked cert returns `CertificateRevoked`
- **Complexity**: Medium

### Task 6.10: Nonce handling tests

**Files to update**:
- `seal-core/src/commonTest/kotlin/com/jermey/seal/core/ocsp/OcspRequestBuilderTest.kt` (Task 6.3)
- `seal-core/src/commonTest/kotlin/com/jermey/seal/core/ocsp/OcspResponseValidatorTest.kt` (Task 6.4)

Additional test cases for nonce handling:

**OcspRequestBuilderTest additions**:
- Build request with `includeNonce = true` → request contains nonce extension, `OcspRequest.nonce` is non-null and 16 bytes
- Build request with `includeNonce = false` → request does not contain nonce extension, `OcspRequest.nonce` is null
- Verify nonce extension OID (`1.3.6.1.5.5.7.48.1.2`) is correctly encoded in request

**OcspResponseValidatorTest additions**:
- Valid response, no nonce expected → `Valid` (baseline)
- Valid response, nonce expected but absent from response → `Valid` (lenient)
- Valid response, nonce expected and matches → `Valid`
- Valid response, nonce expected but present and doesn't match → `Valid` with warning logged
- **Complexity**: Medium

### Task 6.11: JVM Desktop disk cache tests

**File**: `seal-core/src/jvmTest/kotlin/com/jermey/seal/jvm/ocsp/JvmDiskOcspCacheTest.kt` (new)

- Put and get → returns entry from disk
- TTL expiration → returns null
- Clear → removes all cached files
- Default directory uses system temp dir
- Custom directory is respected
- Handles I/O errors gracefully (e.g., read-only directory)
- **Complexity**: Small

### Task 6.12: Tests for standalone `OcspInterceptor`

**File**: `seal-core/src/jvmSharedTest/kotlin/com/jermey/seal/jvm/ocsp/OcspInterceptorTest.kt` (new)

- Interceptor with OCSP enabled, cert chain available → verifies via `OcspVerifier`
- `failOnError = true` + revoked cert → throws `SSLPeerUnverifiedException`
- `failOnError = false` + revoked cert → logs warning, passes through
- `failOnError = true` + OCSP error → throws `SSLPeerUnverifiedException`
- `failOnError = false` + OCSP error → logs warning, passes through
- Disabled configuration → no OCSP verification performed
- No peer certificates → passes through without verification
- Use mock `OcspVerifier` for unit isolation
- **Complexity**: Medium
- **Dependencies**: Task 5.7

### Task 6.13: Tests for Ktor `OcspVerificationPlugin`

**File**: `seal-ktor/src/jvmTest/kotlin/com/jermey/seal/ktor/OcspVerificationPluginTest.kt` (new)

- Plugin installs without error
- `installOcsp {}` DSL sets `enabled = true` by default
- Configuration properties propagate to underlying `OcspConfiguration`
- Platform OCSP function is called with correct config
- Integration test: plugin + OkHttp engine performs OCSP verification
- **Complexity**: Medium
- **Dependencies**: Task 6A.1

### Task 6.14: Android disk cache tests

**File**: `seal-core/src/androidTest/kotlin/com/jermey/seal/core/ocsp/AndroidDiskOcspCacheTest.kt` (new, or noted as shared with JVM)

- Put and get → returns entry from disk
- TTL expiration → returns null
- Clear → removes all cached files
- Cache directory created on first write
- Handles I/O errors gracefully
- **Note**: `AndroidDiskOcspCache` and `JvmDiskOcspCache` share the same file I/O logic pattern. If significant code is shared via a helper, android-specific tests may be minimal and focus on the `Context.cacheDir` integration.
- **Complexity**: Small
- **Dependencies**: Task 3.3

---

## Phase 7: Documentation & Demo

**Goal**: Update documentation and demo app to showcase OCSP features in both standalone and fallback modes.

### Task 7.1: Update demo app with OCSP configuration

**Files to modify**: `composeApp/src/commonMain/` (HTTP client setup)

**Changes**:
- Add `ocspFallback {}` block to the existing CT configuration in the demo app's HTTP client
- Optionally add a UI toggle for enabling/disabling OCSP fallback
- Show OCSP fallback results in the verification details screen (new `OcspFallbackVerified` result type)

```kotlin
// Example update to demo HTTP client config
certificateTransparency {
    +"*.example.com"
    ocspFallback {
        enabled = true
        failurePolicy = OcspFailurePolicy.LENIENT
        activeRequests {
            connectTimeout = 5.seconds
            readTimeout = 10.seconds
        }
    }
}
```

- **Complexity**: Small
- **Dependencies**: Tasks 1.6, 5.5
- **Acceptance criteria**: Demo app compiles with OCSP fallback enabled. OCSP fallback results are visible in the UI when triggered.

### Task 7.2: Update README.md with OCSP documentation

**File to modify**: `README.md`

**Add sections**:
- OCSP configuration examples for standalone mode (`ocspInterceptor {}`, `installOcsp {}`)
- OCSP configuration examples for CT fallback mode (`ocspFallback {}` inside CT config)
- Ktor plugin usage (`installOcsp {}` and `ocspFallback {}` inside `installCertificateTransparency {}`)
- Platform behavior notes (iOS/wasmJs: OCSP handled natively, config is no-op)
- Configuration reference table for `OcspConfiguration` properties

- **Complexity**: Medium
- **Dependencies**: All Phase 5, Phase 6A tasks
- **Acceptance criteria**: README includes complete OCSP usage examples for all modes and platforms.

### Task 7.3: Add OCSP documentation page to docs site

**File**: `docs/site/src/pages/ocsp.md` (or equivalent, follow existing docs site structure)

**Content**:
- Architecture overview (standalone vs. fallback mode)
- How OCSP verification works (flow diagram)
- Configuration reference (all properties with descriptions and defaults)
- Usage examples for OkHttp, Ktor, and programmatic API
- Platform behavior matrix (Android, JVM, iOS, wasmJs)
- Cache configuration and behavior
- Failure policy explanation
- FAQ / Troubleshooting

- **Complexity**: Medium
- **Dependencies**: All implementation tasks
- **Acceptance criteria**: Docs page renders correctly in the docs site. Covers all OCSP features comprehensively.

---

## Dependency Graph

```
Phase 1: Configuration
  1.1 OcspFailurePolicy
    └── 1.2 OcspFallbackConfiguration
        └── 1.3 OcspFallbackConfigurationBuilder
            └── 1.4 Integrate into CTConfiguration/CTConfigurationBuilder

Phase 2: ASN.1 Extensions
  2.1 Asn1Encoder
    └── 2.3 OcspRequestBuilder (includes nonce extension)
  2.2 AiaExtensionParser (independent of 2.1)
  2.4 OcspResponseParser bug fix (independent)

Phase 3: Cache Infrastructure
  3.1 OcspCache interface + CachedOcspResponse
    ├── 3.2 InMemoryOcspCache
    ├── 3.3 AndroidDiskOcspCache
    ├── 3.5 JvmDiskOcspCache
    └── 3.4 CompositeOcspCache (depends on 3.2 + 3.3 + 3.5)

Phase 4: OCSP Fetcher
  4.1 OcspFetcher interface
    └── 4.2 OkHttpOcspFetcher

Phase 5: Integration
  5.1 OcspResponseValidator
  5.2a OcspVerifier (depends on 2.2, 2.3, 3.4, 4.1, 5.1)
  5.2b OcspFallbackOrchestrator (depends on 5.2a)
  5.3 VerificationResult subtypes
  5.4 Integrate into CertificateTransparencyVerifier (depends on 5.2b, 5.3)
  5.5 Wire up in interceptor/trust manager (depends on 1.4, 4.2, 5.4)
  5.6 Handle OcspFailurePolicy (depends on 5.5)
  5.7 OcspInterceptor — standalone OkHttp (depends on 1.4, 4.2, 5.2a)
  5.8 OcspDsl — standalone DSL functions (depends on 1.4, 5.7)

Phase 6A: Ktor Plugin Integration
  6A.1 OcspVerificationPlugin (depends on 1.4, 5.7)
  6A.2 expect/actual installPlatformOcsp (depends on 6A.1, 5.7)
  6A.3 Verify CT + OCSP fallback through Ktor CT plugin (depends on 1.6, 5.5)

Phase 6: Testing (depends on all of the above)
  6.1 Asn1EncoderTest
  6.2 AiaExtensionParserTest
  6.3 OcspRequestBuilderTest
  6.4 OcspResponseValidatorTest
  6.5 OcspFallbackOrchestratorTest
  6.6 InMemoryOcspCacheTest
  6.7 OcspFallbackIntegrationTest
  6.8 OcspFallbackConfigurationBuilderTest
  6.9 CertificateTransparencyVerifierTest updates
  6.10 Nonce handling tests (additions to 6.3 + 6.4)
  6.11 JvmDiskOcspCacheTest
  6.12 OcspInterceptorTest (depends on 5.7)
  6.13 OcspVerificationPluginTest (depends on 6A.1)
  6.14 AndroidDiskOcspCacheTest (depends on 3.3)

Phase 7: Documentation & Demo
  7.1 Update demo app (depends on 1.6, 5.5)
  7.2 Update README.md (depends on all implementation tasks)
  7.3 Add docs site OCSP page (depends on all implementation tasks)
```

### Recommended Implementation Order

```
1.1 → 1.2 → 1.3 → 1.4 ──────────────────────────────────┐
2.1 → 2.3 ─────────────────────────────────┐              │
2.2 ────────────────────────────────────────┤              │
2.4 ────────────────────────────────────────┤              │
3.1 → 3.2 → 3.3 → 3.5 → 3.4 ──────────────┤              │
4.1 → 4.2 ─────────────────────────────────┤              │
5.1 ────────────────────────────────────────┤              │
                                            ▼              │
                        5.2a (OcspVerifier)                │
                          │                                │
                    ┌─────┼────────────────────┐           │
                    ▼                          ▼           │
       5.2b (FallbackOrchestrator)   5.7 (OcspInterceptor) │
                    │                          │           │
                    ▼                          ▼           │
       5.3 (VerificationResult)      5.8 (OcspDsl)        │
                    │                          │           │
                    ▼                          │           │
       5.4 (Verifier integration)              │           │
                    │                          │           │
                    ▼                          ▼           ▼
       5.5 (Interceptor/TrustManager wiring)
                    │                          │
                    ▼                          ▼
       5.6 (Failure policy)     Phase 6A: Ktor Plugin
                    │              6A.1 → 6A.2
                    │              6A.3
                    │                │
                    ▼                ▼
       Phase 6: All tests (6.1–6.14)
                    │
                    ▼
       Phase 7: Documentation & Demo (7.1–7.3)
```

Phases 1, 2, 3, 4, and 5.1 can be developed **in parallel** since they have no cross-dependencies. Task 2.4 (OcspResponseParser bug fix) is independent and can be done at any time. Phase 5.2+ requires all prior phases.

---

## New File Inventory

| # | File Path | Source Set | Description |
|---|-----------|-----------|-------------|
| 1 | `seal-core/src/commonMain/kotlin/com/jermey/seal/core/config/OcspFailurePolicy.kt` | commonMain | Failure policy enum |
| 2 | `seal-core/src/commonMain/kotlin/com/jermey/seal/core/config/OcspFallbackConfiguration.kt` | commonMain | Immutable config data class |
| 3 | `seal-core/src/commonMain/kotlin/com/jermey/seal/core/config/OcspFallbackConfigurationBuilder.kt` | commonMain | DSL builder with nested builders |
| 4 | `seal-core/src/commonMain/kotlin/com/jermey/seal/core/asn1/Asn1Encoder.kt` | commonMain | DER encoder utilities |
| 5 | `seal-core/src/commonMain/kotlin/com/jermey/seal/core/x509/AiaExtensionParser.kt` | commonMain | AIA extension → OCSP URL |
| 6 | `seal-core/src/commonMain/kotlin/com/jermey/seal/core/ocsp/OcspCache.kt` | commonMain | Cache interface + models |
| 7 | `seal-core/src/commonMain/kotlin/com/jermey/seal/core/ocsp/InMemoryOcspCache.kt` | commonMain | In-memory cache impl |
| 8 | `seal-core/src/commonMain/kotlin/com/jermey/seal/core/ocsp/CompositeOcspCache.kt` | commonMain | Memory + disk composite |
| 9 | `seal-core/src/commonMain/kotlin/com/jermey/seal/core/ocsp/OcspFetcher.kt` | commonMain | Fetcher interface |
| 10 | `seal-core/src/commonMain/kotlin/com/jermey/seal/core/ocsp/OcspRequestBuilder.kt` | commonMain | DER request builder |
| 11 | `seal-core/src/commonMain/kotlin/com/jermey/seal/core/ocsp/OcspResponseValidator.kt` | commonMain | Response validation |
| 12 | `seal-core/src/commonMain/kotlin/com/jermey/seal/core/ocsp/OcspFallbackOrchestrator.kt` | commonMain | Fallback coordinator |
| 13 | `seal-core/src/androidMain/kotlin/com/jermey/seal/core/ocsp/AndroidDiskOcspCache.kt` | androidMain | Android disk cache |
| 14 | `seal-core/src/jvmMain/kotlin/com/jermey/seal/core/ocsp/JvmDiskOcspCache.kt` | jvmMain | JVM Desktop disk cache |
| 15 | `seal-core/src/jvmSharedMain/kotlin/com/jermey/seal/jvm/ocsp/OkHttpOcspFetcher.kt` | jvmSharedMain | OkHttp OCSP fetcher |
| 16 | `seal-core/src/commonMain/kotlin/com/jermey/seal/core/ocsp/OcspVerifier.kt` | commonMain | Reusable core OCSP engine |
| 17 | `seal-core/src/commonMain/kotlin/com/jermey/seal/core/config/OcspConfiguration.kt` | commonMain | Standalone OCSP config data class |
| 18 | `seal-core/src/commonMain/kotlin/com/jermey/seal/core/config/OcspConfigurationBuilder.kt` | commonMain | Standalone OCSP config DSL builder |
| 19 | `seal-core/src/commonMain/kotlin/com/jermey/seal/core/model/OcspVerificationResult.kt` | commonMain | Standalone OCSP result sealed class |
| 20 | `seal-core/src/commonMain/kotlin/com/jermey/seal/core/model/OcspTypes.kt` | commonMain | CertStatus + RevocationReason enums |
| 21 | `seal-core/src/jvmSharedMain/kotlin/com/jermey/seal/jvm/ocsp/OcspInterceptor.kt` | jvmSharedMain | Standalone OkHttp OCSP interceptor |
| 22 | `seal-core/src/jvmSharedMain/kotlin/com/jermey/seal/jvm/ocsp/OcspDsl.kt` | jvmSharedMain | `ocspInterceptor {}` + `installOcsp {}` DSL |
| 23 | `seal-ktor/src/commonMain/kotlin/com/jermey/seal/ktor/OcspVerificationPlugin.kt` | seal-ktor commonMain | Ktor standalone OCSP plugin |
| 24 | `seal-ktor/src/commonMain/kotlin/com/jermey/seal/ktor/PlatformOcsp.kt` | seal-ktor commonMain | `expect fun installPlatformOcsp` |
| 25 | `seal-ktor/src/androidMain/kotlin/com/jermey/seal/ktor/PlatformOcsp.android.kt` | seal-ktor androidMain | Android OCSP platform actual |
| 26 | `seal-ktor/src/jvmMain/kotlin/com/jermey/seal/ktor/PlatformOcsp.jvm.kt` | seal-ktor jvmMain | JVM OCSP platform actual |
| 27 | `seal-ktor/src/iosMain/kotlin/com/jermey/seal/ktor/PlatformOcsp.ios.kt` | seal-ktor iosMain | iOS OCSP platform actual (no-op) |
| 28 | `seal-ktor/src/wasmJsMain/kotlin/com/jermey/seal/ktor/PlatformOcsp.wasmJs.kt` | seal-ktor wasmJsMain | wasmJs OCSP platform actual (no-op) |
| 29 | `seal-core/src/commonTest/.../asn1/Asn1EncoderTest.kt` | commonTest | Encoder tests |
| 30 | `seal-core/src/commonTest/.../x509/AiaExtensionParserTest.kt` | commonTest | AIA parser tests |
| 31 | `seal-core/src/commonTest/.../ocsp/OcspRequestBuilderTest.kt` | commonTest | Request builder tests (incl. nonce) |
| 32 | `seal-core/src/commonTest/.../ocsp/OcspResponseValidatorTest.kt` | commonTest | Validator tests (incl. nonce) |
| 33 | `seal-core/src/commonTest/.../ocsp/OcspFallbackOrchestratorTest.kt` | commonTest | Orchestrator tests |
| 34 | `seal-core/src/commonTest/.../ocsp/InMemoryOcspCacheTest.kt` | commonTest | Cache tests |
| 35 | `seal-core/src/commonTest/.../config/OcspFallbackConfigurationBuilderTest.kt` | commonTest | Config DSL tests |
| 36 | `seal-core/src/jvmSharedTest/.../ocsp/OcspFallbackIntegrationTest.kt` | jvmSharedTest | E2E integration test |
| 37 | `seal-core/src/jvmTest/.../ocsp/JvmDiskOcspCacheTest.kt` | jvmTest | JVM Desktop disk cache tests |
| 38 | `seal-core/src/jvmSharedTest/.../ocsp/OcspInterceptorTest.kt` | jvmSharedTest | Standalone OcspInterceptor tests |
| 39 | `seal-ktor/src/jvmTest/.../ktor/OcspVerificationPluginTest.kt` | seal-ktor jvmTest | Ktor OCSP plugin tests |
| 40 | `seal-ktor/src/jvmTest/.../ktor/OcspFallbackKtorTest.kt` | seal-ktor jvmTest | CT+OCSP fallback Ktor integration test |
| 41 | `seal-core/src/androidTest/.../ocsp/AndroidDiskOcspCacheTest.kt` | androidTest | Android disk cache tests |

**Total**: 28 production files (22 seal-core + 6 seal-ktor), 13 test files

---

## Modified File Inventory

| # | File Path | Changes |
|---|-----------|---------|
| 1 | `seal-core/src/commonMain/.../config/CTConfiguration.kt` | Add `ocspFallback: OcspFallbackConfiguration` property |
| 2 | `seal-core/src/commonMain/.../config/CTConfigurationBuilder.kt` | Add `ocspFallback {}` DSL function, pass to `build()` |
| 3 | `seal-core/src/commonMain/.../model/VerificationResult.kt` | Add `OcspFallbackVerified` success type, `CertificateRevoked` failure type |
| 4 | `seal-core/src/commonMain/.../verification/CertificateTransparencyVerifier.kt` | Add `ocspFallbackOrchestrator` param, OCSP fallback logic in `verify()` |
| 5 | `seal-core/src/jvmSharedMain/.../okhttp/CertificateTransparencyInterceptor.kt` | Construct orchestrator, pass to verifier, handle new result types in logging |
| 6 | `seal-core/src/jvmSharedMain/.../trust/CTTrustManager.kt` | Same as interceptor — construct orchestrator, pass to verifier |
| 7 | `seal-core/src/commonTest/.../verification/CertificateTransparencyVerifierTest.kt` | Add OCSP fallback test cases |
| 8 | `composeApp/src/commonMain/` (HTTP client setup) | Add `ocspFallback {}` block to CT config |
| 9 | `README.md` | Add OCSP usage examples for standalone and fallback modes |
| 10 | `docs/site/` | Add OCSP documentation page |

---

## Resolved Decisions & Future Enhancements

### Resolved Decisions

| # | Question | Decision | Rationale |
|---|----------|----------|----------|
| 1 | **JVM Desktop support** | **Include JVM Desktop** | The OCSP fetcher already lives in `jvmSharedMain` so it works on both Android and JVM Desktop automatically. Added Task 3.5 (`JvmDiskOcspCache`) for JVM Desktop disk caching. |
| 2 | **OCSP response signature verification** | **Skip for now** | Relying on TLS transport security is industry standard practice. Most OCSP client implementations (including browsers) do not verify OCSP response signatures when the response was fetched over HTTPS. Documented as a known limitation. |
| 3 | **Nonce extension** | **Optional nonce** | Include nonce in OCSP request (on by default), but don't fail verification if the OCSP response doesn't echo it back. Many responders (e.g., Google's) ignore nonces. Added nonce generation to `OcspRequestBuilder` (Task 2.3) and optional nonce validation to `OcspResponseValidator` (Task 5.1). |
| 4 | **`OcspResponseParser` bug** | **Fix in this plan** | Added Task 2.4 to investigate and fix the potential bug where `collectScts()` passes raw OCSP response bytes to `SctListParser.parse()` instead of the extracted SCT list extension bytes. |
| 5 | **Rate limiting** | **Skip** | The OCSP cache (memory + disk) already prevents repeated requests for the same certificate. Rate limiting adds complexity for limited practical benefit in typical usage patterns. |
| 6 | **iOS / wasmJs OCSP behavior** | **Silently no-op** | OCSP fallback is silently disabled on iOS and wasmJs because those platforms handle OCSP natively. On iOS, `SecTrust` performs OCSP checking as part of certificate evaluation. On wasmJs, the browser performs OCSP checking natively. When users add `ocspFallback {}` to their CT config or use `installOcsp {}` on these platforms, the configuration compiles but has no effect — the `OcspFallbackOrchestrator` is `null` (no fetcher available), and the Ktor `installPlatformOcsp` actual is a no-op. No code tasks are needed for this; it works implicitly via the existing nullable orchestrator pattern. |

### Future Enhancements

Items that may be added in a future phase if needed:

- **OCSP response signature verification**: Verify the OCSP response is signed by the CA's OCSP signing certificate. Would require parsing the responder's certificate chain and performing signature verification. Low priority since TLS transport security provides adequate protection.
- **Rate limiting**: If the cache proves insufficient for high-traffic scenarios (e.g., many unique certificates in a short time), a per-responder rate limiter could be added to prevent overwhelming OCSP responders.
