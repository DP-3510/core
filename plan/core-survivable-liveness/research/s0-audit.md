# core-survivable-liveness — S0 audit

Mandate: inventory `java.net.http` usage across core + SDK + QRE (+ infra-plane), pick the OkHttp version, verify the `HttpClient` abstract-method surface, check body-size caps and TLS test utilities, and render the BC verdict. Read-only audit; this file is the only write.

Evidence roots inspected: `sdks/core` (target, writable), `sdks/infra-plane-integration-sdk`, `apps/quant-research-engine`, `apps/infra-plane` (all read-only). Repo was on branch `dev` at audit time (`git branch --show-current` → `dev`).

---

## 1. BodyHandler / HttpClient usage inventory

### Production paths (main sources only)

| Repo | File:line | API used | Handler / publisher type | Sync/async |
|---|---|---|---|---|
| core | `core/src/main/java/io/github/dp3510/core/tools/network/NetworkRequestSenderModule.java:549` | `effectiveClient.sendAsync(timedRequest, bodyHandler)` | generic `<T> BodyHandler<T>` param (caller-supplied) | **async only** |
| core | `core/src/main/java/io/github/dp3510/core/tools/adapters/VaultServerAdapterModule.java:85` | `requestsSender.trySend(request, HttpResponse.BodyHandlers.ofString())` | `ofString()` | via sender → async |
| SDK | `infra-plane-integration-sdk/.../tools/adapters/infra_plane/InfraPlaneAdapter.java:39,140` | `private BodyHandler<String> bodyHandler = BodyHandlers.ofString()` → `new NetworkRequestSenderModule(client).trySend(...)` | `ofString()` | via sender → async |
| SDK | `infra-plane-integration-sdk/.../request_builders/BaseRequestsBuilder.java:93,95` | `builder.POST/PUT(HttpRequest.BodyPublishers.ofString(body))` | request body publisher `ofString` | n/a |
| SDK | `infra-plane-integration-sdk/.../tools/network/HttpClientsFallbackHandler.java` | `ClientOperationInt.execute(HttpClient)` — opaque to transport | delegates to caller op (InfraPlaneAdapter → trySend) | async under the hood |
| QRE | — | **no direct `java.net.http` send/body-handler usage in main sources**; all transport goes through SDK `InfraPlaneAdapter`/`NetworkRequestSenderModule` | — | — |
| infra-plane | — | **no `HttpRequest`/`send`/`BodyHandler` usage in `infra-plane/src/main`** | — | — |

### Test-only usages (still must keep working — they exercise the same code path)

| Repo | File | Handler |
|---|---|---|
| core | `tools/network/NetworkRequestSenderModuleTest.java` (lines 41–262) | `ofString()` + `ofInputStream()` |
| core | `tools/network/NetworkLoopbackFailureMatrixTest.java:106–206` | `ofInputStream()` |
| core | `tools/network/NetworkRequestFailureClassificationTest.java` (many lines) | `ofString()` + `ofInputStream()` |
| core | `tools/network/NetworkRequestSenderAuditRemediationTest.java` (lines 55–351) | `ofString()` + `ofInputStream()`; `BodyPublishers.ofString` at :362 |
| core | `loaders/remote/secrets/NetworkSecretsLoaderModuleTest.java:397–422` | delegates `send`/`sendAsync` x2 to a real JDK `HttpClient` wrapper |
| core | `fault/http/StubHttpClient.java` | abstract base implementing the full non-send surface; `send` throws UOE |

### Handler-type verdict

