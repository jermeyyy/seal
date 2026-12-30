---
name: kmp-verify
description: Verification ladder for Seal - which Gradle tasks to run (JVM tests, iOS and wasmJs compile/tests, Android compile, demo builds, docs), in what order, and how to read failures. Use after any Kotlin/Gradle change and before reporting a task as done.
---

# Verification ladder (Seal)

Run the **narrowest** step that covers your change, then climb only as far as the change requires. Run from the repo root
and always use module paths.

**Agents always call Gradle through `.claude/scripts/gradlew-serial`.** It takes the same arguments as `./gradlew` and
holds a per-checkout lock, so parallel workers queue. `another agent is building; waiting for build lock…` is normal.

| Step | When | Tasks |
|---|---|---|
| 1. JVM tests (fastest; common + jvmShared tests) | Any change in `seal-core` | `:seal-core:jvmTest` |
| 2. Ktor plugin compile (it has no tests yet) | Changes in `seal-ktor` or to `seal-core` public API | `:seal-ktor:compileKotlinJvm` |
| 3. Android compile | `androidMain` or `jvmSharedMain` | `:seal-core:compileAndroidMain :seal-ktor:compileAndroidMain` |
| 4. iOS tests (need a Mac with Xcode) | `commonMain`, `iosMain`, expect/actual | `:seal-core:iosSimulatorArm64Test` |
| 5. Web compile | `commonMain`, `wasmJsMain`, expect/actual | `:seal-core:compileKotlinWasmJs :seal-ktor:compileKotlinWasmJs` |
| 6. Demo apps | Public API or demo changes | `:composeApp:desktopTest :androidApp:assembleDebug` |
| 7. All library tests | End of phase / before sign-off | `:seal-core:allTests :seal-ktor:allTests` |
| 8. API docs | KDoc or public API changes before a release | `dokkaGeneratePublicationHtml` |

Combine tasks into one invocation when you need several. Single test:
`.claude/scripts/gradlew-serial :seal-core:jvmTest --tests "com.jermey.seal.core.policy.PolicyTest"`.

## Facts and pitfalls

- **Trust Gradle, not IDE diagnostics:** KMP shows false IDE errors.
- The library modules have no Android unit test task; Android-specific code is only compiled, so say so in your report.
- Never run `clean` or stop the Gradle daemons: other workers may be building. Read the first error first.
- Configuration cache is on. If a build fails only with a configuration-cache error, retry once with
  `--no-configuration-cache` and report it.
- Test reports: `<module>/build/reports/tests/<task>/index.html`.
- Use `--console=plain -q` to keep output short.

## Reporting

Always report each command you ran with PASS/FAIL. On FAIL, include the first relevant error lines, and check whether the
failure was there before your change.
