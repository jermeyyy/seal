# OCSP Fallback Mechanism — Codebase Analysis Report

## Investigation: CT Verification Flow & OCSP Integration Points

---

## 1. Verification Flow (End-to-End)

### Current Data Flow

```
┌─────────────────────────────────────────────────────────────────────────┐
│  ENTRY POINTS (jvmSharedMain)                                           │
│                                                                         │
│  OkHttp Interceptor                    CTTrustManager                   │
│  ─────────────────                     ──────────────                   │
│  CertificateTransparencyInterceptor    CTTrustManager                   │
│  .intercept(chain)                     .verifyCertificateTransparency() │
│       │                                     │                           │
│       │ extracts: derChain,                 │ extracts: derChain only   │
│       │   tlsExtensionSctBytes,             │ (NO TLS/OCSP SCT data)   │
│       │   ocspResponseBytes                 │                           │
│       └──────────┬──────────────────────────┘                           │
│                  │                                                      │
└──────────────────┼──────────────────────────────────────────────────────┘
                   ▼
┌─────────────────────────────────────────────────────────────────────────┐
│  VERIFIER (commonMain)                                                  │
│                                                                         │
│  CertificateTransparencyVerifier.verify(                                │
│      certificateChain, tlsExtensionSctBytes?, ocspResponseSctBytes?     │
│  )                                                                      │
│       │                                                                 │
│       ├─ Step 1: collectScts()                                          │
│       │    ├── CertificateParser.extractEmbeddedScts(leafCertDer)       │
│       │    ├── SctListParser.parse(tlsExtensionSctBytes, TLS_EXTENSION) │
│       │    └── SctListParser.parse(ocspResponseSctBytes, OCSP_RESPONSE) │
│       │                                                                 │
│       ├─ Step 2: LogListService.getLogList()                            │
│       │    └── cache → network → stale cache → embedded fallback        │
│       │                                                                 │
│       ├─ Step 3: verifySct() for each SCT                               │
│       │    └── SctSignatureVerifier.verify(sct, logServer, certs...)    │
│       │         ├── Check log state (REJECTED → invalid)                │
│       │         ├── Determine entry type by SCT origin                  │
│       │         ├── Build signed data (RFC 6962 digitally-signed struct)│
│       │         └── CryptoVerifier.verifySignature(...)                 │
│       │                                                                 │
│       ├─ Step 4: calculateCertificateLifetimeDays(leafCertDer)          │
│       │                                                                 │
│       └─ Step 5: policy.evaluate(lifetimeDays, sctResults)              │
│            ├── ChromeCtPolicy: ≥2-3 SCTs + Google/non-Google diversity  │
│            └── AppleCtPolicy:  ≥2-3 SCTs + ≥2 distinct operators       │
│                                                                         │
│       ◄── Returns VerificationResult (Success.Trusted or Failure.*)     │
└─────────────────────────────────────────────────────────────────────────┘
```

### Key Integration Point for OCSP Fallback

The **ideal hook point** is inside `CertificateTransparencyVerifier.verify()`, immediately after Step 5 (policy evaluation), when the result is a `Failure`. Specifically:

- After `val result = policy.evaluate(certificateLifetimeDays, sctResults)` (line ~97 of CertificateTransparencyVerifier.kt)
- If `result` is any `VerificationResult.Failure`, the OCSP fallback should be triggered
- Alternatively, if `allScts.isEmpty()` (line ~57), before returning `NoScts`, try OCSP fallback first

**Relevant files:**
- [CertificateTransparencyVerifier.kt](seal-core/src/commonMain/kotlin/com/jermey/seal/core/verification/CertificateTransparencyVerifier.kt) — lines 30-138
- [CertificateTransparencyInterceptor.kt](seal-core/src/jvmSharedMain/kotlin/com/jermey/seal/jvm/okhttp/CertificateTransparencyInterceptor.kt) — lines 36-80

---

## 2. Existing OCSP Code

### Already implemented:

| Component | Location | Purpose |
|-----------|----------|---------|
| `OcspResponseParser` | `commonMain/.../parser/OcspResponseParser.kt` | Parses OCSP response bytes, extracts SCTs from OCSP extensions (OID `1.3.6.1.4.1.11129.2.4.5`) |
| `ConscryptSctExtractor.extractOcspScts()` | `jvmSharedMain/.../conscrypt/ConscryptSctExtractor.kt` | Extracts OCSP-stapled SCTs via Conscrypt's SSL session |
| `ConscryptSctExtractor.getRawOcspResponseData()` | Same file | Gets raw OCSP response bytes from Conscrypt SSL socket |
| `Origin.OCSP_RESPONSE` | `commonMain/.../model/SignedCertificateTimestamp.kt` | Enum value tagging SCTs from OCSP responses |
| `SctListParser.parse(..., OCSP_RESPONSE)` | `commonMain/.../parser/SctListParser.kt` | Parses SCT list bytes with OCSP_RESPONSE origin tagging |