- **`ofString()` is the only production handler** (Vault fetch + all SDK infra-plane calls).
- **`ofInputStream()` appears only in core tests**, but it is a first-class supported path: `NetworkRequestSenderModule.tryToBufferStreamBody` (`NetworkRequestSenderModule.java:1169–1198`) detects `response.body() instanceof InputStream` and drains it via `HttpResponseBodyReaderModule` under the per-response/aggregate byte caps. The adapter must therefore support `ofInputStream` generically — but see §5: the sender re-buffers it anyway, so full buffering inside the adapter is functionally equivalent (memory caveat noted below).
- **No `ofByteArray`, `ofLines`, `ofFile`, `BodyHandlers.buffering`, or custom `BodyHandler` implementations** exist anywhere in core/SDK/QRE/infra-plane production or test code.
- **Sync `send()` is never used in production.** Only `sendAsync(request, handler)` (2-arg) is used (`NetworkRequestSenderModule.java:549`). The 3-arg `sendAsync(request, handler, pushPromiseHandler)` overload has zero callers. `send()` appears only in test stubs/wrappers.
- **Request bodies**: production sends only `BodyPublishers.ofString` (SDK POST/PUT JSON) or no body (GET). No `ofByteArray`/`ofInputStream`/`ofFile` publishers in production.

**S1 implication**: the generic `BodyHandler.apply(statusCode, headers, BodySubscriber)` → `BodySubscriber` reactive-streams driving approach covers 100% of observed usage. A minimal-but-correct implementation can special-case nothing; it must honor the `BodySubscriber` contract (`onSubscribe`→`request(n)`→`onNext(ByteBuffer)`→`onComplete`) because `ofInputStream`'s subscriber is demand-driven.

---

## 2. `core/pom.xml` dependency / plugin audit

File: `core/pom.xml` (module dir `core/`, version `2.0.0-beta-01-SNAPSHOT`, Java 21 via `maven.compiler.release`).

- **HTTP client deps**: NONE. No OkHttp/Apache/Jetty anywhere; `java.net.http` is JDK-only today.
- **Existing deps**: `spring-boot-starter-webmvc` (optional), `tools.jackson.core:jackson-databind` (version from `jackson-bom 3.3.1` import, pom.xml:84–90). BOM imports: `tools.jackson:jackson-bom:3.3.1`, `spring-boot-dependencies:4.2.0` (pom.xml:82–99). JUnit comes transitively via Spring Boot BOM → `org.junit.jupiter:junit-jupiter` test-scoped (pom.xml:113–117); surefire 3.7.0, `useModulePath=false` (pom.xml:221–229) — important: classpath (unnamed-module) mode means JDK-internal packages are still not exported, but `com.sun.net.httpserver` IS used by existing tests without `--add-modules` (see §5).
- **Test-scoped extras**: JMH 1.37, JCStress 0.16 (both opt-in profiles only).
- **BC gate EXISTS**: `japicmp-maven-plugin 0.28.0` bound to `verify` phase (pom.xml:295–330) + `exec-maven-plugin` running `core/japicmp-baseline.sh` at `post-integration-test` (pom.xml:274–293). Baseline = jar built from `HEAD~1` in a detached worktree; **advisory only** — `breakBuildOn*` all `false` (pom.xml:313–318). New public types will show as additions; signature changes would show as modifications — run it at S5.
- Compiler gate: `-Xlint:all -Werror` for main AND test (`-Xlint:-processing` for tests only, pom.xml:189–219) — new code must be warning-clean.
- Enforcer: Java `[21,)`, Maven `[3.8,)`.
- Repo has no `revapi`; japicmp is the only API-diff tool.

---

## 3. OkHttp version selection

Checked Maven Central (`repo1.maven.org/maven2/com/squareup/okhttp3/okhttp/maven-metadata.xml` + Sonatype Central timestamps), current date 2026-12-19 UTC.

| Version | Central publish timestamp | Age |
|---|---|---|
| **5.5.1** (latest release) | 2026-10-19 (ts 1792637235000) | ~2 months — **≥7 days ✓** |
| 5.5.0 | 2026-08-16 | older |
| 5.4.0 | 2026-06-08 | older |
| 5.3.2 | 2025-11-17 | older |

**Choice: `com.squareup.okhttp3:okhttp:5.5.1`** — latest stable (non-alpha) release, comfortably older than 7 days, satisfies the "latest stable ≥7 days old" rule exactly like the repo's own jcstress-version comment convention ("latest RELEASED version on Maven Central, >7 days old").

