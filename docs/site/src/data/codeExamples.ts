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

export const okhttpBasicExample = `// Once, before you build the client:
// in Application.onCreate() on Android, at program start on JVM Desktop
ConscryptInitializer.initialize()

val client = OkHttpClient.Builder()
    .installCertificateTransparency {
        // All hosts are checked by default
        logger = { host, result -> println("CT: $host -> $result") }
    }
    .build()

val response = client.newCall(
    Request.Builder()
        .url("https://www.google.com")
        .build()
).execute()`;

export const okhttpDslExample = `val client = OkHttpClient.Builder()
    .installCertificateTransparency {
        // Include specific hosts
        +"*.google.com"
        +"*.github.com"
        
        // Exclude hosts
        -"internal.example.com"
        
        // Fail-open (default) or fail-closed
        failOnError = false
        
        // Log verification results
        logger = { host, result ->
            println("CT verification for $host: $result")
        }
    }
    .build()`;

export const okhttpNetworkInterceptorNote = `// Keeps your own sslSocketFactory and trust manager. Checks only SCTs embedded in the certificate.
val client = OkHttpClient.Builder()
    .sslSocketFactory(mySocketFactory, myTrustManager)
    .addNetworkInterceptor(certificateTransparencyInterceptor { })
    .build()

// ❌ Wrong: addInterceptor() skips the check
// .addInterceptor(certificateTransparencyInterceptor { })`;

export const trustManagerExample = `val ctTrustManager = CTTrustManagerFactory.create {
    +"*.example.com"
}

val sslContext = SSLContext.getInstance("TLS")
sslContext.init(null, arrayOf(ctTrustManager), null)

val client = OkHttpClient.Builder()
    .sslSocketFactory(sslContext.socketFactory, ctTrustManager)
    .build()`;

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
            println("CT: $host -> $result")
        }
    }
}`;

export const ktorMultiplatformExample = `// commonMain
expect fun createHttpClient(): HttpClient

val sealConfig: CTConfigurationBuilder.() -> Unit = {
    +"*.example.com"
}

// androidMain and jvmMain. Call ConscryptInitializer.initialize() first, or only embedded SCTs are checked
actual fun createHttpClient() = HttpClient(OkHttp) {
    certificateTransparency(sealConfig)
}

// iosMain
actual fun createHttpClient() = HttpClient(Darwin) {
    certificateTransparency(sealConfig)
}

// wasmJsMain. Seal checks nothing here, CT is up to the browser
actual fun createHttpClient() = HttpClient(Js)`;

// ============================================================================
// CUSTOM POLICIES EXAMPLES
// ============================================================================

export const customPolicyExample = `// Use Chrome's CT policy (default)
val chromePolicy = ChromeCtPolicy()

// Use Apple's CT policy
val applePolicy = AppleCtPolicy()

// Apply in configuration
installCertificateTransparency {
    policy = applePolicy
}`;

export const customPolicyCreationExample = `// Create a custom CT policy
val myPolicy = CTPolicy { certificateLifetimeDays, sctResults ->
    val validScts = sctResults.filterIsInstance<SctVerificationResult.Valid>()
    
    if (validScts.isEmpty()) {
        VerificationResult.Failure.LogServersFailed(sctResults)
    } else if (validScts.size < 2) {
        VerificationResult.Failure.TooFewSctsTrusted(found = validScts.size, required = 2)
    } else {
        VerificationResult.Success.Trusted(validScts)
    }
}`;

export const customPolicyUsageExample = `// Use the custom policy with OkHttp
installCertificateTransparency {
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

export const iosUrlSessionExample = `val client = HttpClient(Darwin) {
    certificateTransparency {
        +"*.example.com"
        failOnError = false
    }
}`;

// ============================================================================
// CONFIGURATION EXAMPLES
// ============================================================================

export const configurationFullExample = `installCertificateTransparency {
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
                println("✅ CT passed for $host")
            is VerificationResult.Failure -> 
                println("❌ CT failed for $host: $result")
        }
    }
    debugLogger = { message -> println("SealCT: $message") } // not in 0.2.0
    
    // Log list configuration
    logListNetworkDataSource = myLogListSource // the built-in list doesn't update itself
    logListMaxAge = 70.days
    
    // Optional custom cache
    logListCache = myCustomCache
}`;

// ============================================================================
// CERTIFICATE PINNING EXAMPLES
// ============================================================================

export const pinningOkHttpExample = `val client = OkHttpClient.Builder()
    .installCertificatePinning {
        +"api.example.com"
        signingKey = "MFkwEwYHKoZIzj0C..."
        pinServer = "https://pins.example.com/seal-pins.json"
    }
    .build()`;

export const pinningKtorExample = `val client = HttpClient(OkHttp) {  // HttpClient(Darwin) on iOS
    certificatePinning {
        +"api.example.com"
        signingKey = "MFkwEwYHKoZIzj0C..."
        pinServer = "https://pins.example.com/seal-pins.json"
    }
    certificateTransparency { }  // optional
}`;

export const pinningSwiftExample = `// trustHandler is a UrlSessionTrustHandler with your CertificatePinVerifier
func urlSession(_ session: URLSession, didReceive challenge: URLAuthenticationChallenge,
                completionHandler: @escaping (URLSession.AuthChallengeDisposition, URLCredential?) -> Void) {
    trustHandler.handleChallenge(challenge: challenge, completionHandler: completionHandler)
}`;

export const pinningOwnApiExample = `certificatePinning {
    +"api.example.com"
    signingKey = "MFkwEwYHKoZIzj0C..."

    downloadPins {
        // plainClient must not use these pins itself
        val response = plainClient.get("https://api.example.com/v2/security")
        SignedPins(response.bodyAsBytes(), Base64.decode(response.headers["X-Signature"]!!))
    }
    // Runs only after Seal has verified the signature
    parsePins { payload ->
        val config = Json.decodeFromString<MyConfig>(payload.decodeToString())
        PinSet(
            sequence = config.version,
            hosts = listOf(HostPins("api.example.com", current = config.pins, next = config.nextPins)),
        )
    }
}`;

export const pinningScriptExample = `scripts/seal-pins.sh keygen signing.pem      # once: prints the public key for signingKey
scripts/seal-pins.sh pin certificate.pem     # prints the pin of a certificate or key
scripts/seal-pins.sh sign pins.json signing.pem > seal-pins.json`;

export const pinningFileExample = `{
  "format": 1,
  "sequence": 1,
  "hosts": [
    { "host": "api.example.com", "current": ["sha256/..."], "next": ["sha256/..."] }
  ]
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
  trustManagerExample,
  ktorBasicExample,
  ktorDslExample,
  ktorMultiplatformExample,
  customPolicyExample,
  customPolicyCreationExample,
  customPolicyUsageExample,
  iosUrlSessionExample,
  configurationFullExample,
  pinningOkHttpExample,
  pinningKtorExample,
  pinningSwiftExample,
  pinningOwnApiExample,
  pinningScriptExample,
  pinningFileExample,
} as const;
