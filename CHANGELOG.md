# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Added
- `debugLogger` in the Certificate Transparency configuration: receives diagnostic messages about each verification step, such as which SCTs were found and why one was rejected. Off by default.

### Fixed
- Documentation: the README, website and API docs now describe what Seal does. They wrongly said that SCTs inside stapled OCSP responses are checked on Android and desktop, and that Seal reports CT results in the browser. They now also say that `failOnError = true` with OkHttp refuses the response after the request has been sent.
- Certificate Transparency checks no longer print to the app's console. To see those messages again, set `debugLogger = { println("SealCT: $it") }`.

## [0.2.0] - 2026-12-30

This release fixes a security problem on iOS. If your iOS app uses 0.1.0, update to this version and follow the migration guide below.

### Known limitation
- Seal checks certificates against a built-in list of trusted certificate logs from 7 February 2026, and doesn't download a newer one unless you supply it with `logListNetworkDataSource`: `logListUrl` has no effect. As websites move to newer logs, their valid certificates will start to fail the check. Keep the default `failOnError = false`, which only reports failures, until a later release brings an updated list. This doesn't affect certificate pinning.

### Security
- iOS: leave server trust evaluation to the system. Previously, a certificate could be accepted without the system checks when the host was excluded from CT checks or when CT verification succeeded. This allowed self-signed, expired and wrong-host certificates that iOS would reject. Affects `certificateTransparency {}` with the Ktor Darwin engine and `UrlSessionCtHelper`.

### Added
- Dynamic certificate pinning (`com.jermey.seal.core.pinning`): download signed pins from your own API with the `downloadPins` and `parsePins` lambdas, or from a file in the built-in format with `pinServer`, and check certificate chains against them with `CertificatePinVerifier`.
- `OkHttpClient.Builder.installCertificatePinning {}` for Android and desktop: refuses a pinned host's connection before any request is sent if no pin matches. Covers WebSockets, reused connections and unencrypted requests.
- `UrlSessionTrustHandler` for iOS: answers URLSession's server trust challenges with certificate pinning, Certificate Transparency or both.
- Ktor: `certificatePinning {}` for the OkHttp engine on Android and desktop and the Darwin engine on iOS. In the browser it is a compile error, because pinning isn't possible there.
- `scripts/seal-pins.sh`: creates signing keys, computes pins and signs pin files. Needs only OpenSSL.
- Demo app: a certificate pinning screen.
- **JVM Desktop target** — `seal-core` and `seal-ktor` now support JVM desktop applications
- **wasmJs Browser target** — `seal-core` and `seal-ktor` now support Kotlin/Wasm in the browser
- `JvmDiskLogListCache` — persistent disk cache for JVM desktop (defaults to `~/.seal/cache`)
- `jvmSharedMain` source set — shared code between Android and JVM Desktop (OkHttp, Conscrypt, TrustManager)
- Compose Desktop demo app target (`./gradlew :composeApp:run`)
- Compose wasmJs demo app target (`./gradlew :composeApp:wasmJsBrowserDevelopmentRun`)
- `CTTrustManager` and `CTTrustManagerFactory` now available on JVM Desktop

### Fixed
- `ChromeCtPolicy`, the default policy, now follows Chrome's current rules. Previously it required an SCT from a Google log, so valid certificates failed with "Too few distinct operators" and were refused with `failOnError = true`. Any two different log operators are now enough. It also needs 2 SCTs instead of 3 for a lifetime of exactly 180 days, judges SCTs from the TLS handshake separately from embedded ones (2 are enough for any lifetime), counts embedded SCTs from the same log once, and no longer counts an unknown operator as a distinct one.
- Android and JVM: SCTs sent in the TLS extension are now requested and read. Previously Seal never asked the server for them and could not read them from Conscrypt's session, so only SCTs embedded in the certificate counted.

### Changed
- **BREAKING:** Ktor: `install(CertificateTransparency)` is now a compile error. It never added any checks, on any platform, also in 0.1.0. Use `certificateTransparency {}` with the OkHttp or Darwin engine instead, from platform code. It takes the same options.
- **Minimum requirements for apps that use Seal:** Kotlin 2.5 (2.4 is enough for apps that only target Android or the JVM) and Android `compileSdk` 37.
- **BREAKING:** `seal-android` module removed — all Android platform code consolidated into `seal-core`
- **BREAKING:** `seal-ios` module removed — all iOS platform code consolidated into `seal-core`
- **BREAKING:** Package renames for shared JVM code:
  - `com.jermey.seal.android.okhttp.*` → `com.jermey.seal.jvm.okhttp.*`
  - `com.jermey.seal.android.trust.*` → `com.jermey.seal.jvm.trust.*`
  - `com.jermey.seal.android.ConscryptInitializer` → `com.jermey.seal.jvm.ConscryptInitializer`
  - `com.jermey.seal.android.chain.*` → `com.jermey.seal.jvm.chain.*`
  - `com.jermey.seal.android.conscrypt.*` → `com.jermey.seal.jvm.conscrypt.*`
- `OcspResponseParser` moved from `seal-android` to `seal-core` common code (`com.jermey.seal.core.parser`)
- iOS platform code packages unchanged (`com.jermey.seal.ios.*`)
- Android convenience wrappers (`AndroidDiskCache`) package unchanged (`com.jermey.seal.android.cache`)
- iOS with Ktor: `certificateTransparency {}` keeps an engine `handleChallenge` that was set before it, and runs it after Seal's checks. Previously it replaced that handler.
- Updated the toolchain and dependencies: Kotlin 2.5.0, Ktor 3.6.3, OkHttp 5.5.1, Conscrypt 2.10.0, kotlinx-serialization 1.13.0, kotlinx-datetime 0.9.1, kotlinx-io 0.9.3 and kotlinx-coroutines 1.11.0.
- The license is now MIT. 0.1.0 was published under Apache 2.0.

### Migration Guide
1. Update your build to Kotlin 2.5 (2.4 is enough if you only target Android or the JVM) and Android `compileSdk` 37
2. Remove `seal-android` and `seal-ios` dependencies — replace with just `seal-core`
3. Update imports:
   - `com.jermey.seal.android.okhttp.certificateTransparencyInterceptor` → `com.jermey.seal.jvm.okhttp.certificateTransparencyInterceptor`
   - `com.jermey.seal.android.okhttp.installCertificateTransparency` → `com.jermey.seal.jvm.okhttp.installCertificateTransparency`
   - `com.jermey.seal.android.trust.CTTrustManagerFactory` → `com.jermey.seal.jvm.trust.CTTrustManagerFactory`
   - `com.jermey.seal.android.ConscryptInitializer` → `com.jermey.seal.jvm.ConscryptInitializer`
4. iOS imports remain the same (`com.jermey.seal.ios.*`)
5. Ktor: replace `install(CertificateTransparency) {}` with `certificateTransparency {}` in `HttpClient(OkHttp) {}` or `HttpClient(Darwin) {}`, in platform code. In the browser, remove the call.

## [0.1.0] - 2026-02-08

### Added
- Initial release
