# core-survivable-liveness — PLAN

Work type: fix | Purpose branch: dev (public repo — dev first, green CI, promote to main only on explicit user request)
Target repo: /home/main/Projects/Repositories/own/sdks/core
Read-only evidence roots used in research: apps/quant-research-engine, sdks/infra-plane-integration-sdk

## Goal

Two production bugs observed in QRE docker deployment, both fixed core-side only so no upper layer (L1/L2/app Main) ever handles them:

1. **Trust-all client is not trust-all.** `TrustEveryOneHttpClientBuilder` builds a `java.net.http.HttpClient` whose `setEndpointIdentificationAlgorithm("")` is a no-op — JDK 21 always enforces HTTPS SAN/hostname verification (empirically reproduced). Result: `SSLHandshakeException certificate_unknown` against infra-plane's self-signed cert that lacks the service DNS name in SANs. Fix: give the trust-all client a real engine (OkHttp) behind the `java.net.http.HttpClient` type so it genuinely bypasses hostname verification — per-client, no JVM-wide property.

2. **JVM dies on main()-return when flags say it must not.** Core creates ZERO non-daemon threads; healthy apps survive only because JDK HttpClient's selector thread is accidentally non-daemon. With `MAIN_MODULE_FAILSAFE_MODE=true`/`MAIN_MODULE_NEVER_TERMINATE_MODE=true`, an L2 failure that returns "success" (or any path where no non-daemon thread exists) lets `main()` return → JVM exits. `NEVER_TERMINATE` only suppresses `shutdown(status!=0)` calls — irrelevant when nobody calls shutdown. Fix: core installs a non-daemon liveness sentinel at bootstrap gated by those flags; upper layers untouched.

## Hard constraints (user-mandated)

- **BC preserved**: no public signature changes; flags default off → zero behavior change when unset; additive Maven dep only.
- **No JVM-wide workaround** (`jdk.internal.httpclient.disableHostnameVerification` rejected; no JAVA_OPTS).
- **Core-side only**: SDK/QRE/app code unchanged by this initiative (QRE-side follow-ups are a separate optional task).
- DP-3510 style: ProcessingResult discipline, `// SECTION` comments, 4-space, no streams/lambdas/var in new code where style forbids (match neighboring lifecycle code).

## Design summary

### Bug 1 — trust-all via OkHttp adapter

- New `core/.../tools/network/` (or `builders/clients/` — implementer picks per conventions): `TrustEveryOneHttpClientImpl extends java.net.http.HttpClient`.
  - Wraps `okhttp3.OkHttpClient` configured: trust-all `X509TrustManager` via custom `SSLSocketFactory`/`X509TrustManager` on `sslSocketFactory`, `hostnameVerifier { _, _ -> true }` equivalent in Java (`(h, s) -> true`), `connectionSpecs`/`sslSocketFactory` honoring `TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION`, connect timeout from module.
  - `send(HttpRequest, BodyHandler<T>)`: translate method/URI/headers/body-publisher→OkHttp Request; execute synchronously on calling thread (or delegate); buffer response; construct `HttpResponse<T>` by driving the JDK `BodyHandler.apply(statusCode, headers, subscriber)` → feed bytes via `BodySubscriber` reactive-streams contract (`onSubscribe`→`Subscription.request`→`onNext(ByteBuffer)`→`onComplete`) → `getBody()`. Must support ALL BodyHandler types generically — audit actual usage first (S0).
  - `sendAsync`: wrap send on a daemon executor → `CompletableFuture<HttpResponse<T>>` + `Cancelable` via `Future` cancellation best-effort.
  - `cookieHandler`/`executor`/`followRedirects`/`version`/`proxy`/`authenticator`/`connectTimeout` accessors: return configured values or sensible defaults; `cookieHandler`/`executor` optional.
