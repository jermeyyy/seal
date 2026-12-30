import { LIBRARY_VERSION, MAVEN_ARTIFACTS } from './constants';

// Helper for artifact coordinates with version
function getArtifactCoordinate(key: keyof typeof MAVEN_ARTIFACTS): string {
  return `${MAVEN_ARTIFACTS[key]}:${LIBRARY_VERSION}`;
}

// ============================================================================
// INSTALLATION EXAMPLES
// ============================================================================

export const versionCatalogConfig = `[versions]
seal = "${LIBRARY_VERSION}"

[libraries]
seal-core = { module = "${MAVEN_ARTIFACTS.core}", version.ref = "seal" }
seal-ktor = { module = "${MAVEN_ARTIFACTS.ktor}", version.ref = "seal" }`;

export const gradleDependencies = `kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation("${getArtifactCoordinate('core')}")
            // Only needed if using Ktor
            implementation("${getArtifactCoordinate('ktor')}")
        }
    }
}`;

// ============================================================================
// OKHTTP EXAMPLES
// ============================================================================

export const okhttpBasicExample = `val client = OkHttpClient.Builder()
    .addNetworkInterceptor(
        certificateTransparencyInterceptor {
            // Include all hosts by default
        }
    )
    .build()

val response = client.newCall(
    Request.Builder()
        .url("https://www.google.com")
        .build()
).execute()`;

export const okhttpDslExample = `val client = OkHttpClient.Builder()
    .addNetworkInterceptor(
        certificateTransparencyInterceptor {
            // Include specific hosts
            +"*.google.com"
            +"*.github.com"
            
            // Exclude hosts
            -"internal.example.com"
            
            // Fail-open (default) or fail-closed
            failOnError = false
            
            // Log verification results
            logger = { host, result ->
                println("CT verification for \$host: \$result")
            }
        }
    )
    .build()`;

export const okhttpNetworkInterceptorNote = `// IMPORTANT: Must be a NETWORK interceptor, not an application interceptor
// Network interceptors have access to the TLS connection details needed for CT verification

// ✅ Correct
client.addNetworkInterceptor(certificateTransparencyInterceptor { })

// ❌ Wrong - won't have access to TLS details
client.addInterceptor(certificateTransparencyInterceptor { })`;

// ============================================================================
// KTOR EXAMPLES
// ============================================================================

export const ktorBasicExample = `val client = HttpClient(OkHttp) {  // HttpClient(Darwin) on iOS
    certificateTransparency {
        // Include all hosts by default
    }
}

val response: HttpResponse = client.get("https://www.google.com")`;

export const ktorDslExample = `val client = HttpClient(OkHttp) {
    certificateTransparency {
        // Include specific hosts
        +"*.google.com"
        +"*.github.com"
        
        // Exclude hosts  
        -"internal.example.com"
        
        // Fail-open (default) or fail-closed
        failOnError = false
        
        // Log verification results
        logger = { host, result ->
            println("CT: \$host -> \$result")
        }
    }
}`;

export const ktorMultiplatformExample = `// commonMain
expect fun createHttpClient(): HttpClient

val sealConfig: CTConfigurationBuilder.() -> Unit = {
    +"*.example.com"
}

// androidMain and jvmMain (Conscrypt for SCT extraction)
actual fun createHttpClient() = HttpClient(OkHttp) {
    certificateTransparency(sealConfig)
}

// iosMain (SecTrust for CT verification)
actual fun createHttpClient() = HttpClient(Darwin) {
    certificateTransparency(sealConfig)
}

// wasmJsMain (CT is handled natively by the browser)
actual fun createHttpClient() = HttpClient(Js)`;

// ============================================================================
// CUSTOM POLICIES EXAMPLES
// ============================================================================

export const customPolicyExample = `// Use Chrome's CT policy (default)
val chromePolicy = ChromeCtPolicy()

// Use Apple's CT policy
val applePolicy = AppleCtPolicy()

// Apply in configuration
certificateTransparencyInterceptor {
    policy = applePolicy
}`;

export const customPolicyCreationExample = `// Create a custom CT policy
val myPolicy = CTPolicy { certificateLifetimeDays, sctResults ->
    val validScts = sctResults.filterIsInstance<SctVerificationResult.Valid>()
    
    if (validScts.isEmpty()) {
        VerificationResult.Failure.NoScts
    } else if (validScts.size < 2) {
        VerificationResult.Failure.TooFewSctsTrusted(validScts.map { it.sct })
    } else {
        VerificationResult.Success.Trusted(validScts.map { it.sct })
    }
}`;

export const customPolicyUsageExample = `// Use the custom policy with OkHttp
certificateTransparencyInterceptor {
    policy = myPolicy
}

// Or with Ktor
HttpClient(OkHttp) {
    certificateTransparency {
        policy = myPolicy
    }
}`;

// ============================================================================
// iOS EXAMPLES
// ============================================================================

export const iosUrlSessionExample = `// iOS uses SecTrust for CT verification
// Set it up on the Ktor Darwin engine

val client = HttpClient(Darwin) {
    certificateTransparency {
        +"*.example.com"
        failOnError = false
    }
}`;

// ============================================================================
// CONFIGURATION EXAMPLES
// ============================================================================

export const configurationFullExample = `certificateTransparencyInterceptor {
    // Host matching
    +"*.google.com"           // Include hosts matching pattern
    +"*.github.com"
    -"internal.example.com"   // Exclude specific hosts
    
    // CT Policy
    policy = ChromeCtPolicy() // or AppleCtPolicy()
    
    // Error handling
    failOnError = false       // false = fail-open (default), true = fail-closed
    
    // Logging
    logger = { host, result ->
        when (result) {
            is VerificationResult.Success -> 
                println("✅ CT passed for \$host")
            is VerificationResult.Failure -> 
                println("❌ CT failed for \$host: \$result")
        }
    }
    
    // Log list configuration
    logListNetworkDataSource = myLogListSource // the built-in list doesn't update itself
    logListMaxAge = 70.days
    
    // Optional custom cache
    logListCache = myCustomCache
}`;

// Type for code example keys
export type CodeExampleKey = keyof typeof codeExamples;

// Export as object for dynamic access
export const codeExamples = {
  versionCatalogConfig,
  gradleDependencies,
  okhttpBasicExample,
  okhttpDslExample,
  okhttpNetworkInterceptorNote,
  ktorBasicExample,
  ktorDslExample,
  ktorMultiplatformExample,
  customPolicyExample,
  customPolicyCreationExample,
  customPolicyUsageExample,
  iosUrlSessionExample,
  configurationFullExample,
} as const;
