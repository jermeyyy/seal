import { Link } from 'react-router-dom'
import CodeBlock from '@components/CodeBlock/CodeBlock'
import styles from './Demo.module.css'

const cloneRunCode = `# Clone the repository
git clone https://github.com/jermeyyy/seal.git
cd seal

# Run the Android demo app
./gradlew :androidApp:installDebug

# Run the Desktop demo app
./gradlew :composeApp:run

# Run the Web demo app
./gradlew :composeApp:wasmJsBrowserDevelopmentRun

# Run on iOS (macOS only)
open iosApp/iosApp.xcodeproj`

const demoAppCode = `// Simplified from CtVerificationRepository
val client = HttpClient(OkHttp) {
    certificateTransparency {
        // All hosts are checked by default
        failOnError = false
        
        // Collect the results
        logger = { host, result ->
            println("CT: $host -> $result")
        }
    }
}

// The logger is called with the result of this connection
client.get("https://www.google.com")`

export default function Demo() {
  return (
    <article className={styles.demo}>
      <h1>Demo Application</h1>
      <p className={styles.intro}>
        The Seal demo application showcases Certificate Transparency verification in action. 
        It checks real HTTPS connections on Android, iOS and JVM Desktop.
      </p>

      <section>
        <h2 id="screenshots">Screenshots</h2>
        <div className={styles.screenshotsGrid}>
          <div className={styles.screenshotCard}>
            <img src={`${import.meta.env.BASE_URL}demo-android.png`} alt="Seal demo app on Android" className={styles.screenshotImg} />
            <p className={styles.screenshotCaption}>Android</p>
          </div>
          <div className={styles.screenshotCard}>
            <img src={`${import.meta.env.BASE_URL}demo-ios.png`} alt="Seal demo app on iOS" className={styles.screenshotImg} />
            <p className={styles.screenshotCaption}>iOS</p>
          </div>
          <div className={styles.screenshotCard}>
            <img src={`${import.meta.env.BASE_URL}demo-desktop.png`} alt="Seal demo app on JVM Desktop" className={styles.screenshotImg} />
            <p className={styles.screenshotCaption}>JVM Desktop</p>
          </div>
          <div className={styles.screenshotCard}>
            <img src={`${import.meta.env.BASE_URL}demo-web.png`} alt="Seal demo app on Web" className={styles.screenshotImg} />
            <p className={styles.screenshotCaption}>Web</p>
          </div>
        </div>
      </section>

      <section>
        <h2 id="demo-features">Demo Features</h2>
        <div className={styles.featuresGrid}>
          <div className={styles.featureCard}>
            <h3>CT Verification</h3>
            <p>Real-time Certificate Transparency verification against live HTTPS endpoints.</p>
          </div>

          <div className={styles.featureCard}>
            <h3>SCT Details</h3>
            <p>View the SCTs, log IDs, and verification results for each connection.</p>
          </div>

          <div className={styles.featureCard}>
            <h3>Your Own URLs</h3>
            <p>Run the built-in list of websites, or enter a URL to check.</p>
          </div>

          <div className={styles.featureCard}>
            <h3>OkHttp and Ktor</h3>
            <p>Switch between both clients on Android and JVM Desktop.</p>
          </div>

          <div className={styles.featureCard}>
            <h3>Certificate Pinning</h3>
            <p>See what happens when a pin matches and when it doesn't.</p>
          </div>

          <div className={styles.featureCard}>
            <h3>Multiplatform</h3>
            <p>Same verification logic on Android (OkHttp), iOS (Darwin) and JVM Desktop (OkHttp). The Web version only makes the requests.</p>
          </div>
        </div>
      </section>

      <section>
        <h2 id="platform-behavior">Platform-Specific Behavior</h2>
        
        <div className={styles.platformGrid}>
          <div className={styles.platformCard}>
            <h3>Android</h3>
            <ul>
              <li><strong>HTTP Client:</strong> OkHttp with network interceptor</li>
              <li><strong>SCT Source:</strong> Certificate, and TLS extension through Conscrypt</li>
              <li><strong>Log List:</strong> Built into Seal</li>
              <li><strong>Crypto:</strong> Java security APIs</li>
            </ul>
          </div>

          <div className={styles.platformCard}>
            <h3>iOS</h3>
            <ul>
              <li><strong>HTTP Client:</strong> URLSession via Ktor Darwin engine</li>
              <li><strong>SCT Source:</strong> Certificate. For other SCTs, Seal asks iOS</li>
              <li><strong>Crypto:</strong> Security framework</li>
            </ul>
          </div>

          <div className={styles.platformCard}>
            <h3>JVM Desktop</h3>
            <ul>
              <li><strong>HTTP Client:</strong> OkHttp with network interceptor</li>
              <li><strong>SCT Source:</strong> Certificate, and TLS extension through Conscrypt</li>
              <li><strong>Crypto:</strong> Java security APIs</li>
            </ul>
          </div>

          <div className={styles.platformCard}>
            <h3>Web (wasmJs)</h3>
            <ul>
              <li><strong>HTTP Client:</strong> Browser Fetch API</li>
              <li><strong>CT Handling:</strong> Up to the browser. Seal checks nothing</li>
            </ul>
          </div>
        </div>
      </section>

      <section>
        <h2 id="running-demo">Running the Demo</h2>
        
        <h3>Prerequisites</h3>
        <ul>
          <li>JDK 17+ and Android SDK</li>
          <li>Android Studio or IntelliJ IDEA</li>
          <li>For iOS: macOS with Xcode installed</li>
          <li>For Web: Modern browser with WebAssembly support</li>
        </ul>

        <h3>Clone and Run</h3>
        <CodeBlock code={cloneRunCode} language="bash" />

        <div className={styles.note}>
          <p><strong>💡 Tip:</strong> The demo application source code is in 
            <code>composeApp/src/</code>. The CT configuration is in 
            the <code>CtVerificationRepository</code> of each platform.</p>
        </div>
      </section>

      <section>
        <h2 id="code-example">Code Example from Demo</h2>
        
        <h3>Main CT Configuration</h3>
        <CodeBlock code={demoAppCode} language="kotlin" />
      </section>

      <section>
        <h2 id="explore-more">Explore More</h2>
        <ul>
          <li><a href="https://github.com/jermeyyy/seal/tree/main/composeApp" target="_blank" rel="noopener noreferrer">Demo Source Code</a> — Full implementation on GitHub</li>
          <li><Link to="/getting-started">Getting Started</Link> — Set up Seal in your project</li>
          <li><Link to="/guides/okhttp">OkHttp Guide</Link> — Detailed OkHttp integration</li>
          <li><Link to="/guides/ktor">Ktor Guide</Link> — Multiplatform Ktor setup</li>
        </ul>
      </section>
    </article>
  )
}