- `TrustEveryOneHttpClientBuilder.build()`: keep all existing guards (module null, BUILD flag, OVERRIDE flag, TLS version) — replace only the `HttpClient.newBuilder()...build()` with `new TrustEveryOneHttpClientImpl(...)`.
- pom.xml: add `com.squareup.okhttp3:okhttp` — pick latest stable ≥7 days old, no floating ranges.
- Security: the class javadoc/comments must state it bypasses chain AND hostname verification; remains behind SEC-001 double opt-in.

### Bug 2 — JvmLivenessSentinelModule

- New `core/lifecycle/JvmLivenessSentinelModule` (final, private ctor, static `ensureSentinelEngaged()` single-flight like TerminalKeepAliveModule): one non-daemon thread `jvm-liveness-sentinel`, interruptible sleep loop (e.g. 30s), exits on interrupt or `CoreLifecycleState.SHUTTING_DOWN`/`TERMINATED`. Never calls SHUTDOWN_HANDLER/System.exit.
- Install in `CoreStarterModule.processing()` after `BASIC_STARTED` mark, gated by `MAIN_MODULE_FAILSAFE_MODE || MAIN_MODULE_NEVER_TERMINATE_MODE` via null-safe `parseBoolean(..., false)` (same contract as `isShutdownModeFlagEnabled`). Covers BOTH bootstrap paths (CoreBootstrapModule and L1AppStarter's direct CoreStarterModule path). Flags off → no thread.
- Semantics: flag on → JVM cannot exit via main()-return/all-daemon for app lifetime; `shutdown(0)`/`$ terminate`/`$ g-stop`/System.exit unaffected.
- Marker fix: `TerminalModule.start()` should only set `NORMAL_TERMINAL_SESSION_ESTABLISHED` when the session is non-daemon (`!daemonThread` or after ensureNonDaemon) — prevents a daemon session from inerting FAILSAFE suppression while pinning nothing. Verify all consumers of the marker before changing.
- Test safety: sentinel stop in `ModuleManager.resetForTests()` (interrupt + join w/ timeout, mirroring TerminalKeepAliveModuleTest @AfterEach pattern).
- Keep existing `tryFailsafeTerminalKeepAlive` paths unchanged (operator UI on bootstrap failure).

## Steps

| Step | Content | Depends |
|---|---|---|
| S0 | Audit: BodyHandler/HttpRequest usage across core+SDK+QRE (which handlers, sync/async, streaming needs); OkHttp version selection; BC surface check (japicmp/revapi if repo has one — check pom) | — |
| S1 | `TrustEveryOneHttpClientImpl` + builder switch + pom dep + unit tests (wrong-SAN server: trust-all OK, default fails; body-handler coverage; TLS pin) | S0 |
| S2 | `JvmLivenessSentinelModule` + CoreStarterModule install + marker fix + resetForTests hook + unit tests | S0 |
| S3 | Integration tests: sentinel engage/disengage per flag; shutdown(0) unaffected; daemon-session marker; reset cleanup; extend ShutdownSuppressionModeTest/CoreBootstrapFailsafeModeTest | S1, S2 |
| S4 | Docs: env-var reference for both flags (sentinel semantics), trust-all security docs (hostname bypass now real), guarantees-registry if applicable; changelog | S1–S3 |
| S5 | Verify gate: `mvn clean verify` full suite green; BC check; scope audit | all |
| S6 | Publish: split commits on dev (impl / tests / docs) → push → PR dev→main only on explicit request | S5 |

## Open questions for planner/critics

- OQ1: BodyHandler generic driving — confirm approach covers `ofInputStream` (streaming semantics vs buffering; may need documented limitation if truly streaming required — check if SDK uses it).
- OQ2: OkHttp version — latest stable ≥7 days old at implementation time.
- OQ3: Does core have japicmp/revapi baseline? If yes, run it; public-API additions (new public class) are BC-safe, signature changes are not allowed.
- OQ4: Sentinel poll interval (suggest 30s) and whether it should also re-ensure keep-alive terminal — recommended NO (decoupled; keep-alive stays failure-path UI).
