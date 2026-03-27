import { Link } from 'react-router-dom'
import CodeBlock from '@components/CodeBlock/CodeBlock'
import styles from '../Guides.module.css'

const standaloneOkHttpExample = `import com.jermey.seal.jvm.ocsp.installOcsp

val client = OkHttpClient.Builder()
    .installOcsp {
        checkRevocation = true
        extractScts = true
        failOnError = false
        activeRequests {
            connectTimeout = 5.seconds
            readTimeout = 10.seconds
        }
        cache {
            inMemory = true
            ttl = 24.hours
        }
    }
    .build()`

const ctFallbackOkHttpExample = `import com.jermey.seal.jvm.okhttp.installCertificateTransparency
import com.jermey.seal.core.config.OcspFailurePolicy

val client = OkHttpClient.Builder()
    .installCertificateTransparency {
        +"*.example.com"
        failOnError = true
        ocspFallback {
            enabled = true
            failurePolicy = OcspFailurePolicy.LENIENT
            activeRequests {
                connectTimeout = 5.seconds
            }
        }
    }
    .build()`

const ktorStandaloneExample = `import com.jermey.seal.ktor.installOcsp

val client = HttpClient(OkHttp) {
    installOcsp {
        checkRevocation = true
        failOnError = false
        cache {
            inMemory = true
            ttl = 24.hours
        }
    }
}`

const ktorFallbackExample = `import com.jermey.seal.ktor.certificateTransparency

val client = HttpClient(OkHttp) {
    certificateTransparency {
        +"*.example.com"
        ocspFallback {
            enabled = true
            failurePolicy = OcspFailurePolicy.LENIENT
        }
    }
}`

const fullOcspConfigExample = `installOcsp {
    // Whether OCSP verification is active
    enabled = true              // default: false

    // Check certificate revocation status
    checkRevocation = true      // default: true

    // Extract SCTs from OCSP response extensions
    extractScts = true          // default: true

    // Include a nonce in OCSP requests (replay protection)
    includeNonce = true         // default: true

    // Fail the connection on OCSP errors
    failOnError = false         // default: false (fail-open)

    // Active OCSP request timeouts
    activeRequests {
        enabled = true                   // default: true
        connectTimeout = 5.seconds       // default: 5s
        readTimeout = 10.seconds         // default: 10s
    }

    // OCSP response caching
    cache {
        inMemory = true         // default: true
        disk = true             // default: true
        ttl = 24.hours          // default: 24h
    }
}`

const fullFallbackConfigExample = `certificateTransparencyInterceptor {
    +"*.example.com"
    failOnError = true

    ocspFallback {
        // Enable OCSP as a fallback for CT failures
        enabled = true          // default: false

        // What to do when the fallback itself fails
        failurePolicy = OcspFailurePolicy.LENIENT  // default: FOLLOW_FAIL_ON_ERROR

        // Configure active request timeouts
        activeRequests {
            connectTimeout = 5.seconds
            readTimeout = 10.seconds
        }

        // Configure caching
        cache {
            inMemory = true
            ttl = 24.hours
        }
    }
}`

