<p align="center">
  <img src="art/logo.png" width="280" alt="Seal logo" />
</p>

<h1 align="center">Seal</h1>

<p align="center">
  <strong>Certificate Transparency for Kotlin Multiplatform</strong>
</p>

<p align="center">
  <a href="https://jermeyyy.github.io/seal/"><img src="https://img.shields.io/badge/Docs-jermeyyy.github.io%2Fseal-blue?logo=gitbook&logoColor=white" alt="Documentation" /></a>
  <a href="https://central.sonatype.com/search?q=io.github.jermeyyy"><img src="https://img.shields.io/maven-central/v/io.github.jermeyyy/seal-core?label=Maven%20Central&logo=apache-maven&color=blue" alt="Maven Central" /></a>
  <a href="https://kotlinlang.org"><img src="https://img.shields.io/badge/Kotlin-2.5.0-7f52ff?logo=kotlin&logoColor=white" alt="Kotlin" /></a>
  <a href="https://www.jetbrains.com/kotlin-multiplatform/"><img src="https://img.shields.io/badge/Platform-Android%20%7C%20iOS%20%7C%20JVM%20Desktop%20%7C%20Web-4285F4?logo=kotlin&logoColor=white" alt="Platforms" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-blue.svg" alt="License" /></a>
</p>

---

