import { Link } from 'react-router-dom'
import CodeBlock from '@components/CodeBlock/CodeBlock'
import styles from '../Guides.module.css'
import {
  ktorBasicExample,
  ktorDslExample,
  ktorMultiplatformExample,
} from '@data/codeExamples'

export default function Ktor() {
  return (
    <article className={styles.guides}>
      <h1>Ktor Integration</h1>
      <p className={styles.intro}>
        Use Seal with Ktor for Certificate Transparency verification in 
        Kotlin Multiplatform projects. Android, iOS, and JVM Desktop share the same 
        configuration options. On the Web, the browser handles CT.
      </p>

      <section>
        <h2 id="basic-setup">Basic Setup</h2>
        <p>
          Call <code>certificateTransparency</code> in your Ktor client configuration, 
          from the source set of each platform:
        </p>
        <CodeBlock code={ktorBasicExample} language="kotlin" title="Basic Ktor Setup" />

        <p>
          On Android and JVM Desktop, call <code>ConscryptInitializer.initialize()</code> once before you 
          create the client. Without it, Seal only checks SCTs embedded in the certificate.
        </p>

        <div className={styles.note}>
          <p><strong>Upgrading from 0.1.0:</strong> <code>install(CertificateTransparency)</code> never 
          added any checks and is now a compile error. Replace it 
          with <code>certificateTransparency</code>, which takes the same options.</p>
        </div>
      </section>

      <section>
        <h2 id="configuration">Configuration DSL</h2>
        <p>
          Configure host patterns, error handling, and logging:
        </p>
        <CodeBlock code={ktorDslExample} language="kotlin" title="Ktor Configuration" />
      </section>

      <section>
        <h2 id="multiplatform">Multiplatform Support</h2>
        <p>
          Seal has to be set up on each platform's engine, so create the client in 
          platform source sets and share the options from common code:
        </p>
        <CodeBlock code={ktorMultiplatformExample} language="kotlin" title="Multiplatform Configuration" />

        <table>
          <thead>
            <tr>
              <th>Platform</th>
              <th>Engine</th>
              <th>SCT Source</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td>Android</td>
              <td>OkHttp</td>
              <td>Certificate, and TLS extension through Conscrypt</td>
            </tr>
            <tr>
              <td>iOS</td>
              <td>Darwin</td>
              <td>Certificate. For other SCTs, Seal asks iOS</td>
            </tr>
            <tr>
              <td>JVM Desktop</td>
              <td>OkHttp</td>
              <td>Certificate, and TLS extension through Conscrypt</td>
            </tr>
            <tr>
              <td>Web (wasmJs)</td>
              <td>Js</td>
              <td>None. CT is up to the browser</td>
            </tr>
          </tbody>
        </table>
      </section>

      <section>
        <h2 id="engine-selection">Engine Selection</h2>
        <p>
          When using Ktor on Android or JVM Desktop, make sure you're using the OkHttp engine. On iOS, 
          use the Darwin engine. On Web (wasmJs), CT is up to the browser and Seal adds nothing 
          to the Ktor client. Seal has no integration for other engines, such as CIO.
        </p>
        <p>
          With the OkHttp engine, Seal replaces the <code>sslSocketFactory</code> that was set before it with one 
          that uses the system's trusted certificates. WebSocket connections aren't checked.
        </p>

        <div className={styles.note}>
          <p><strong>💡 Note:</strong> On iOS, name the engine 
          with <code>HttpClient(Darwin)</code>. Seal uses the engine's <code>handleChallenge</code>. A handler 
          that you set before <code>certificateTransparency</code> runs after Seal's checks. One that you set 
          later replaces them.</p>
        </div>
      </section>

      <section>
        <h2 id="next-steps">Next Steps</h2>
        <ul>
          <li><Link to="/guides/okhttp">OkHttp Integration</Link> — Using OkHttp directly</li>
          <li><Link to="/guides/ios">iOS Integration</Link> — iOS-specific details</li>
          <li><Link to="/guides/pinning">Certificate Pinning</Link> — Accept only the keys you list</li>
          <li><Link to="/guides/configuration">Configuration Reference</Link> — All available options</li>
        </ul>
      </section>
    </article>
  )
}
