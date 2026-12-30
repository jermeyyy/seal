# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Added
- Dynamic certificate pinning, shared part (`com.jermey.seal.core.pinning`): download signed pins from your own API with the `downloadPins` and `parsePins` lambdas, or from a file in the built-in format with `pinServer`, and check certificate chains against them with `CertificatePinVerifier`.
- `OkHttpClient.Builder.installCertificatePinning {}` for Android and desktop: refuses a pinned host's connection before any request is sent if no pin matches. Covers WebSockets, reused connections and unencrypted requests.
- `UrlSessionTrustHandler` for iOS: answers URLSession's server trust challenges with certificate pinning, Certificate Transparency or both.
- Ktor: `certificatePinning {}` for the OkHttp engine on Android and desktop and the Darwin engine on iOS. In the browser it is a compile error, because pinning isn't possible there.
- `scripts/seal-pins.sh`: creates signing keys, computes pins and signs pin files. Needs only OpenSSL.
- Demo app: a certificate pinning screen.

### Security
- iOS: leave server trust evaluation to the system. Previously, a certificate could be accepted without the system checks when the host was excluded from CT checks or when CT verification succeeded. This allowed self-signed, expired and wrong-host certificates that iOS would reject. Affects `certificateTransparency {}` with the Ktor Darwin engine and `UrlSessionCtHelper`.

### Fixed
- `ChromeCtPolicy`, the default policy, now follows Chrome's current rules. Previously it required an SCT from a Google log, so valid certificates failed with "Too few distinct operators" and were refused with `failOnError = true`. Any two different log operators are now enough. It also needs 2 SCTs instead of 3 for a lifetime of exactly 180 days, judges SCTs from the TLS handshake separately from embedded ones (2 are enough for any lifetime), counts embedded SCTs from the same log once, and no longer counts an unknown operator as a distinct one.
- Android and JVM: SCTs sent in the TLS extension are now requested and read. Previously Seal never asked the server for them and could not read them from Conscrypt's session, so only SCTs embedded in the certificate counted.

### Changed
- iOS with Ktor: `certificateTransparency {}` keeps an engine `handleChallenge` that was set before it, and runs it after Seal's checks. Previously it replaced that handler.
- **BREAKING:** Ktor: `install(CertificateTransparency)` is now a compile error. It never added any checks, on any platform, also in 0.1.0. Use `certificateTransparency {}` with the OkHttp or Darwin engine instead, from platform code. It takes the same options.
- Updated the toolchain and dependencies: Kotlin 2.5.0, Ktor 3.6.3, OkHttp 5.5.1, Conscrypt 2.10.0, kotlinx-serialization 1.13.0, kotlinx-datetime 0.9.1, kotlinx-io 0.9.3 and kotlinx-coroutines 1.11.0.
- **Minimum requirements for apps that use Seal:** Kotlin 2.5 (2.4 is enough for apps that only target Android or the JVM) and Android `compileSdk` 37.

## [0.2.0] - 2026-02-11

### Added
- **JVM Desktop target** — `seal-core` and `seal-ktor` now support JVM desktop applications
- **wasmJs Browser target** — `seal-core` and `seal-ktor` now support Kotlin/Wasm in the browser
- `JvmDiskLogListCache` — persistent disk cache for JVM desktop (defaults to `~/.seal/cache`)
- `jvmSharedMain` source set — shared code between Android and JVM Desktop (OkHttp, Conscrypt, TrustManager)
- Compose Desktop demo app target (`./gradlew :composeApp:run`)
- Compose wasmJs demo app target (`./gradlew :composeApp:wasmJsBrowserDevelopmentRun`)
- `CTTrustManager` and `CTTrustManagerFactory` now available on JVM Desktop

### Changed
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

### Migration Guide
1. Remove `seal-android` and `seal-ios` dependencies — replace with just `seal-core`
2. Update imports:
   - `com.jermey.seal.android.okhttp.certificateTransparencyInterceptor` → `com.jermey.seal.jvm.okhttp.certificateTransparencyInterceptor`
   - `com.jermey.seal.android.okhttp.installCertificateTransparency` → `com.jermey.seal.jvm.okhttp.installCertificateTransparency`
   - `com.jermey.seal.android.trust.CTTrustManagerFactory` → `com.jermey.seal.jvm.trust.CTTrustManagerFactory`
   - `com.jermey.seal.android.ConscryptInitializer` → `com.jermey.seal.jvm.ConscryptInitializer`
3. iOS imports remain the same (`com.jermey.seal.ios.*`)

## [0.1.0] - 2026-02-08

### Added
- Initial release