Seal is a **Kotlin Multiplatform** library that brings [Certificate Transparency](https://certificate.transparency.dev/) (CT) verification to **Android**, **iOS**, **JVM Desktop**, and **Web (wasmJs)** applications.
It verifies Signed Certificate Timestamps (SCTs) to ensure TLS certificates have been publicly logged, protecting users against misissued or rogue certificates.

## What is Certificate Transparency?

Certificate Transparency is a public framework of append-only **certificate logs** that allows anyone to monitor the certificates issued for their domains.
When a Certificate Authority (CA) issues a TLS certificate, it submits the certificate to one or more CT logs and receives a **Signed Certificate Timestamp (SCT)** — a cryptographic proof that the certificate has been logged.

Seal verifies these SCTs during HTTPS connections to ensure that:

1. The certificate was publicly logged before use.
2. Enough independent log operators have witnessed the certificate (as required by the configured policy).
3. The SCT signatures are valid and from trusted logs.

Without CT enforcement, a compromised or rogue CA can issue certificates that silently intercept traffic.
Seal closes this gap at the application layer.

## Features

- **Cross-platform** — shared verification logic in pure Kotlin with platform-native crypto
- **4 targets** — Android, iOS, JVM Desktop, and Web (wasmJs)
- **Embedded and TLS-extension SCTs** — SCTs inside stapled OCSP responses are not counted yet on Android and JVM Desktop
- **OkHttp interceptor** — drop-in network interceptor for Android and JVM Desktop
- **Ktor integration** — the same options for the OkHttp engine (Android, JVM Desktop) and the Darwin engine (iOS)
- **TrustManager wrapper** — `CTTrustManager` for Android and JVM Desktop
- **Configurable policies** — built-in Chrome and Apple presets, or define your own
- **Fail-open by default** — connections are never blocked unless you opt in
- **Certificate pinning** — optional, with signed pins from your own server
- **Bundled log list** — ships with an embedded CT log list so verification works offline on first launch
- **Host filtering** — include/exclude hosts with wildcard patterns
- **No Bouncy Castle** — lightweight, pure-Kotlin ASN.1 DER parser; platform APIs handle crypto

## Architecture

```mermaid
graph TD
    composeApp[":composeApp<br>(Demo App)<br>Android · iOS · Desktop · Web"]
    ktor[":seal-ktor<br>Ktor Integration<br>Android · iOS · JVM · wasmJs"]
    core[":seal-core<br>Models · ASN.1 · SCT Parser<br>Policy Engine · Platform Integrations<br>Android · iOS · JVM · wasmJs"]

    composeApp --> ktor
    composeApp --> core
    ktor --> core
```

| Module | Type | Targets | Purpose |
|--------|------|---------|---------|
| `seal-core` | KMP library | Android, iOS, JVM, wasmJs | Data models, ASN.1/SCT parsing, verification engine, CT policies, platform integrations (OkHttp, Conscrypt, SecTrust, URLSession) |
| `seal-ktor` | KMP library | Android, iOS, JVM, wasmJs | Sets up Seal on Ktor's OkHttp and Darwin engines. Adds no checks on wasmJs |

### Which module do I need?

| Use case | Module(s) |
|----------|-----------|
| Android app with OkHttp | `seal-core` |
| iOS app with URLSession | `seal-core` |
| JVM Desktop app with OkHttp | `seal-core` |
| Android, iOS or JVM Desktop with Ktor | `seal-core` + `seal-ktor` |
| Web (wasmJs) | None needed. The modules compile for wasmJs so that shared code can use their types, but the browser does the checks |

## Installation

### Version Catalog

Add the Seal versions to your `libs.versions.toml`:

```toml
[versions]
seal = "<version>"

[libraries]
seal-core = { module = "io.github.jermeyyy:seal-core", version.ref = "seal" }
seal-ktor = { module = "io.github.jermeyyy:seal-ktor", version.ref = "seal" }
```

### Gradle Dependencies

```kotlin
// build.gradle.kts

// Core — includes all platform integrations
commonMain.dependencies {
    implementation(libs.seal.core)
}

// Ktor integration (optional)
commonMain.dependencies {
    implementation(libs.seal.ktor)
}
```

Or with raw coordinates:

```kotlin
implementation("io.github.jermeyyy:seal-core:<version>")
implementation("io.github.jermeyyy:seal-ktor:<version>")   // Optional - Ktor integration
```

Seal doesn't add OkHttp or a Ktor engine to your compile classpath, so declare the one you use yourself.

## Quick Start — OkHttp (Android & JVM Desktop)

```kotlin
import com.jermey.seal.jvm.ConscryptInitializer
import com.jermey.seal.jvm.okhttp.installCertificateTransparency

// Once, before you build the client: in Application.onCreate() on Android, at program start on JVM Desktop
ConscryptInitializer.initialize()

val client = OkHttpClient.Builder()
    .installCertificateTransparency {
        // All hosts verified by default — no configuration required.
        logger = { host, result -> println("CT: $host: $result") }
    }
    .build()
```

By default, Seal only reports problems through `logger` and never blocks a connection.

## Quick Start — Ktor

```kotlin
import com.jermey.seal.ktor.certificateTransparency

// Android / JVM Desktop (OkHttp engine)
val client = HttpClient(OkHttp) {
    certificateTransparency {
        +"*.example.com"
        -"internal.example.com"
        failOnError = false
    }
}

// iOS (Darwin engine)
val client = HttpClient(Darwin) {
    certificateTransparency {
        +"*.example.com"
        -"internal.example.com"
        failOnError = false
    }
}

// Web (Js engine): nothing to add, the browser handles CT natively
val client = HttpClient(Js)
```

`certificateTransparency {}` takes the same options on Android, JVM Desktop and iOS. It configures the engine, so call it from platform source sets with the OkHttp or Darwin engine, not from common code.

> **Upgrading from 0.1.0:** `install(CertificateTransparency) {}` never added any checks and is now a compile error. Replace it with `certificateTransparency {}`.

For full guide, see [Ktor Integration](https://jermeyyy.github.io/seal/guides/ktor).

## OkHttp Integration

Seal checks each HTTPS request in an OkHttp network interceptor, on both **Android** and **JVM Desktop**. There are two ways to add it:

| | SCTs it checks | Your `sslSocketFactory` |
|---|---|---|
| `installCertificateTransparency {}` | Embedded in the certificate, and sent in the TLS extension | Replaced by one that uses Conscrypt and the system's trusted certificates |
| `addNetworkInterceptor(certificateTransparencyInterceptor {})` | Embedded in the certificate | Kept. Use this if you have your own trust manager |

```kotlin
import com.jermey.seal.jvm.okhttp.installCertificateTransparency

val client = OkHttpClient.Builder()
    .installCertificateTransparency {
        +"*.example.com"
        -"internal.example.com"
        policy = ChromeCtPolicy()
        failOnError = false
        logger = { host, result ->
            println("CT: $host: $result")
        }
    }
    .build()
```

**Conscrypt** comes with `seal-core` and is required for SCTs from the TLS extension, also with Ktor. Initialize it before you build the client. Otherwise, only embedded SCTs are checked:

```kotlin
import com.jermey.seal.jvm.ConscryptInitializer

// Android: in Application.onCreate()
// JVM Desktop: at program start
ConscryptInitializer.initialize()
```

Limits of the interceptor:

- It runs when the server has answered. With `failOnError = true`, your app doesn't get the response, but the request has already been sent. To refuse the connection before that, use the [TrustManager](#trustmanager-integration-android--jvm-desktop).
- OkHttp doesn't run network interceptors for WebSockets, so those connections aren't checked.
- Add it with `addNetworkInterceptor`, not `addInterceptor`, which runs before there is a connection to check.

For full guide, see [OkHttp Integration](https://jermeyyy.github.io/seal/guides/okhttp).

## Certificate Pinning

Certificate Transparency checks that a certificate was publicly logged. Pinning goes further: your app accepts only the public keys you list, even if a certificate authority issues a certificate to someone else. Use it alone or together with CT, on Android, JVM Desktop and iOS. Browsers don't allow it.

Pins are downloaded from your server, so you can change certificates without an app release. They are always signed, so someone who takes over the server still can't change them.

```kotlin
// OkHttp. With Ktor: HttpClient(OkHttp or Darwin) { certificatePinning { ... } }
val client = OkHttpClient.Builder()
    .installCertificatePinning {
        +"api.example.com"
        signingKey = "MFkwEwYHKoZIzj0C..."
        pinServer = "https://pins.example.com/seal-pins.json"
    }
    .build()
```

For your own API, replace `pinServer` with lambdas. `parsePins` runs only after Seal has verified the signature, and isn't needed if the payload uses Seal's format:

```kotlin
downloadPins {
    val response = plainClient.get("https://api.example.com/v2/security") // a client without these pins
    SignedPins(response.bodyAsBytes(), Base64.decode(response.headers["X-Signature"]!!))
}
parsePins { payload -> myFormat(payload) } // returns a PinSet
```

On iOS without Ktor, pass a `CertificatePinVerifier` to `UrlSessionTrustHandler` and call its `handleChallenge` from your `URLSessionDelegate`.

Without any pins, connections to pinned hosts fail. Set `bundledPins` so that the first launch works while the pin server is down, and `pinStore` to keep downloaded pins after the app stops. For a first rollout, set `reportOnly = true` and watch `logger`.

### Publishing Pins

[`scripts/seal-pins.sh`](scripts/seal-pins.sh) needs only `openssl`:

```bash
scripts/seal-pins.sh keygen signing.pem      # once: prints the public key for `signingKey`
scripts/seal-pins.sh pin certificate.pem     # prints the pin of a certificate or key
scripts/seal-pins.sh sign pins.json signing.pem > seal-pins.json
```

`pins.json` lists the pins, as standard `sha256/` or plain Base64 SHA-256 hashes of the public key:

```json
{
  "format": 1,
  "sequence": 1,
  "hosts": [
    { "host": "api.example.com", "current": ["sha256/..."], "next": ["sha256/..."] }
  ]
}
```

Keep `signing.pem` off the pin server. Create a second signing key, store it somewhere else and set it as `backupSigningKey`, so that you can recover if you lose the first.

### Rotating Certificates

A renewed certificate that keeps the same key needs no change. To change the key:

1. **Before you need it**, create the next key, store it away from the server and publish its pin in `next`. Seal requires this.
2. **Switch** the server to a certificate for the next key. Apps accept both `current` and `next`.
3. **When every server has switched**, publish a file with the new key in `current`, another new key in `next`, and a higher `sequence`.

Apps look for new pins once a day, or after the optional `refreshAfter` time, and also when no pin matches. If you lose both keys, publish a file with new pins: apps download it as soon as no pin matches. To switch pinning off for a host, publish `"enforce": false` for it.

Always raise `sequence` when the pins change. Apps reject a lower number, and changed pins under the same number.

## TrustManager Integration (Android & JVM Desktop)

`CTTrustManager` checks certificates during the TLS handshake, after the system's own checks. With `failOnError = true`, it refuses the connection before any request is sent. It checks embedded SCTs only:

```kotlin
import com.jermey.seal.jvm.trust.CTTrustManagerFactory

val ctTrustManager = CTTrustManagerFactory.create {
    +"*.example.com"
    failOnError = false // true is not recommended in 0.2.0, see the FAQ
}

// Use with SSLContext, OkHttp, or any TLS library
val sslContext = SSLContext.getInstance("TLS")
sslContext.init(null, arrayOf(ctTrustManager), null)
```

## Configuration Reference

OkHttp, Ktor, `CTTrustManagerFactory` and `ctConfiguration {}` share the same DSL (`CTConfigurationBuilder`):

```kotlin
installCertificateTransparency {
    // ── Host Filtering ──────────────────────────────────────────────
    +"*.example.com"          // include hosts matching pattern
    -"internal.example.com"   // exclude specific hosts (takes precedence)
    // If no includes are specified, all hosts are checked.

    // ── Policy ──────────────────────────────────────────────────────
    policy = ChromeCtPolicy()   // or AppleCtPolicy(), or a custom CTPolicy

    // ── Failure Mode ────────────────────────────────────────────────
    failOnError = false         // false = fail-open (default), true = fail-closed

    // ── Logging ─────────────────────────────────────────────────────
    logger = { host, result ->
        println("CT: $host -> $result")
    }
    debugLogger = { message ->  // optional: details of each verification step. Not in 0.2.0, which prints them to the console
        println("SealCT: $message")
    }

    // ── Log List ────────────────────────────────────────────────────
    logListNetworkDataSource = myLogListSource   // your source for a newer list. Without it, Seal uses its built-in list
    logListCache = myDiskCache   // keeps lists from that source. In memory by default
    logListMaxAge = 70.days      // age at which Seal asks your source again. 70 days by default
}
```

`logListUrl` also exists, but has no effect: Seal doesn't download it. Your `LogListDataSource` returns JSON in the format of Google's v3 log list. Seal doesn't check a signature on it, so your source has to make sure that the list is genuine.

To keep the downloaded list between launches, set `logListCache` to `AndroidDiskCache(context)`, `IosDiskCache()` or `JvmDiskLogListCache()`.

### Host Patterns

| Pattern | Matches | Does NOT Match |
|---------|---------|----------------|
| `+"api.example.com"` | `api.example.com` | Any other host |
| `+"*.example.com"` | `api.example.com`, `www.example.com` | `example.com`, `deep.sub.example.com` |
| `+"**.example.com"` | `api.example.com`, `deep.sub.example.com` | `example.com` |
| No includes specified | All hosts | — |
| `-"internal.example.com"` | Excluded (even if another pattern includes it) | — |

Excludes always take precedence over includes.

For full reference, see [Configuration](https://jermeyyy.github.io/seal/guides/configuration).

## CT Policy Selection

By default, Seal uses `ChromeCtPolicy`. Both built-in policies require SCTs from at least two different log
operators, and differ in how they count SCTs:

| Policy | Lifetime ≤ 180 days | Lifetime > 180 days | SCTs sent in the TLS handshake |
|--------|---------------------|---------------------|--------------------------------|
| `ChromeCtPolicy` | ≥ 2 | ≥ 3 | Judged separately from embedded SCTs, ≥ 2 for any lifetime |
| `AppleCtPolicy` | ≥ 2 | ≥ 3 | Counted together with embedded SCTs |

Both policies accept SCTs from every log in the list except rejected ones.

To use Apple's policy:

```kotlin
installCertificateTransparency {
    useApplePolicy() // or: policy = AppleCtPolicy()
}
```

## Custom Policies

Seal ships with two built-in CT policies:

| Policy | Description |
|--------|-------------|
| `ChromeCtPolicy()` | Chrome's rules for the number of SCTs and operators (default) |
| `AppleCtPolicy()` | Apple's rules for the number of SCTs and operators |

You can implement a custom policy by implementing the `CTPolicy` interface:

```kotlin
val custom = CTPolicy { certificateLifetimeDays, sctResults ->
    val validFromDistinct = sctResults
        .filterIsInstance<SctVerificationResult.Valid>()
        .distinctBy { it.logOperator }
    if (validFromDistinct.size >= 2) {
        VerificationResult.Success.Trusted(validFromDistinct)
    } else {
        VerificationResult.Failure.TooFewDistinctOperators(
            found = validFromDistinct.size,
            required = 2,
        )
    }
}
```

For more details, see [Custom Policies](https://jermeyyy.github.io/seal/guides/custom-policies).

## iOS

### SecTrust Integration

`IosCertificateTransparencyVerifier` first checks the embedded SCTs against your policy. If that fails, it asks iOS, which also sees SCTs from the TLS extension and OCSP. If iOS confirms CT, the result is `Success.OsVerified`, even if your policy wasn't met:

```kotlin
import com.jermey.seal.ios.IosCertificateTransparencyVerifier

val configuration = ctConfiguration {
    logger = { host, result -> println("CT: $host: $result") }
}
val verifier = IosCertificateTransparencyVerifier(configuration)
val result = verifier.verify(secTrust, host) // suspend function
```

### URLSession Delegate

`UrlSessionCtHelper` wraps CT verification for use in a `URLSessionDelegate`. It runs before the request is sent, and only adds to the system's own certificate checks. It blocks the calling thread while it checks. To avoid that, or to add certificate pinning, pass it to `UrlSessionTrustHandler` as `ctHelper`:

```kotlin
import com.jermey.seal.ios.urlsession.UrlSessionCtHelper

val helper = UrlSessionCtHelper(configuration, verifier)

// In your URLSessionDelegate:
override fun URLSession(
    session: NSURLSession,
    didReceiveChallenge: NSURLAuthenticationChallenge,
    completionHandler: (NSURLSessionAuthChallengeDisposition, NSURLCredential?) -> Unit,
) {
    val (disposition, credential) = helper.handleServerTrustChallenge(didReceiveChallenge)
    completionHandler(disposition, credential)
}
```

### Ktor Darwin Engine

For Ktor-based iOS apps, call `certificateTransparency {}` in `HttpClient(Darwin) {}`. No other iOS setup is required.

For full guide, see [iOS Integration](https://jermeyyy.github.io/seal/guides/ios).

## Verification Results

Seal reports results through a sealed class hierarchy:

```kotlin
sealed class VerificationResult {
    sealed class Success : VerificationResult() {
        data class Trusted(val validScts: List<SctVerificationResult.Valid>)
        data class OsVerified(              // iOS: confirmed by the system, not by your policy
            val platform: String,
            val ctConfirmed: Boolean,
            val coreVerificationResult: VerificationResult?,
        )
        data object DisabledForHost         // host not selected by your patterns
        data object InsecureConnection      // not reported yet
        data object DisabledStaleLogList    // not reported yet
    }
    sealed class Failure : VerificationResult() {
        data object NoScts                  // no SCTs found
        data class TooFewSctsTrusted(val found: Int, val required: Int)
        data class TooFewDistinctOperators(val found: Int, val required: Int)
        data class LogServersFailed(val sctResults: List<SctVerificationResult>)
        data class UnknownError(val cause: Throwable)
    }
}
```

Unencrypted requests aren't checked. An outdated log list is used as it is, without a special result.

## Platform Notes

### Android

| | |
|---|---|
| **Min SDK** | 24 (Android 7.0) |
| **SCT Methods** | Embedded, TLS extension |
| **Conscrypt** | Comes with `seal-core`. Required for TLS extension SCTs |

### iOS

| | |
|---|---|
| **Min Target** | iOS 15+ |
| **Embedded SCTs** | Verified by Seal against its log list |
| **TLS / OCSP SCTs** | Checked by iOS. Seal reads the result from `SecTrustCopyResult` |

### JVM Desktop

| | |
|---|---|
| **JVM Target** | 11+ |
| **SCT Methods** | Embedded, TLS extension |
| **Conscrypt** | Comes with `seal-core` (`conscrypt-openjdk-uber`). Required for TLS extension SCTs |
| **Disk Cache** | `JvmDiskLogListCache`, if you set it as `logListCache`. Stores in `~/.seal/cache` by default |

### Web (wasmJs)

| | |
|---|---|
| **Runtime** | Modern browsers with WebAssembly support |
| **CT Verification** | Left to the browser. Seal checks and reports nothing |
| **Note** | Browsers don't show certificates to web code, and not every browser enforces CT |

## API Documentation

Full KDoc API documentation is available at: **[jermeyyy.github.io/seal/api/](https://jermeyyy.github.io/seal/api/)**

## Demo App

The repository includes a Compose Multiplatform demo app targeting Android, iOS, JVM Desktop, and Web.

```shell
# Android
./gradlew :androidApp:installDebug

# JVM Desktop
./gradlew :composeApp:run

# Web (wasmJs)
./gradlew :composeApp:wasmJsBrowserDevelopmentRun

# iOS — open in Xcode
open iosApp/iosApp.xcodeproj
```

The demo app makes HTTPS requests and displays their CT verification results. It also has a certificate pinning screen. The web version only makes the requests, because browsers don't let it check certificates.

## FAQ / Troubleshooting

<details>
<summary><strong>Why must it be a network interceptor?</strong></summary>

OkHttp network interceptors run *after* the TLS handshake, which means the certificate chain is available for inspection.
Application interceptors run before the connection is established and cannot access TLS state.

</details>

<details>
<summary><strong>What happens when CT verification fails?</strong></summary>

By default (`failOnError = false`), failures are reported through the `logger` callback but the connection proceeds normally (fail-open).
With `failOnError = true`, it depends on the integration:

- **OkHttp, also through Ktor:** the call fails with an `SSLPeerUnverifiedException`. The request has already been sent by then, but your app doesn't get the response.
- **`CTTrustManager`:** the TLS handshake fails, before a request is sent.
- **iOS:** the connection is cancelled, before a request is sent.

> **Not recommended in 0.2.0:** the built-in log list is from 7 February 2026 and doesn't update itself, so with `failOnError = true`
> your app can start refusing websites with valid certificates.

</details>

<details>
<summary><strong>Do I need Conscrypt?</strong></summary>

On **Android** and **JVM Desktop**, Conscrypt is required for SCTs from the TLS extension. It comes with `seal-core`, but you have to call `ConscryptInitializer.initialize()` before you build the client. Without that, only embedded SCTs are verified. Most certificates have embedded SCTs.

On **iOS** and **Web**, Conscrypt is not used.

</details>

<details>
<summary><strong>What if the log list is stale or unavailable?</strong></summary>

In 0.2.0, Seal uses the log list built into it, from 7 February 2026, unless you supply another with `logListNetworkDataSource`. It doesn't download a newer one itself, and `logListUrl` has no effect.
As websites move to newer logs, valid certificates will start to fail the check. With the default `failOnError = false`, that is only reported and connections are not blocked.

</details>

<details>
<summary><strong>Does this library pin certificates?</strong></summary>

Only if you ask it to. Certificate Transparency checks that certificates were publicly logged, and is separate from pinning, which
restricts which certificates are accepted. See [Certificate Pinning](#certificate-pinning).

</details>

<details>
<summary><strong>Does the web target actually verify CT?</strong></summary>

No. Browsers don't show certificates to web code, so Seal can't check them there, and CT is up to the browser.
The wasmJs target lets shared code use Seal's types, such as `CTConfigurationBuilder`. It has no `certificateTransparency {}`, and its crypto functions throw an `UnsupportedOperationException`.

</details>

## Building

```shell
# Build all modules
./gradlew assemble

# Run all tests
./gradlew allTests

# Build the demo app (Android)
./gradlew :androidApp:assembleDebug

# Run the demo app (Desktop)
./gradlew :composeApp:run

# Run the demo app (Web)
./gradlew :composeApp:wasmJsBrowserDevelopmentRun

# Generate API documentation in build/dokka/html
./gradlew dokkaGeneratePublicationHtml
```

For the iOS demo app, open `iosApp/iosApp.xcodeproj` in Xcode and run from there.

## Contributing

Contributions are welcome! Please open an issue first to discuss what you'd like to change.

1. Fork the repository
2. Create a feature branch (`git checkout -b feature/my-feature`)
3. Commit your changes (`git commit -am 'Add my feature'`)
4. Push to the branch (`git push origin feature/my-feature`)
5. Open a Pull Request

Please ensure all tests pass (`./gradlew allTests`) and follow the existing code style.

## License

This project is licensed under the MIT License - see the [LICENSE](LICENSE) file for details.

---

[Documentation](https://jermeyyy.github.io/seal/) · [API Reference](https://jermeyyy.github.io/seal/api/) · [Certificate Transparency](https://certificate.transparency.dev/) · [Kotlin Multiplatform](https://www.jetbrains.com/help/kotlin-multiplatform-dev/get-started.html)
