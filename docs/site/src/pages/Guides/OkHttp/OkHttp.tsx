import { Link } from 'react-router-dom'
import CodeBlock from '@components/CodeBlock/CodeBlock'
import styles from '../Guides.module.css'
import {
  okhttpBasicExample,
  okhttpDslExample,
  okhttpNetworkInterceptorNote,
  trustManagerExample,
} from '@data/codeExamples'

export default function OkHttp() {
  return (
    <article className={styles.guides}>
      <h1>OkHttp Integration</h1>
      <p className={styles.intro}>
        Add Certificate Transparency verification to your Android or JVM Desktop app using OkHttp. 
        This guide covers setup, configuration and limits.
      </p>

      <section>
        <h2 id="basic-setup">Basic Setup</h2>
        <p>
          Add the <code>seal-core</code> dependency and set up CT 
          on your OkHttp client:
        </p>
        <CodeBlock code={okhttpBasicExample} language="kotlin" title="Basic OkHttp Setup" />
        <p>
          <code>ConscryptInitializer.initialize()</code> has to run before you build the client. Without it, 
          Seal only checks SCTs embedded in the certificate. Conscrypt itself comes with <code>seal-core</code>.
        </p>
        <div className={styles.note}>
          <p><strong>Not supported yet:</strong> SCTs inside stapled OCSP responses are not counted.</p>
        </div>
      </section>

      <section>
        <h2 id="network-interceptor">Keeping Your Own Trust Manager</h2>
        <p>
          <code>installCertificateTransparency</code> replaces the client's <code>sslSocketFactory</code> with 
          one that asks servers for SCTs and uses the system's trusted certificates. If you need your own, add 
          only the interceptor. It then checks SCTs embedded in the certificate, which most certificates have, 
          but not those sent in the TLS extension.
        </p>
        <CodeBlock code={okhttpNetworkInterceptorNote} language="kotlin" title="Interceptor Only" />

        <div className={styles.warning}>
          <p><strong>⚠️ Warning:</strong> Using <code>addInterceptor()</code> instead of{' '}
          <code>addNetworkInterceptor()</code> will silently skip CT verification, because 
          application interceptors don't have access to the connection.</p>
        </div>
      </section>

      <section>
        <h2 id="configuration">Configuration DSL</h2>
        <p>
          Configure host patterns, error handling, and logging:
        </p>
        <CodeBlock code={okhttpDslExample} language="kotlin" title="OkHttp Configuration DSL" />
      </section>

      <section>
        <h2 id="host-patterns">Host Inclusion & Exclusion</h2>
        <p>
          Control which hosts are verified using inclusion and exclusion patterns:
        </p>
        <ul>
          <li><code>+"*.google.com"</code> — Include one level of subdomains, such as <code>www.google.com</code></li>
          <li><code>+"**.google.com"</code> — Include all levels of subdomains. Neither pattern includes <code>google.com</code> itself</li>
          <li><code>+"www.example.com"</code> — Include a specific host</li>
          <li><code>-"internal.example.com"</code> — Exclude a specific host</li>
          <li>Exclusions take precedence over inclusions</li>
          <li>If no inclusions are specified, all hosts are included by default</li>
        </ul>
      </section>

      <section>
        <h2 id="error-handling">Error Handling</h2>
        <p>
          Seal supports two failure modes:
        </p>
        <ul>
          <li>
            <strong>Fail-open (default):</strong> <code>failOnError = false</code> — 
            CT verification failures are reported to <code>logger</code> but don't block the request. 
            Recommended for initial deployment.
          </li>
          <li>
            <strong>Fail-closed:</strong> <code>failOnError = true</code> — 
            the call fails with an <code>SSLPeerUnverifiedException</code> and your app doesn't get the response. 
            The check runs when the server has answered, so the request has already been sent.
          </li>
        </ul>

        <div className={styles.note}>
          <p><strong>Not recommended in 0.2.0:</strong> with the built-in log list, <code>failOnError = true</code> can 
          make your app refuse websites with valid certificates. The list is from 7 February 2026 and doesn't update 
          itself, so websites that move to newer logs start to fail.</p>
        </div>
      </section>

      <section>
        <h2 id="trust-manager">Checking Before the Request</h2>
        <p>
          <code>CTTrustManager</code> checks certificates during the TLS handshake, after the system's own checks. 
          With <code>failOnError = true</code>, it refuses the connection before any request is sent. It also covers 
          WebSockets, which the interceptor doesn't see. It checks embedded SCTs only.
        </p>
        <CodeBlock code={trustManagerExample} language="kotlin" title="CTTrustManager" />
      </section>

      <section>
        <h2 id="next-steps">Next Steps</h2>
        <ul>
          <li><Link to="/guides/ktor">Ktor Integration</Link> — For multiplatform HTTP clients</li>
          <li><Link to="/guides/custom-policies">Custom Policies</Link> — Chrome vs Apple CT policies</li>
          <li><Link to="/guides/pinning">Certificate Pinning</Link> — Accept only the keys you list</li>
          <li><Link to="/guides/configuration">Full Configuration Reference</Link> — All options</li>
        </ul>
      </section>
    </article>
  )
}
