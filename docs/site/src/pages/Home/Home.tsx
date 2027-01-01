import { Link } from 'react-router-dom'
import CodeBlock from '@components/CodeBlock/CodeBlock'
import {
  versionCatalogConfig,
  okhttpBasicExample,
  ktorBasicExample,
} from '@data/codeExamples'
import styles from './Home.module.css'

export default function Home() {
  return (
    <article className={styles.home}>
      {/* Hero Section */}
      <section className={styles.hero}>
        <img src={`${import.meta.env.BASE_URL}logo.png`} alt="Seal" className={styles.heroLogo} />
        <h1>Seal</h1>
        <p className={styles.subtitle}>
          Certificate Transparency for Kotlin Multiplatform
        </p>
        
        <div className={styles.badges}>
          <a href="https://central.sonatype.com/search?q=io.github.jermeyyy" target="_blank" rel="noopener noreferrer">
            <img src="https://img.shields.io/maven-central/v/io.github.jermeyyy/seal-core?label=Maven%20Central&logo=apache-maven&color=blue" alt="Maven Central" />
          </a>
          <a href="https://kotlinlang.org" target="_blank" rel="noopener noreferrer">
            <img src="https://img.shields.io/badge/Kotlin-2.5.0-7f52ff?logo=kotlin&logoColor=white" alt="Kotlin" />
          </a>
          <a href="https://www.jetbrains.com/kotlin-multiplatform/" target="_blank" rel="noopener noreferrer">
            <img src="https://img.shields.io/badge/Platform-Android%20%7C%20iOS%20%7C%20JVM%20Desktop%20%7C%20Web-4285F4?logo=kotlin&logoColor=white" alt="Platforms" />
          </a>
          <a href="https://github.com/jermeyyy/seal/blob/main/LICENSE" target="_blank" rel="noopener noreferrer">
            <img src="https://img.shields.io/badge/License-MIT-blue.svg" alt="License" />
          </a>
        </div>
        
        <div className={styles.heroButtons}>
          <Link to="/getting-started" className={styles.btnPrimary}>Get Started</Link>
          <a href="https://github.com/jermeyyy/seal" className={styles.btnSecondary} target="_blank" rel="noopener noreferrer">View on GitHub</a>
        </div>
      </section>

      {/* Overview */}
      <section>
        <h2 id="overview">Overview</h2>
        <p>
          <strong>Seal</strong> is a Certificate Transparency (CT) verification library for 
          Kotlin Multiplatform. It checks on HTTPS connections that TLS certificates are logged 
          in public transparency logs, and reports or blocks the ones that aren't. Seal supports 
          Android, iOS and JVM Desktop, with integrations for OkHttp, Ktor and URLSession. It also 
          compiles for the Web (wasmJs), where the checks are up to the browser.
        </p>
      </section>

      {/* Why Seal */}
      <section>
        <h2 id="why-seal">Why Seal?</h2>
        <p>
          Certificate Transparency is a modern approach to securing the web's certificate
          ecosystem. <Link to="/why-ct">Learn why it matters</Link> and how it compares to
          alternatives like SSL pinning.
        </p>
        <div className={styles.features}>
          <div className={styles.featureCard}>
            <h4>CT Verification</h4>
            <p>Verify that TLS certificates are logged in Certificate Transparency logs, 
            preventing misissued certificates from going undetected.</p>
          </div>

          <div className={styles.featureCard}>
            <h4>Kotlin Multiplatform</h4>
            <p>One library for Android, iOS and JVM Desktop. Write your CT configuration once in shared 
            code and use it on each platform's engine.</p>
          </div>

          <div className={styles.featureCard}>
            <h4>OkHttp Integration</h4>
            <p>Add CT verification to your existing Android or JVM Desktop client 
            with <code>installCertificateTransparency</code>.</p>
          </div>

          <div className={styles.featureCard}>
            <h4>Ktor Integration</h4>
            <p>The same options for the OkHttp engine on Android and JVM Desktop, and the 
            Darwin engine on iOS.</p>
          </div>

          <div className={styles.featureCard}>
            <h4>Configurable Policies</h4>
            <p>Support for Chrome and Apple CT policies. Configure host inclusion/exclusion 
            patterns and choose fail-open or fail-closed behavior.</p>
          </div>

          <div className={styles.featureCard}>
            <h4>Fail-Open by Default</h4>
            <p>Seal reports problems through your logger and never blocks a connection 
            unless you ask it to.</p>
          </div>
        </div>
      </section>

      {/* Quickstart Section */}
      <section className={styles.quickstart}>
        <h2>Quick Install</h2>
        <p>
          Add Seal to your Kotlin Multiplatform project with version catalog configuration:
        </p>
        <CodeBlock code={versionCatalogConfig} language="bash" title="libs.versions.toml" />
        
        <div className={styles.callout}>
          <div>
            <strong>Tip:</strong> Use <code>seal-ktor</code> for multiplatform projects — it provides 
            the same options on Android, iOS, and JVM Desktop. On the Web, the browser handles CT.
          </div>
        </div>
      </section>

      {/* Show Me The Code */}
      <section>
        <h2 id="code-example">Show Me The Code!</h2>
        <p style={{ marginBottom: '2rem' }}>
          Get Certificate Transparency verification running in minutes:
        </p>
        
        <div className={styles.steps}>
          <div className={styles.step}>
            <h3>Option 1: OkHttp (Android / JVM Desktop)</h3>
            <p>Set up CT on your OkHttp client:</p>
            <CodeBlock code={okhttpBasicExample} language="kotlin" title="OkHttp Setup" />
          </div>

          <div className={styles.step}>
            <h3>Option 2: Ktor (Multiplatform)</h3>
            <p>Set up CT on your Ktor client:</p>
            <CodeBlock code={ktorBasicExample} language="kotlin" title="Ktor Setup" />
          </div>
        </div>
        
        <div className={styles.calloutSuccess}>
          <div>
            <strong>That's it!</strong> Seal now checks the SCTs of your HTTPS connections against 
            its list of Certificate Transparency logs and reports the results to your logger. 
            It doesn't block connections unless you set <code>failOnError = true</code>.
          </div>
        </div>
      </section>

      {/* Resources */}
      <section>
        <h2 id="resources">Resources</h2>
        <ul>
          <li><Link to="/why-ct">Why Certificate Transparency?</Link> — Understanding CT and its advantages</li>
          <li><Link to="/getting-started">Getting Started Guide</Link> — Installation and basic setup</li>
          <li><Link to="/guides/okhttp">OkHttp Integration</Link> — Full OkHttp guide</li>
          <li><Link to="/guides/ktor">Ktor Integration</Link> — Multiplatform Ktor guide</li>
          <li><Link to="/guides/configuration">Configuration</Link> — All configuration options</li>
          <li><Link to="/demo">Demo Application</Link> — See Seal in action</li>
          <li><a href="https://github.com/jermeyyy/seal" target="_blank" rel="noopener noreferrer">GitHub Repository</a> — Source code and issues</li>
        </ul>
      </section>
    </article>
  )
}
