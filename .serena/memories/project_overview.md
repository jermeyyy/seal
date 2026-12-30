# Seal — Project Overview

## Purpose
Seal is a **Kotlin Multiplatform (KMP) Certificate Transparency (CT) verification library** for Android, iOS, JVM Desktop, and Web (wasmJs). It verifies Signed Certificate Timestamps (SCTs) to ensure TLS certificates have been publicly logged, protecting against misissued certificates.

## Current State (as of 2026-02-10)
The project is **fully implemented** — all 8 implementation phases are complete. Both library modules (`seal-core`, `seal-ktor`) are implemented, tested (core has 12 test classes), and configured for Maven Central publishing. A full-featured demo app exists in `composeApp` + `androidApp`. A documentation website exists under `docs/site/`. Current version: **0.1.0** (initial release, 2026-02-08).

## Architecture
| Module | Type | Targets | Purpose |
|--------|------|---------|---------|
| `:seal-core` | KMP library | Android, iOS, JVM, wasmJs | Data models, ASN.1/SCT parsing, X.509 parsing, verification engine, CT policies, log list management, OkHttp interceptor, Conscrypt integration, SecTrust evaluation, URLSession helpers |
| `:seal-ktor` | KMP library | Android, iOS, JVM, wasmJs | Ktor HttpClient plugin bridging platform implementations |
| `:composeApp` | KMP app | Android, iOS, JVM Desktop, Web | Demo application (MVI + Compose Multiplatform) |
| `:androidApp` | Android app | Android | Android host activity for demo app |

## Key Design Decisions
- **Fail-open default** — connections are never blocked by CT failures unless user opts into fail-closed
- **Conscrypt required on Android** — for TLS extension and OCSP SCT access
- **Lenient JSON parsing** — `ignoreUnknownKeys = true`, tolerant of schema evolution
- **Hybrid iOS verification** — manual verification of embedded SCTs, OS-level for TLS/OCSP
- **Pure Kotlin ASN.1 parser** — no Bouncy Castle, works in commonMain
- **Bundled log list** — works offline immediately via embedded fallback
- **`explicitApi()` mode** — clean public API surface for Maven Central
- **Convention plugin** — `seal.publishing` in build-logic for Maven Central publishing

## Tech Stack
- **Kotlin**: 2.5.0
- **Compose Multiplatform**: 1.13.0
- **AGP**: 9.5.3
- **Android minSdk**: 24, compileSdk: 37 (demo 37.2), targetSdk: 36
- **iOS targets**: iosArm64, iosSimulatorArm64
- **JVM Desktop**: JVM target via Conscrypt openjdk-uber
- **Web**: wasmJs (browser-native CT; audit mode only)
- **kotlinx-serialization-json**: 1.13.0
- **kotlinx-datetime**: 0.9.1
- **kotlinx-io**: 0.9.3
- **kotlinx-coroutines**: 1.11.0
- **Ktor**: 3.6.3
- **OkHttp**: 4.12.0
- **Conscrypt**: 2.5.3
- **Demo app**: FlowMVI 3.4.0, Koin 4.2.2, Quo Vadis 0.4.3
- **Publishing**: Dokka 2.3.1, Vanniktech Maven Publish 0.37.0

## Repository
- Owner: jermeyyy
- Name: seal
- Branch: main
- License: MIT
- Base package: `com.jermey.seal`
- Publishing group: `io.github.jermeyyy.seal`