Transitives (from `okhttp-5.5.1.pom`): `com.squareup.okio:okio:3.18.1` (runtime), `org.jetbrains.kotlin:kotlin-stdlib:2.1.21` (runtime). **Planner note**: OkHttp 5.x carries kotlin-stdlib as a runtime dep — heavier than a pure-JDK client but acceptable; SBOM (cyclonedx) will pick it up automatically. No floating ranges — pin `5.5.1` literally.

---

## 4. `java.net.http.HttpClient` abstract-method checklist (verified via `javap` on the running JDK)

Abstract methods an adapter MUST implement (12 total):

| Method | Signature | S1 guidance |
|---|---|---|
| `cookieHandler()` | `Optional<CookieHandler>` | return `Optional.empty()` or a `CookieManager` — pick one, document (plan suggests CookieManager; empty is simpler and matches JDK default behavior of none) |
| `connectTimeout()` | `Optional<Duration>` | return configured `TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS` |
| `followRedirects()` | `Redirect` | return `Redirect.NORMAL`? — JDK `HttpClient.newBuilder()` default is `Redirect.NEVER`; OkHttp default follows redirects. **Set OkHttp `followRedirects(false)` OR return NEVER** to match JDK default; decide in S1 (plan says default true — **deviation risk**, see §7) |
| `proxy()` | `Optional<ProxySelector>` | `Optional.empty()` (current builder never sets a proxy) |
| `sslContext()` | `SSLContext` | return the trust-all SSLContext built in the builder |
| `sslParameters()` | `SSLParameters` | return configured params (TLS version pin); **do not** set endpoint-identification — OkHttp hostnameVerifier handles bypass |
| `authenticator()` | `Optional<Authenticator>` | `Optional.empty()` |
| `version()` | `Version` | `Version.HTTP_2`? JDK builder default is `HTTP_2`; OkHttp negotiates via ALPN — return `HTTP_2` for honesty |
| `executor()` | `Optional<Executor>` | `Optional.empty()` (JDK default = internal executor) or the daemon executor used for sendAsync |
| `send(request, handler)` | `<T> HttpResponse<T>` throws IOException, InterruptedException | delegate to sendAsync + `get()` or direct OkHttp `execute` |
| `sendAsync(request, handler)` | `<T> CompletableFuture<HttpResponse<T>>` | daemon-executor wrap; OkHttp `enqueue` is also viable |
| `sendAsync(request, handler, pushPromiseHandler)` | same + `PushPromiseHandler<T>` | **zero callers** — may throw `UnsupportedOperationException` (documented) or delegate ignoring push promises |

Non-abstract (default impls, verified): `newWebSocketBuilder()` (has a default — throws UOE in JDK; StubHttpClient overrides it anyway), `shutdown()`, `awaitTermination`, `isTerminated`, `shutdownNow()`, `close()` (AutoCloseable). Adapter should override `close()`/`shutdown()` to shut down its OkHttpClient/dispatcher if it owns executor resources — daemon threads keep JVM-exit semantics safe regardless.

Test-harness precedent: `core/src/test/java/io/github/dp3510/core/fault/http/StubHttpClient.java` already implements this exact surface with inert defaults — a ready-made checklist for the impl.

---

## 5. Body-size caps and TLS test utilities

### Body caps (upstream enforcement)

`ClientsModule` (`core/src/main/java/io/github/dp3510/core/modules/ClientsModule.java`):

- `HTTP_RESPONSE_MAX_BODY_BYTES` — default `DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES = 1 GiB` (:13)
- `HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES` — default 1 GiB aggregate across in-flight reads (:19)
- `HTTP_BODY_READER_POOL_SIZE` (default 4, cap `MAX_BODY_READER_POOL_SIZE=64`), `HTTP_BODY_READER_QUEUE_CAPACITY` (default 256), `HTTP_BODY_READER_WAIT_ENABLED`/`_MILLIS` (bounded backpressure, `NetworkRequestSenderModule.java:1228–1270`)