export default function Ocsp() {
  return (
    <article className={styles.guides}>
      <h1>OCSP Verification</h1>
      <p className={styles.intro}>
        Seal provides OCSP (Online Certificate Status Protocol) verification as both a standalone
        feature and a fallback within CT verification. OCSP checks whether a certificate has been
        revoked, adding an extra layer of security beyond Certificate Transparency.
      </p>

      <section>
        <h2 id="architecture">Architecture Overview</h2>
        <p>
          Seal supports OCSP in two modes:
        </p>
        <ul>
          <li>
            <strong>Standalone OCSP</strong> — Independent OCSP verification as an OkHttp network
            interceptor or Ktor plugin. Checks revocation status and optionally extracts SCTs from
            OCSP responses.
          </li>
          <li>
            <strong>CT + OCSP Fallback</strong> — When Certificate Transparency verification fails
            (e.g., insufficient SCTs), OCSP is used as a fallback to verify the certificate before
            failing the connection. This is configured inside the CT configuration block.
          </li>
        </ul>
      </section>

      <section>
        <h2 id="standalone-okhttp">Standalone OCSP — OkHttp</h2>
        <p>
          Use <code>installOcsp</code> to add standalone OCSP verification to an OkHttp client.
          This works on both <strong>Android</strong> and <strong>JVM Desktop</strong>.
        </p>
        <CodeBlock code={standaloneOkHttpExample} language="kotlin" title="Standalone OCSP (OkHttp)" />

        <div className={styles.note}>
          <p><strong>💡 Note:</strong> Like the CT interceptor, the OCSP interceptor is added as a
          network interceptor so it runs after TLS negotiation and has access to the certificate chain.</p>
        </div>
      </section>

      <section>
        <h2 id="ct-fallback-okhttp">CT + OCSP Fallback — OkHttp</h2>
        <p>
          When CT verification fails, OCSP fallback can attempt to verify the certificate via OCSP
          before failing the connection. Configure it within the CT configuration block:
        </p>
        <CodeBlock code={ctFallbackOkHttpExample} language="kotlin" title="CT + OCSP Fallback (OkHttp)" />
      </section>

      <section>
        <h2 id="ktor">Ktor Integration</h2>
        <p>
          OCSP is available for Ktor clients using the OkHttp engine on Android and JVM Desktop.
        </p>
        <h3>Standalone OCSP</h3>
        <CodeBlock code={ktorStandaloneExample} language="kotlin" title="Standalone OCSP (Ktor)" />

        <h3>CT + OCSP Fallback</h3>
        <CodeBlock code={ktorFallbackExample} language="kotlin" title="CT + OCSP Fallback (Ktor)" />
      </section>

      <section>
        <h2 id="configuration">Configuration Reference</h2>
        <h3>Standalone OcspConfiguration</h3>
        <p>Full configuration options for standalone OCSP verification:</p>
        <CodeBlock code={fullOcspConfigExample} language="kotlin" title="Full OCSP Configuration" />

        <table>
          <thead>
            <tr>
              <th>Property</th>
              <th>Type</th>
              <th>Default</th>
              <th>Description</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td><code>enabled</code></td>
              <td>Boolean</td>
              <td><code>false</code></td>
              <td>Whether OCSP verification is active</td>
            </tr>
            <tr>
              <td><code>checkRevocation</code></td>
              <td>Boolean</td>
              <td><code>true</code></td>
              <td>Check certificate revocation status</td>
            </tr>
            <tr>
              <td><code>extractScts</code></td>
              <td>Boolean</td>
              <td><code>true</code></td>
              <td>Extract SCTs from OCSP response extensions</td>
            </tr>
            <tr>
              <td><code>includeNonce</code></td>
              <td>Boolean</td>
              <td><code>true</code></td>
              <td>Include nonce in OCSP requests for replay protection</td>
            </tr>
            <tr>
              <td><code>failOnError</code></td>
              <td>Boolean</td>
              <td><code>false</code></td>
              <td>Fail the connection on OCSP errors (fail-open by default)</td>
            </tr>
          </tbody>
        </table>

        <h4>Active Request Settings</h4>
        <table>
          <thead>
            <tr>
              <th>Property</th>
              <th>Type</th>
              <th>Default</th>
              <th>Description</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td><code>enabled</code></td>
              <td>Boolean</td>
              <td><code>true</code></td>
              <td>Whether active OCSP requests are enabled</td>
            </tr>
            <tr>
              <td><code>connectTimeout</code></td>
              <td>Duration</td>
              <td><code>5.seconds</code></td>
              <td>Connection timeout for OCSP responder</td>
            </tr>
            <tr>
              <td><code>readTimeout</code></td>
              <td>Duration</td>
              <td><code>10.seconds</code></td>
              <td>Read timeout for OCSP response</td>
            </tr>
          </tbody>
        </table>

        <h4>Cache Settings</h4>
        <table>
          <thead>
            <tr>
              <th>Property</th>
              <th>Type</th>
              <th>Default</th>
              <th>Description</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td><code>inMemory</code></td>
              <td>Boolean</td>
              <td><code>true</code></td>
              <td>Enable in-memory OCSP response caching</td>
            </tr>
            <tr>
              <td><code>disk</code></td>
              <td>Boolean</td>
              <td><code>true</code></td>
              <td>Enable disk-based OCSP response caching</td>
            </tr>
            <tr>
              <td><code>ttl</code></td>
              <td>Duration</td>
              <td><code>24.hours</code></td>
              <td>Time-to-live for cached OCSP responses</td>
            </tr>
          </tbody>
        </table>
      </section>

      <section>
        <h2 id="fallback-config">Fallback Configuration</h2>
        <p>
          The OCSP fallback configuration wraps the standalone OCSP settings and adds
          a failure policy that controls behavior when the fallback itself fails:
        </p>
        <CodeBlock code={fullFallbackConfigExample} language="kotlin" title="Full OCSP Fallback Configuration" />
      </section>

      <section>
        <h2 id="failure-policy">Failure Policy</h2>
        <p>
          The <code>OcspFailurePolicy</code> controls what happens when the OCSP fallback itself
          encounters an error (e.g., network timeout, invalid response):
        </p>
        <table>
          <thead>
            <tr>
              <th>Policy</th>
              <th>Behavior</th>
              <th>Use Case</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td><code>STRICT</code></td>
              <td>Fail verification if OCSP fallback fails</td>
              <td>Maximum security — every certificate must be verified</td>
            </tr>
            <tr>
              <td><code>LENIENT</code></td>
              <td>Pass verification even if OCSP fallback fails (fail-open)</td>
              <td>Availability-first — never block on OCSP issues</td>
            </tr>
            <tr>
              <td><code>FOLLOW_FAIL_ON_ERROR</code></td>
              <td>Follow the top-level <code>failOnError</code> setting</td>
              <td>Consistent behavior with CT failure mode (default)</td>
            </tr>
          </tbody>
        </table>
      </section>

      <section>
        <h2 id="platform-behavior">Platform Behavior</h2>
        <table>
          <thead>
            <tr>
              <th>Platform</th>
              <th>Standalone OCSP</th>
              <th>CT Fallback</th>
              <th>Notes</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td>Android</td>
              <td>✅ Full support</td>
              <td>✅ Full support</td>
              <td>Requires Conscrypt for TLS extension access</td>
            </tr>
            <tr>
              <td>JVM Desktop</td>
              <td>✅ Full support</td>
              <td>✅ Full support</td>
              <td>Conscrypt bundled via conscrypt-openjdk-uber</td>
            </tr>
            <tr>
              <td>iOS</td>
              <td>No-op</td>
              <td>No-op</td>
              <td>OCSP handled natively by SecTrust framework; config is accepted but ignored</td>
            </tr>
            <tr>
              <td>wasmJs</td>
              <td>No-op</td>
              <td>No-op</td>
              <td>OCSP handled natively by browser; config is accepted but ignored</td>
            </tr>
          </tbody>
        </table>
      </section>

      <section>
        <h2 id="cache-behavior">Cache Behavior</h2>
        <p>
          OCSP responses are cached to avoid redundant network requests. The cache follows a
          two-tier hierarchy:
        </p>
        <ul>
          <li>
            <strong>In-memory cache</strong> — Fast lookup for recently verified certificates.
            Cleared when the app process exits.
          </li>
          <li>
            <strong>Disk cache</strong> — Persistent cache that survives app restarts. Useful for
            certificates that are checked frequently.
          </li>
        </ul>
        <p>
          Both tiers respect the <code>ttl</code> setting. Expired entries are evicted
          automatically. The cache key is derived from the certificate's serial number and issuer,
          ensuring accurate cache hits even when the same certificate is encountered on different
          hosts.
        </p>

        <div className={styles.note}>
          <p><strong>💡 Tip:</strong> For short-lived apps or testing, you can disable disk caching
          with <code>cache {'{'} disk = false {'}'}</code> to avoid file system operations.</p>
        </div>
      </section>

      <section>
        <h2 id="next-steps">Next Steps</h2>
        <ul>
          <li><Link to="/guides/okhttp">OkHttp Integration</Link> — Learn about CT verification with OkHttp</li>
          <li><Link to="/guides/ktor">Ktor Integration</Link> — Multiplatform CT + OCSP with Ktor</li>
          <li><Link to="/guides/configuration">Configuration</Link> — Full CT configuration reference</li>
        </ul>
      </section>
    </article>
  )
}
