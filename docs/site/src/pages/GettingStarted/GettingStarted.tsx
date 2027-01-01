import { Link } from 'react-router-dom'
import CodeBlock from '@components/CodeBlock/CodeBlock'
import styles from './GettingStarted.module.css'
import {
  versionCatalogConfig,
  gradleDependencies,
  okhttpBasicExample,
  ktorBasicExample,
} from '@data/codeExamples'

export default function GettingStarted() {
  return (
    <article className={styles.gettingStarted}>
      <h1>Getting Started</h1>

      <p>
        This guide will walk you through setting up Seal in your Kotlin Multiplatform project.
        Follow these steps to get Certificate Transparency verification working in minutes.
      </p>

      <section>
        <h2 id="installation">Installation</h2>

        <h3 id="version-catalog">Version Catalog Configuration</h3>
        <p>
          Add the Seal dependencies to your Gradle version catalog:
        </p>
        <CodeBlock code={versionCatalogConfig} language="bash" title="gradle/libs.versions.toml" />

        <h3 id="gradle-dependencies">Gradle Dependencies</h3>
        <p>
          Configure module dependencies in your KMP project's <code>build.gradle.kts</code>:
        </p>
        <CodeBlock code={gradleDependencies} language="kotlin" title="build.gradle.kts" />
        <p>
          Seal doesn't add OkHttp or a Ktor engine to your compile classpath, so declare the one you use
          yourself. Apps need Kotlin 2.5 (2.4 is enough for Android or JVM only) and
          Android <code>compileSdk</code> 37.
        </p>
      </section>

      <section>
        <h2 id="quick-start-okhttp">Quick Start with OkHttp</h2>
        <p>
          For Android and JVM Desktop projects using OkHttp, set up CT on the client:
        </p>
        <CodeBlock code={okhttpBasicExample} language="kotlin" title="OkHttp Setup" />

        <div className={styles.note}>
          <p><strong>💡 Important:</strong> Call <code>ConscryptInitializer.initialize()</code> before 
          you build the client, also with Ktor. Without it, Seal only checks SCTs embedded in the 
          certificate, not those that the server sends in the TLS handshake.</p>
        </div>
      </section>

      <section>
        <h2 id="quick-start-ktor">Quick Start with Ktor</h2>
        <p>
          For Kotlin Multiplatform projects using Ktor, set up CT on the engine of each platform:
        </p>
        <CodeBlock code={ktorBasicExample} language="kotlin" title="Ktor Setup" />
      </section>

      <section>
        <h2 id="platform-requirements">Platform Requirements</h2>
        <table>
          <thead>
            <tr>
              <th>Platform</th>
              <th>Minimum Version</th>
              <th>HTTP Client</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td>Android</td>
              <td>API 24+</td>
              <td>OkHttp / Ktor (OkHttp engine)</td>
            </tr>
            <tr>
              <td>iOS</td>
              <td>iOS 15+</td>
              <td>URLSession / Ktor (Darwin engine)</td>
            </tr>
            <tr>
              <td>JVM Desktop</td>
              <td>JDK 11+</td>
              <td>OkHttp / Ktor (OkHttp engine)</td>
            </tr>
            <tr>
              <td>Web (wasmJs)</td>
              <td>Modern browser</td>
              <td>Any. CT is up to the browser</td>
            </tr>
          </tbody>
        </table>
      </section>

      <section>
        <h2 id="modules">Available Modules</h2>
        <table>
          <thead>
            <tr>
              <th>Module</th>
              <th>Description</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td><code>seal-core</code></td>
              <td>Core CT verification logic, platform integrations (OkHttp interceptor, Conscrypt, SecTrust), models, log list parsing, and policies</td>
            </tr>
            <tr>
              <td><code>seal-ktor</code></td>
              <td>Sets up Seal on Ktor's OkHttp engine (Android, JVM Desktop) and Darwin engine (iOS)</td>
            </tr>
          </tbody>
        </table>
      </section>

      <section>
        <h2 id="next-steps">Next Steps</h2>
        <p>
          Now that you have basic CT verification running, explore more:
        </p>
        <ul>
          <li>
            <Link to="/guides/okhttp">OkHttp Integration</Link> — Full guide for Android and JVM Desktop
          </li>
          <li>
            <Link to="/guides/ktor">Ktor Integration</Link> — Multiplatform Ktor guide
          </li>
          <li>
            <Link to="/guides/custom-policies">Custom Policies</Link> — Chrome and Apple CT policies
          </li>
          <li>
            <Link to="/guides/configuration">Configuration</Link> — All available configuration options
          </li>
          <li>
            <Link to="/guides/ios">iOS Integration</Link> — iOS-specific behavior and setup
          </li>
        </ul>
      </section>

      <div className={styles.proTip}>
        <h3>💡 Pro Tip</h3>
        <p>
          Start with fail-open mode (the default) so CT failures don't break your app.
          Fail-closed is not recommended in 0.2.0, because the built-in log list doesn't update itself.
          See <Link to="/guides/configuration">Configuration</Link>.
        </p>
      </div>
    </article>
  )
}