### What `OcspResponseParser` does:

It parses a **DER-encoded OCSP response** (as received via OCSP stapling in TLS) and extracts SCTs from:
1. **Response-level extensions** (`tbsResponseData` → context-specific tag [1])
2. **Per-singleResponse extensions** (each `singleResponse` → context-specific tag [1])

It searches for extensions with OID `1.3.6.1.4.1.11129.2.4.5` (the CT SCT list OID) and parses the SCT list using `SctListParser`.

### What's missing for OCSP fallback:

The existing code only handles **OCSP stapling** (data already present in the TLS handshake). For OCSP **fallback**, we would need:
1. **OCSP responder URL extraction** from the certificate's Authority Information Access (AIA) extension
2. **HTTP client for OCSP requests** (making a network request to the OCSP responder)
3. **OCSP request building** (creating a proper OCSP request for the leaf certificate)
4. **OCSP response validation** (checking the response status and signature)
5. **Integration logic** to trigger this when SCT verification fails

---

## 3. SCT Extraction Pipeline

### Currently supported SCT sources:

| Source | Status | Extractor | Parser |
|--------|--------|-----------|--------|
| **Embedded in certificate** (X.509v3 extension OID `1.3.6.1.4.1.11129.2.4.2`) | ✅ Fully supported | `CertificateParser.extractEmbeddedScts()` | `SctListParser` + `SctDeserializer` |
| **TLS extension** (`signed_certificate_timestamp`) | ✅ Supported via Conscrypt | `ConscryptSctExtractor.getRawTlsSctData()` | `SctListParser` |
| **OCSP stapling** (SCTs inside stapled OCSP response) | ✅ Supported via Conscrypt | `ConscryptSctExtractor.getRawOcspResponseData()` → `OcspResponseParser` | `SctListParser` |

### Flow in CertificateTransparencyInterceptor:

```kotlin
// In intercept():
val tlsExtensionSctBytes = sctExtractor.getRawTlsSctData(socket)  // raw TLS ext SCT bytes
val ocspResponseBytes = sctExtractor.getRawOcspResponseData(socket) // raw OCSP response bytes

// These are passed to:
verifier.verify(
    certificateChain = derChain,
    tlsExtensionSctBytes = tlsExtensionSctBytes,
    ocspResponseSctBytes = ocspResponseBytes,  // ← parsed by OcspResponseParser inside collectScts()
)
```

**Important nuance:** The interceptor passes raw OCSP response bytes. In `collectScts()` (line 174-183), these bytes are parsed directly via `SctListParser.parse()`, NOT via `OcspResponseParser`. This suggests `ocspResponseSctBytes` parameter expects **already-extracted SCT list bytes**, not the raw OCSP response. However, `getRawOcspResponseData()` returns the full OCSP response... Let me verify:

Actually, looking more carefully at the interceptor: `getRawOcspResponseData()` returns the first OCSP response from Conscrypt (raw DER-encoded OCSP response). But in `collectScts()`, the `ocspResponseSctBytes` is parsed via `SctListParser.parse()` which expects an SCT list, not an OCSP response. **This appears to be a potential bug** or the naming is misleading — the bytes may already be SCT-list bytes extracted from the OCSP response by Conscrypt.

### Note on CTTrustManager:

`CTTrustManager.verifyCertificateTransparency()` calls `verifier.verify(certificateChain = derChain)` with **no TLS extension or OCSP data**. It only gets embedded SCTs. This is because `X509TrustManager` doesn't have access to the SSL socket.

---

## 4. Configuration System

### CTConfiguration (immutable data class)

```
CTConfiguration
├── hostMatcher: HostMatcher        — which hosts to verify
├── policy: CTPolicy                — Chrome or Apple policy
├── failOnError: Boolean            — fail-open (false) vs fail-closed (true)
├── logger: ((String, VerificationResult) -> Unit)?  — callback
├── logListUrl: String              — CT log list URL
├── logListCache: LogListCache?     — cache implementation
├── logListNetworkDataSource: LogListDataSource?  — network source
└── logListMaxAge: Duration         — max age before re-fetch
```

### CTConfigurationBuilder (mutable builder with DSL)

