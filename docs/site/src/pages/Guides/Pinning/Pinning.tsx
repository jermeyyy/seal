import { Link } from 'react-router-dom'
import CodeBlock from '@components/CodeBlock/CodeBlock'
import styles from '../Guides.module.css'
import {
  pinningOkHttpExample,
  pinningKtorExample,
  pinningSwiftExample,
  pinningOwnApiExample,
  pinningScriptExample,
  pinningFileExample,
} from '@data/codeExamples'

export default function Pinning() {
  return (
    <article className={styles.guides}>
      <h1>Certificate Pinning</h1>
      <p className={styles.intro}>
        Certificate Transparency checks that a certificate was publicly logged. Pinning goes further: your
        app accepts only the public keys you list, even if a certificate authority issues a certificate to
        someone else. Use it alone or together with Certificate Transparency.
      </p>

      <section>
        <h2 id="how-it-works">How It Works</h2>
        <ul>
          <li>Your server provides the pins: <code>current</code> for the keys in use and <code>next</code> for the keys that follow.</li>
          <li>You sign the pins, and the app checks them with a public key you build into it. Someone who takes over the server still can't change them.</li>
          <li>Seal compares the pins with the certificate chain that the system validated, and refuses the connection before any request is sent if none matches.</li>
          <li>You can change certificates without an app release.</li>
        </ul>
        <p>
          Pinning works on Android, JVM Desktop and iOS. Browsers don't show certificates to web code, so
          calling it from a web target is a compile error.
        </p>
      </section>

      <section>
        <h2 id="setup">Setup</h2>
        <CodeBlock code={pinningOkHttpExample} language="kotlin" title="OkHttp" />
        <p>
          Call <code>installCertificatePinning</code> after setting <code>sslSocketFactory</code>,{' '}
          <code>hostnameVerifier</code> and Certificate Transparency.
        </p>
        <CodeBlock code={pinningKtorExample} language="kotlin" title="Ktor" />
        <p>On iOS without Ktor, answer your session's challenges with <code>UrlSessionTrustHandler</code>:</p>
        <CodeBlock code={pinningSwiftExample} language="swift" title="URLSession" />
      </section>

      <section>
        <h2 id="own-api">Using Your Own API</h2>
        <p>
          Seal doesn't require a certain API. Replace <code>pinServer</code> with lambdas that download and
          read the pins. Leave out <code>parsePins</code> if the payload uses Seal's format.
        </p>
        <CodeBlock code={pinningOwnApiExample} language="kotlin" title="Your API and format" />
      </section>

      <section>
        <h2 id="options">Options</h2>
        <table>
          <thead>
            <tr><th>Option</th><th>What it does</th></tr>
          </thead>
          <tbody>
            <tr><td><code>signingKey</code></td><td>Public key that signs the pins, EC P-256 or RSA. Required.</td></tr>
            <tr><td><code>backupSigningKey</code></td><td>A second accepted key, so that you can recover if you lose or leak the first.</td></tr>
            <tr><td><code>bundledPins</code></td><td>Signed pins shipped with the app, used until newer ones are downloaded.</td></tr>
            <tr><td><code>pinStore</code></td><td>Where downloaded pins are kept. By default they are forgotten when the app stops.</td></tr>
            <tr><td><code>downloadTimeout</code></td><td>How long one download may take. 10 seconds by default.</td></tr>
            <tr><td><code>reportOnly</code></td><td>Reports failures through <code>logger</code> without blocking. Useful for a first rollout.</td></tr>
            <tr><td><code>allowWithoutPins</code></td><td>Allows connections until the first pins arrive. Off by default, because those connections are unprotected.</td></tr>
            <tr><td><code>logger</code>, <code>onRefresh</code></td><td>Called for each checked connection, and after each attempt to download pins.</td></tr>
          </tbody>
        </table>

        <div className={styles.warning}>
          <p><strong>⚠️ Warning:</strong> Without any pins, connections to pinned hosts fail. Set{' '}
          <code>bundledPins</code> so that the first launch works while the pin server is down.</p>
        </div>
      </section>

      <section>
        <h2 id="publishing">Publishing Pins</h2>
        <p>
          <a href="https://github.com/jermeyyy/seal/blob/main/scripts/seal-pins.sh">seal-pins.sh</a> creates
          signing keys, computes pins and signs the file. It needs only <code>openssl</code>.
        </p>
        <CodeBlock code={pinningScriptExample} language="bash" title="Terminal" />
        <CodeBlock code={pinningFileExample} language="json" title="pins.json" />
        <p>
          A pin is the Base64 SHA-256 hash of a public key, the format that OWASP and Apple describe. The{' '}
          <code>sha256/</code> prefix is optional. A pin may belong to your server's key or to a certificate
          authority in its chain.
        </p>
        <p>
          Keep the signing key off the pin server, and store the backup key somewhere else.
        </p>
      </section>

      <section>
        <h2 id="rotation">Rotating Certificates</h2>
        <p>A renewed certificate that keeps the same key needs no change. To change the key:</p>
        <ol>
          <li><strong>Before you need it</strong>, create the next key, store it away from the server and publish its pin in <code>next</code>. Seal requires this.</li>
          <li><strong>Switch</strong> the server to a certificate for the next key. Apps accept both <code>current</code> and <code>next</code>.</li>
          <li><strong>When every server has switched</strong>, publish a file with the new key in <code>current</code>, another new key in <code>next</code>, and a higher <code>sequence</code>.</li>
        </ol>
        <p>
          Apps look for new pins once a day, or after the optional <code>refreshAfter</code> time, and also
          when no pin matches. They reject a lower <code>sequence</code>, and changed pins under the same number.
        </p>

        <h3 id="emergency">If Something Goes Wrong</h3>
        <ul>
          <li><strong>You lost both server keys:</strong> publish a file with new pins. Apps download it as soon as no pin matches.</li>
          <li><strong>You need to switch pinning off:</strong> publish <code>"enforce": false</code> for the host.</li>
          <li><strong>You lost the signing key:</strong> sign with the backup key, and replace the lost one in your next app release.</li>
        </ul>
      </section>

      <section>
        <h2 id="next-steps">Next Steps</h2>
        <ul>
          <li><Link to="/guides/okhttp">OkHttp Integration</Link> — Certificate Transparency with OkHttp</li>
          <li><Link to="/guides/ktor">Ktor Integration</Link> — For multiplatform HTTP clients</li>
          <li><Link to="/why-ct">Why CT?</Link> — How pinning and Certificate Transparency differ</li>
        </ul>
      </section>
    </article>
  )
}
