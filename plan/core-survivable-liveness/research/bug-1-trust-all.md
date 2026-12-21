# core-survivable-liveness — research notes

## bug-1-trust-all.md — trust-all hostname verification

### Verified facts (empirically reproduced on OpenJDK 21.0.12.1)

- `java.net.http.HttpClient` **always** performs HTTPS endpoint
  identification (SAN/hostname check). `SSLParameters.setEndpointIdentificationAlgorithm("")`,
  `null`, and omitting `sslParameters` entirely ALL still fail with
  `SSLHandshakeException: (certificate_unknown) No subject alternative
  DNS name matching <host> found.` against a TLS 1.3 server whose cert
  SAN does not match. Reproduced locally with trust-all X509TrustManager.
- The only JDK escape hatch is the system property
  `jdk.internal.httpclient.disableHostnameVerification` — **static final,
  JVM-wide, read once** (jdk.internal.net.http.common.Utils), affects
  EVERY HttpClient including DEFAULT/CUSTOM, documented "for testing
  purposes only". User explicitly rejected JVM-wide and JAVA_OPTS.
- Therefore per-client hostname bypass requires a different HTTP
  engine behind the `java.net.http.HttpClient` type.

### Candidate engines

- **OkHttp (recommended)**: `okhttp3.OkHttpClient` supports
  `hostnameVerifier { _, _ -> true }` + custom `SSLSocketFactory`/
  `X509TrustManager` trust-all + `ConnectionSpec`/TLS versions.
  Deps: `com.squareup.okhttp3:okhttp` (+ `com.squareup.okio:okio` transitively).
  Java-friendly API from Java 8+.
- Apache HttpClient 5: `NoopHostnameVerifier` + `TrustAllStrategy`;
  heavier dep tree (httpclient5, httpcore5, slf4j). Viable fallback.

### API constraint

`ModuleManager.getTrustEveryOneHttpClient()` returns
`java.net.http.HttpClient`; SDK `NetworkRequestSenderModule` constructs
`new NetworkRequestSenderModule(client)` and calls `client.send(request,
bodyHandler)` with `HttpRequest`/`HttpResponse<T>`/`BodyHandler<T>`.
The fix must be a `java.net.http.HttpClient` **subclass/adapter** that
delegates transport to OkHttp while translating requests/responses and
driving the caller's JDK `BodyHandler`/`BodySubscriber` machinery so ALL
body-handler types keep working.

### BC surface

- Public signature `ModuleManager.getTrustEveryOneHttpClient()` unchanged.
- `TrustEveryOneHttpClientBuilder.build()` return type unchanged
  (`ProcessingResult<HttpClient>`); returned impl class is internal.
- New Maven dependency (okhttp) is additive to core's pom — BC-safe.
- Behavior change is the INTENDED fix: trust-all now bypasses hostname
  verification as documented. DEFAULT/CUSTOM untouched (still "HTTPS"
  endpoint identification).
- `TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION` pin must be honored
  (OkHttp `ConnectionSpec`/`sslSocketFactory` enabledProtocols).
