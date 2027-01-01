import { Link } from 'react-router-dom'
import CodeBlock from '@components/CodeBlock/CodeBlock'
import styles from '../Guides.module.css'
import { configurationFullExample } from '@data/codeExamples'

export default function Configuration() {
  return (
    <article className={styles.guides}>
      <h1>Configuration</h1>
      <p className={styles.intro}>
        Complete reference for all Seal configuration options. Control host patterns, 
        CT policies, log list sources, caching, and failure behavior.
      </p>

      <section>
        <h2 id="full-example">Full Configuration Example</h2>
        <p>
          Here's a complete example showing all available configuration options:
        </p>
        <CodeBlock code={configurationFullExample} language="kotlin" title="Full Configuration" />
      </section>

      <section>
        <h2 id="host-patterns">Host Patterns</h2>
        <p>
          Control which hosts undergo CT verification using inclusion and exclusion operators:
        </p>
        <table>
          <thead>
            <tr>
              <th>Pattern</th>
              <th>Description</th>
              <th>Example</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td><code>+"*.example.com"</code></td>
              <td>Include one level of subdomains</td>
              <td>Matches <code>www.example.com</code>, but not <code>example.com</code> or <code>a.b.example.com</code></td>
            </tr>
            <tr>
              <td><code>+"**.example.com"</code></td>
              <td>Include all levels of subdomains</td>
              <td>Matches <code>www.example.com</code> and <code>a.b.example.com</code>, but not <code>example.com</code></td>
            </tr>
            <tr>
              <td><code>+"www.example.com"</code></td>
              <td>Include specific host</td>
              <td>Matches only <code>www.example.com</code></td>
            </tr>
            <tr>
              <td><code>-"internal.example.com"</code></td>
              <td>Exclude specific host</td>
              <td>Skips CT for this host</td>
            </tr>
            <tr>
              <td>(no patterns)</td>
              <td>Include all hosts</td>
              <td>All hosts are verified</td>
            </tr>
          </tbody>
        </table>

        <div className={styles.note}>
          <p><strong>💡 Note:</strong> Exclusions always take precedence over inclusions. 
          If a host matches both an include and exclude pattern, it will be excluded.</p>
        </div>
      </section>

      <section>
        <h2 id="ct-policy">CT Policy</h2>
        <p>
          Set the Certificate Transparency policy to use for verification:
        </p>
        <ul>
          <li><code>ChromeCtPolicy()</code> — Default. Uses Chrome's rules for the number of SCTs and operators.</li>
          <li><code>AppleCtPolicy()</code> — Uses Apple's rules for the number of SCTs and operators.</li>
        </ul>
      </section>

      <section>
        <h2 id="failure-modes">Failure Modes</h2>
        <table>
          <thead>
            <tr>
              <th>Setting</th>
              <th>Behavior</th>
              <th>Use Case</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td><code>failOnError = false</code></td>
              <td>Report the failure to <code>logger</code>, allow the connection (fail-open)</td>
              <td>Initial deployment, monitoring</td>
            </tr>
            <tr>
              <td><code>failOnError = true</code></td>
              <td>Report the failure and block (fail-closed)</td>
              <td>Strict enforcement, security-critical apps</td>
            </tr>
          </tbody>
        </table>

        <p>What fail-closed does depends on the integration:</p>
        <ul>
          <li><strong>OkHttp, also through Ktor:</strong> the call fails with an <code>SSLPeerUnverifiedException</code>. The request has already been sent by then, but your app doesn't get the response.</li>
          <li><strong><code>CTTrustManager</code>:</strong> the TLS handshake fails, before a request is sent.</li>
          <li><strong>iOS:</strong> the connection is cancelled, before a request is sent.</li>
        </ul>

        <div className={styles.note}>
          <p><strong>Not recommended in 0.2.0:</strong> with the built-in log list, <code>failOnError = true</code> can 
          make your app refuse websites with valid certificates. The list is from 7 February 2026 and doesn't update 
          itself, so websites that move to newer logs start to fail.</p>
        </div>
      </section>

      <section>
        <h2 id="log-list">Log List Configuration</h2>
        <p>
          Seal checks SCTs against a list of trusted CT logs. It uses the list built into it, 
          from 7 February 2026, unless you supply another one:
        </p>
        <ul>
          <li>
            <code>logListNetworkDataSource</code> — Your own source for a newer log list, as JSON in the 
            format of Google's v3 log list. Seal doesn't check a signature on it, so your source has to 
            make sure that the list is genuine.
          </li>
          <li>
            <code>logListUrl</code> — Has no effect in 0.2.0. Seal doesn't download this URL.
          </li>
          <li>
            <code>logListMaxAge</code> — Age at which Seal asks your source for a new list. 
            Defaults to 70 days. If that fails, Seal keeps using the old list.
          </li>
          <li>
            <code>logListCache</code> — Keeps lists from your source. They are forgotten when 
            the app stops, unless you set <code>AndroidDiskCache(context)</code>, <code>IosDiskCache()</code>, <code>JvmDiskLogListCache()</code> or 
            your own cache.
          </li>
        </ul>
        <p>
          Seal accepts SCTs from every log in the list except rejected ones.
        </p>
      </section>

      <section>
        <h2 id="logging">Logging</h2>
        <p>
          Use the <code>logger</code> callback to monitor CT verification results:
        </p>
        <ul>
          <li><code>VerificationResult.Success</code> — CT verification passed, or was skipped because your patterns don't select the host (<code>DisabledForHost</code>)</li>
          <li><code>VerificationResult.Failure</code> — CT verification failed with details</li>
        </ul>
        <p>
          To find out why a host fails, set <code>debugLogger</code>. It is not part of 0.2.0, which prints these 
          messages to the console instead, and comes with the next release. It receives a text message for each 
          verification step, such as which SCTs were found and why one was rejected. It is off by default, and 
          the wording of the messages can change between releases.
        </p>

        <div className={styles.note}>
          <p><strong>💡 Tip:</strong> Use logging in production to monitor CT verification 
          before enabling fail-closed mode. This helps identify any hosts that might have 
          CT issues.</p>
        </div>
      </section>

      <section>
        <h2 id="next-steps">Next Steps</h2>
        <ul>
          <li><Link to="/guides/okhttp">OkHttp Integration</Link> — Apply configuration with OkHttp</li>
          <li><Link to="/guides/ktor">Ktor Integration</Link> — Apply configuration with Ktor</li>
          <li><Link to="/guides/custom-policies">Custom Policies</Link> — Learn about CT policies</li>
        </ul>
      </section>
    </article>
  )
}