```kotlin
val config = ctConfiguration {
    +"*.example.com"           // include host
    -"internal.example.com"    // exclude host
    useChromePolicy()          // or useApplePolicy()
    failOnError = true
    logListUrl = "https://..."
    logListMaxAge = 24.hours
    logger = { host, result -> ... }
}
```

### How configuration flows through the system:

```
DSL closure → CTConfigurationBuilder → .build() → CTConfiguration
                                                        │
            ┌───────────────────────────────────────────┤
            ▼                                           ▼
  CertificateTransparencyInterceptor             CTTrustManager
        │                                              │
        ├── configuration.hostMatcher.matches()        ├── configuration.hostMatcher.matches()
        ├── configuration.failOnError                  ├── configuration.failOnError
        ├── configuration.logger                       └── configuration.logger
        └── creates CertificateTransparencyVerifier    
              with configuration.policy, logListService (from cache/network/maxAge)
```

### Adding OCSP fallback config:

To add OCSP fallback options, we'd add to both:
1. **`CTConfiguration`**: new properties (e.g., `ocspFallbackEnabled: Boolean`, `ocspTimeout: Duration`, etc.)
2. **`CTConfigurationBuilder`**: corresponding mutable properties with defaults
3. **`CTConfigurationBuilder.build()`**: pass new props to `CTConfiguration`
4. **`CertificateTransparencyInterceptor`/`CTTrustManager`**: pass config to verifier

---

## 5. OkHttp Interceptor

### `CertificateTransparencyInterceptor` (implements `Interceptor`)

**Constructor:** Takes a `CTConfiguration`.

**`intercept(chain)` flow:**
1. Proceed with the request (get response)
2. Check `hostMatcher.matches(host)` — skip if disabled
3. Get handshake, extract peer certificates
4. Clean the cert chain via `CertificateChainCleaner.clean()`
5. Extract TLS extension SCT bytes via `sctExtractor.getRawTlsSctData(socket)`
6. Extract OCSP response bytes via `sctExtractor.getRawOcspResponseData(socket)`
7. Call `verifier.verify(derChain, tlsExtensionSctBytes, ocspResponseBytes)`
8. If failure + `failOnError` → close response, throw `SSLPeerUnverifiedException`