**Where enforced**: `NetworkRequestSenderModule.resolveMaxResponseBodyBytes/resolveAggregateMaxBodyBytes` (:192–230) → `readStreamBody`/`HttpResponseBodyReaderModule` — **only for `InputStream` bodies** via `tryToBufferStreamBody` (:1169–1198). For `ofString`/`ofByteArray` handlers, the JDK `BodyHandler` buffers the entire body inside `sendAsync`'s future **before** the module sees it — the byte caps do NOT bound those. This is pre-existing behavior the adapter inherits: buffering inside the adapter adds no new exposure class (a hostile peer could already force an unbounded `ofString` buffer under the JDK client). For `ofInputStream`, the adapter buffering eagerly would move buffering earlier but the sender's reader module still enforces caps on the drained stream — functionally safe, slightly more peak memory. **No streaming requirement exists in production**; full buffering in the adapter is acceptable and should be documented as a limitation for `ofInputStream` (stream becomes a `ByteArrayInputStream`-backed replay — exactly what `BufferedHttpResponse`/`tryToBufferStreamBody` already produce at :1191).

### TLS test utilities — **NONE EXIST**

- `core/src/test` contains **no `HttpsServer`, no self-signed cert generation, no keystore fixtures**. Existing loopback tests use plain-HTTP `com.sun.net.httpserver.HttpServer` bound to `127.0.0.1` ephemeral ports: `NetworkLoopbackFailureMatrixTest.java:222–249`, `ColdStartBootstrapTest.java:182`, `NetworkSecretsLoaderModuleTest.java:236`.
- SDK, QRE, infra-plane test trees: zero TLS-server utilities (greps for `HttpsServer|KeyStore|SSLContext|X509|generateKeyPair` — only unrelated Mongo keystore tests in infra-plane).
- `StubHttpClient`/`ScriptedHttpClient`/`HangingHttpClient` etc. are all scripted `HttpClient` fakes, not real TLS servers.

**S1 implication (risk)**: the wrong-SAN TLS test must build its own `com.sun.net.httpserver.HttpsServer` + self-signed cert. Options: (a) `keytool` subprocess into `@TempDir` (JDK-bundled, no deps, ~50 lines), (b) embed a static PEM cert+key as test resources (fastest, but cert expiry must be far-future), (c) `sun.security.x509` internal API — **not exported**, and surefire runs classpath mode so it still needs `--add-exports`; avoid. Recommend (a) or (b). No existing helper to reuse.

---

## 6. BC verdict

- **No public/protected signature changes required.** `ModuleManager.getTrustEveryOneHttpClient()` returns `java.net.http.HttpClient` (unchanged); `TrustEveryOneHttpClientBuilder.build()` keeps `ProcessingResult<HttpClient>` return type — only the constructed impl class changes (internal detail).
- **New public types are additive-OK**: `TrustEveryOneHttpClientImpl` (new class) + possible private `HttpResponse<T>` impl. `BufferedHttpResponse` already exists but wraps an existing `HttpResponse` — the adapter needs a from-scratch `HttpResponse` impl (statusCode/request/headers/body/uri/version/sslSession/previousResponse) since there is no OkHttp response to delegate to.
- `core/pom.xml` gains one compile dep (`okhttp:5.5.1`) — additive; consumers of the core jar transitively get okhttp+okio+kotlin-stdlib. Acceptable per plan ("additive Maven dep only").
- japicmp will run at `verify` (advisory) — expected diff: additions only.
- Behavior change is the intended fix; DEFAULT/CUSTOM clients untouched.

---

## 7. Deviations / risks / open questions for S1–S2

