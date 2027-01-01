import { Link } from 'react-router-dom'
import CodeBlock from '@components/CodeBlock/CodeBlock'
import styles from '../Guides.module.css'
import { iosUrlSessionExample } from '@data/codeExamples'

export default function IOS() {
  return (
    <article className={styles.guides}>
      <h1>iOS Integration</h1>
      <p className={styles.intro}>
        Learn about iOS-specific Certificate Transparency behavior, including 
        SecTrust integration and how the Ktor Darwin engine works with Seal.
      </p>

      <section>
        <h2 id="how-it-works">How CT Works on iOS</h2>
        <p>
          Seal answers the server trust challenge of a <code>URLSession</code>, directly or through 
          the Ktor Darwin engine. For each new connection:
        </p>
        <ul>
          <li>Seal reads the certificates from <code>SecTrust</code> and checks the SCTs embedded in them against its log list and your policy</li>
          <li>If that fails, Seal asks iOS, which also sees SCTs from the TLS extension and OCSP. If iOS confirms CT, the result is <code>Success.OsVerified</code>, even if your policy wasn't met</li>
          <li>A connection that passes goes back to the system, which still does its own certificate checks</li>
        </ul>
      </section>

      <section>
        <h2 id="ktor-darwin">Ktor Darwin Engine Setup</h2>
        <p>
          With Ktor, call <code>certificateTransparency</code> on the Darwin engine:
        </p>
        <CodeBlock code={iosUrlSessionExample} language="kotlin" title="iOS Ktor Setup" />
      </section>

      <section>
        <h2 id="urlsession">Without Ktor</h2>
        <p>
          Create a <code>UrlSessionTrustHandler</code> with a <code>UrlSessionCtHelper</code> as <code>ctHelper</code>, 
          and call its <code>handleChallenge</code> from your <code>URLSessionDelegate</code>. The same handler 
          can also do <Link to="/guides/pinning">certificate pinning</Link>.
        </p>
      </section>

      <section>
        <h2 id="automatic-features">What Works Automatically</h2>
        <p>
          When you call <code>certificateTransparency</code> with the Darwin engine:
        </p>
        <ul>
          <li>Embedded SCTs are checked against the built-in CT log list, or the one you supply</li>
          <li>Verification runs against the configured CT policy</li>
          <li>Results are reported through the logger callback</li>
        </ul>

        <div className={styles.note}>
          <p><strong>💡 Note:</strong> iOS already requires CT for publicly trusted certificates, 
          see <a href="https://support.apple.com/en-us/103214" target="_blank" rel="noopener noreferrer">Apple's 
          policy</a>. Seal adds results in your logger, and host patterns.</p>
        </div>
      </section>

      <section>
        <h2 id="platform-considerations">Platform Considerations</h2>
        <ul>
          <li>
            <strong>Minimum iOS version:</strong> iOS 15
          </li>
          <li>
            <strong>Preconfigured sessions:</strong> Ktor ignores Seal's checks for a session passed 
            to <code>usePreconfiguredSession</code>. Use <code>UrlSessionTrustHandler</code> in its delegate.
          </li>
        </ul>
      </section>

      <section>
        <h2 id="next-steps">Next Steps</h2>
        <ul>
          <li><Link to="/guides/ktor">Ktor Integration</Link> — Full multiplatform Ktor guide</li>
          <li><Link to="/guides/pinning">Certificate Pinning</Link> — Accept only the keys you list</li>
          <li><Link to="/guides/configuration">Configuration Reference</Link> — All available options</li>
          <li><Link to="/guides/custom-policies">Custom Policies</Link> — Chrome vs Apple policies</li>
        </ul>
      </section>
    </article>
  )
}