**OCSP stapling data availability:** Yes, the interceptor **already extracts OCSP stapled data** via Conscrypt. But this is OCSP stapling (server provides it during TLS handshake), not OCSP fetching (client requests from CA's OCSP responder).

**Key observation:** The interceptor has access to:
- The SSL socket (for Conscrypt data)  
- The full certificate chain (DER-encoded)
- The OkHttp client (via `chain`) — could potentially be reused for OCSP HTTP requests

---

## 6. Cache Infrastructure

### LogListService cache hierarchy:

```
1. Fresh cache (within maxAge)  → LogListCache.get()
2. Network fetch                → LogListDataSource.fetchLogList()
3. Stale cache (any age)        → LogListCache.get() (isStale=true)
4. Embedded fallback            → EmbeddedLogListDataSource
```

### Cache interfaces/implementations:

| Interface/Class | Location | Description |
|----------------|----------|-------------|
| `LogListCache` interface | `commonMain/.../loglist/LogListCache.kt` | `get(): CachedLogList?`, `put(CachedLogList)` |
| `CachedLogList` | Same file | `jsonBytes`, `signatureBytes?`, `fetchedAt: Instant` |
| `InMemoryLogListCache` | `commonMain/.../loglist/InMemoryLogListCache.kt` | Simple in-memory single-entry cache |
| `DiskLogListCache` (expect/actual) | `androidMain`, `jvmMain` | Platform-specific persistent cache |

### Reusability for OCSP response caching:

The cache pattern is **reusable** but would need a new interface since the cached data is different:
- OCSP responses are per-certificate (keyed by cert hash/serial), not a single global list
- TTL could be based on `nextUpdate` in the OCSP response
- A similar interface could be created: `OcspCache { get(key): CachedOcspResponse?; put(key, CachedOcspResponse) }`

The `InMemoryLogListCache` pattern works well as a template. For OCSP, we'd want a map-based cache (multiple cert → response mappings).

---

## 7. Model Classes

### Current result hierarchy:

```
VerificationResult (sealed)
├── Success (sealed)
│   ├── Trusted(validScts: List<SctVerificationResult.Valid>)
│   ├── OsVerified(platform: String, details: String, sctCount: Int, ...)
│   ├── InsecureConnection
│   ├── DisabledForHost
│   └── DisabledStaleLogList
└── Failure (sealed)
    ├── NoScts
    ├── TooFewSctsTrusted(found, required)
    ├── TooFewDistinctOperators(found, required)
    ├── LogServersFailed(sctResults)
    └── UnknownError(cause)

SctVerificationResult (sealed)
├── Valid(sct, logOperator)
└── Invalid (sealed)
    ├── FailedVerification(sct)
    ├── LogNotTrusted(sct)
    ├── LogExpired(sct)
    ├── LogRejected(sct)
    └── SignatureMismatch(sct)
```

### New result types needed for OCSP fallback:

**Option A: Extend existing hierarchy** (recommended)
- Add `VerificationResult.Success.OcspFallbackVerified(ocspResponse: ...)` — CT not proven, but OCSP shows cert is not revoked
- This keeps the sealed hierarchy clean

**Option B: New sealed subtypes**
- Add to `VerificationResult.Failure`: `OcspFallbackFailed(originalFailure, ocspError)`

**Key question:** What does "OCSP fallback" mean semantically? If we're using OCSP to:
1. **Extract SCTs from OCSP response** → No new result types needed; SCTs just get added to the pool
2. **Accept a valid OCSP response as alternative to CT** → Need new Success type
3. **Log OCSP attempt alongside CT failure** → Need result metadata

---

## 8. Policy System

### CTPolicy interface:

```kotlin
public fun interface CTPolicy {
    public fun evaluate(
        certificateLifetimeDays: Long,
        sctResults: List<SctVerificationResult>,
    ): VerificationResult
}
```

### Do policies care about SCT source?

**No.** Neither `ChromeCtPolicy` nor `AppleCtPolicy` inspect `sct.origin`. They only look at:
- Count of valid SCTs
- Operator diversity (Google vs non-Google for Chrome; distinct operators for Apple)
- Certificate lifetime (determines required count: <180 days → 2, ≥180 days → 3)

This means SCTs extracted from an OCSP fallback response would be treated identically to embedded or TLS-extension SCTs, as long as they're tagged with `Origin.OCSP_RESPONSE` and pass signature verification.

### Implication for OCSP fallback:

If the OCSP fallback retrieves an OCSP response that contains SCTs (via the CT SCT list extension), those SCTs would seamlessly integrate into the existing verification pipeline without any policy changes. The existing `OcspResponseParser` can extract them.

---

## Summary of Gaps & Components to Build

### Reusable (no changes needed):
- `OcspResponseParser` — already parses OCSP responses for SCTs
- `SctListParser` — already parses SCT lists
- `SctSignatureVerifier` — already verifies SCTs regardless of origin
- `CTPolicy` implementations — already source-agnostic
- `Origin.OCSP_RESPONSE` enum value — already exists

### Needs modification:
| Component | Change Needed |
|-----------|--------------|
| `CTConfiguration` | Add `ocspFallbackEnabled`, `ocspFallbackTimeout`, etc. |
| `CTConfigurationBuilder` | Add corresponding builder properties |
| `CertificateTransparencyVerifier.verify()` | Add OCSP fallback logic after policy check fails |
| `CertificateTransparencyInterceptor` | May need to pass additional context (e.g., OkHttp client for OCSP requests) |
| `VerificationResult` | Possibly add new Success/Failure subtypes |

### Needs creation (new components):
| Component | Location | Purpose |
|-----------|----------|---------|
| AIA extension parser | `commonMain/.../x509/` | Extract OCSP responder URL from cert's AIA extension |
| OCSP request builder | `commonMain/.../parser/` or new `ocsp/` package | Build DER-encoded OCSP request |
| OCSP HTTP client | `jvmSharedMain/.../ocsp/` | Make HTTP POST to OCSP responder |
| OCSP response validator | `commonMain/.../parser/` or new `ocsp/` package | Validate OCSP response status/signature |
| OCSP fallback orchestrator | `commonMain/.../verification/` or inline in verifier | Coordinate the fallback logic |
| OCSP response cache (optional) | `commonMain/.../ocsp/` | Cache OCSP responses to avoid repeated requests |

### Architecture Decision Points:

1. **Where to make OCSP HTTP requests?** The verifier is in `commonMain` (multiplatform), but HTTP requests need platform code. Options:
   - Use `expect`/`actual` for an `OcspFetcher` interface
   - Pass an OCSP data source through config (like `LogListDataSource`)
   - Perform fetching in the interceptor (jvmSharedMain) before calling verify

2. **Caching strategy?** OCSP responses have `nextUpdate` timestamps; cache until then. Could reuse the `LogListCache` pattern with a map-based variant.

3. **Scope: Android-only?** If Android-only, implementation can live entirely in `jvmSharedMain`/`androidMain`, but the config interfaces should still be in `commonMain` for API consistency.