1. **Redirect default mismatch**: plan.md says "followRedirects default true (match java.net.http default)" — **incorrect**: JDK `HttpClient.Builder` default is `Redirect.NEVER`. OkHttp default follows redirects. To preserve behavior, either set OkHttp `followRedirects(false)` or document the divergence. **Recommend matching JDK (`NEVER`)** — flag for planner.
2. **`sendAsync` executor**: OkHttp `enqueue` uses its own dispatcher threads (non-daemon? OkHttp dispatcher threads ARE daemon in recent versions — verify at impl time; if not, provide a daemon `Executor` to OkHttpClient). Alternatively wrap blocking `execute` on a core-owned daemon executor. Either way `executor()` accessor should return `Optional.empty()` or that executor consistently.
3. **`ofInputStream` semantics**: adapter buffering means `response.body()` is an `InputStream` over already-buffered bytes — fine for `NetworkRequestSenderModule` (it drains+caps anyway) but document that true streaming is NOT provided.
4. **BodyPublisher coverage**: production needs only `ofString` (+ no-body GET). Adapter should still implement the `BodyPublisher` reactive contract generically (`contentLength`, `subscribe(subscriber)` → `onSubscribe`/`request`/`onNext`/`onComplete`) to support `ofByteArray`/`ofInputStream` publishers for free; `ofFile`/custom publishers need the same contract — it's uniform.
5. **Header restrictions**: `java.net.http` forbids some headers at request-build time, so anything that reaches `send` is already legal; pass headers through, skipping `Host`/`Content-Length` (OkHttp sets these itself — `Host` especially must not be duplicated).
6. **TLS version pin**: `TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION` must map to OkHttp `ConnectionSpec`/`sslSocketFactory.enabledProtocols` — OkHttp `ConnectionSpec.Builder(tlsVersions)` + custom `SSLSocketFactory` wrapping the trust-all `SSLContext` (OkHttp requires the SSLSocketFactory+X509TrustManager pair; `sslSocketFactory(sslSocketFactory, trustManager)` overload).
7. **No TLS test server exists** — budget test-infra work in S1 (keytool subprocess or embedded PEM recommended).
8. **OkHttp 5.x Kotlin runtime dep** — first Kotlin-stdlib consumer in core's dep tree; verify no module-path/`Automatic-Module-Name` conflict (`Automatic-Module-Name: io.github.dp3510.core` unaffected; okhttp has its own Automatic-Module-Name `okhttp3`? verify at build).
9. **QRE/SDK need zero changes** — confirmed no direct transport code outside `NetworkRequestSenderModule`.
10. **S2 untouched by this audit** — sentinel design inputs already in `research/jvm-liveness.md`; nothing new found contradicting it.

## Sources inspected

- `core/core/src/main/java/io/github/dp3510/core/tools/network/NetworkRequestSenderModule.java` (full)
- `core/core/src/main/java/io/github/dp3510/core/tools/network/{BufferedHttpResponse,HttpResponseBodyReaderModule,HttpResponseBodyBudgetModule,NetworkRequestStage}.java`
- `core/core/src/main/java/io/github/dp3510/core/builders/clients/{TrustEveryOneHttpClientBuilder,DefaultHttpClientBuilder,CustomHttpClientBuilder}.java`
- `core/core/src/main/java/io/github/dp3510/core/modules/ClientsModule.java`
- `core/core/src/main/java/io/github/dp3510/core/loaders/remote/secrets/NetworkSecretsLoaderModule.java`, `tools/adapters/VaultServerAdapterModule.java`
- `core/core/pom.xml`, `core/core/japicmp-baseline.sh`
- `core/core/src/test/java/io/github/dp3510/core/fault/http/*`, `tools/network/*Test.java`, `loaders/remote/secrets/NetworkSecretsLoaderModuleTest.java`, `ColdStartBootstrapTest.java`
- SDK: `tools/adapters/infra_plane/InfraPlaneAdapter.java`, `request_builders/BaseRequestsBuilder.java`, `tools/network/HttpClientsFallbackHandler.java`
- QRE + infra-plane: repo-wide greps (no production java.net.http send sites)
- Maven Central metadata/POMs for okhttp 5.5.1; `javap java.net.http.HttpClient` on JDK 21
