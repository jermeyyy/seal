---
name: kmp-testing
description: How Seal writes tests - kotlin.test classes in seal-core commonTest and JUnit/MockWebServer tests in jvmSharedTest, what is worth testing in parsing, verification, policy and log list code, and how to run a single test. Use when adding or fixing tests.
---

# Testing (Seal)

## What to test

Test logic that is **easy to get wrong**: ASN.1/X.509/SCT parsing (valid, truncated and malformed input), SCT signature
verification, policy rules at their boundaries, host matching, log list parsing and cache fallback, configuration
defaults and fail-open versus `failOnError`. For every security check, cover a rejected input as well as an accepted one.
Skip tests that restate the implementation or check constants.

## Layout and style

- Common: `seal-core/src/commonTest/kotlin/com/jermey/seal/core/<package>/<Subject>Test.kt`. Runs on every target.
- Android/JVM shared code: `seal-core/src/jvmSharedTest/kotlin/com/jermey/seal/jvm/…`, with OkHttp `MockWebServer`. It
  runs through `jvmTest`.
- `kotlin.test`: a class with `@Test` functions and `assertEquals`, `assertIs`, `assertFailsWith`. Use `runTest` from
  `kotlinx-coroutines-test` for suspend code.
- Copy the closest existing test: `PolicyTest`, `Asn1ParserTest`, `SctDeserializerTest`, `LogListServiceTest`,
  `CertificateTransparencyVerifierTest`, `CertificateTransparencyInterceptorTest`.
- Write small fakes by hand; don't add a mocking library. Tests must not depend on the network.

## Running

- One class: `.claude/scripts/gradlew-serial :seal-core:jvmTest --tests "<fqcn>"`
- iOS: `.claude/scripts/gradlew-serial :seal-core:iosSimulatorArm64Test`
