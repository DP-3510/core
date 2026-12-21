# S1 review — trust-all OkHttp adapter

- Step: S1 (`core-survivable-liveness`, Bug 1)
- Stage: implementation review, round 1
- Date: 2026-12-19
- Reviewer: independent subagent (read-only on target repo except this file)

## Verdict: APPROVED

## Evidence inspected

- `git status`/`git diff` on `dev`: exactly 4 touched paths — `core/pom.xml` (M), `TrustEveryOneHttpClientBuilder.java` (M), `TrustEveryOneHttpClientImpl.java` (new), `TrustEveryOneHttpClientImplTest.java` (new). No stray files.
- Full read of `TrustEveryOneHttpClientImpl.java` (763 lines), `TrustEveryOneHttpClientImplTest.java` (625 lines), builder diff, pom diff.
- `research/s0-audit.md` §4 abstract-method checklist, §7 deviations; `impl-notes/s1.md` claims.
- Ran myself: `mvn -B -ntp -f core/pom.xml test -Dtest='TrustEveryOneHttpClientImplTest'` → **11 run, 0 failures** (2.37s). `mvn ... -Dtest='HttpClientBuildersTest'` → **9 run, 0 failures**. `-Xlint:all -Werror` clean (BUILD SUCCESS both runs).
- Verified D1 deviation directly in `~/.m2`: `okhttp-5.5.1.jar` is a 3-entry stub (MANIFEST + kotlin metadata, zero classes); `okhttp-jvm-5.5.1.jar` contains 385 classes. The `okhttp-jvm` coordinate is correct and required for Maven.

## Acceptance criteria check

1. **12 abstract methods** — all present: `cookieHandler`, `connectTimeout`, `followRedirects`, `proxy`, `sslContext`, `sslParameters`, `authenticator`, `version`, `executor` (Impl:173–220), `send` (:224), `sendAsync` x2 (:233, :290). Lifecycle overrides (`shutdown`/`shutdownNow`/`awaitTermination`/`isTerminated`, :301–325) correct. `sendAsync` runs on a private cached executor with explicitly daemon threads named `trust-every-one-http-client-async` (:116–125); cancellation is best-effort via `AtomicReference<Call>` + `whenComplete` (:240–284) with pre-cancel checks in the worker. javac compiled → no abstract left unimplemented.
2. **OkHttp config** — trust-all `X509TrustManager` via `sslSocketFactory(sslSocketFactory, trustManager)` (:141), `HostnameVerifier` returning `true` (:144–152), TLS pin via `ConnectionSpec.Builder(true).tlsVersions(tlsVersion)` (:136–138), `connectTimeout` only when `>0` (:165–166), `followRedirects(false)` + `followSslRedirects(false)` (:155–156), `retryOnConnectionFailure(false)` (:158). CLEARTEXT spec appended so plain `http://` still works (:153) — correct, matches JDK client behavior.
3. **BodyHandler driving** — generic: `handler.apply(AdapterResponseInfo)` → `onSubscribe` → demand-aware `Flow.Subscription` replaying 64 KiB chunks honoring `request(n)`/`cancel` (:640–658) → `onComplete` → `getBody().toCompletableFuture().get()` with ExecutionException unwrapping (:469–499). Works for `ofString` and `ofInputStream` — both proven green in `testByteArrayAndInputStreamHandlers`/`testGetNoBodyWithStringHandler`. Request `BodyPublisher` drained generically via `Flow.Subscriber` (:402–431).
4. **Builder** — diff confirms all three guards, the SECURITY refusal message, and the SECURITY success message preserved verbatim; only the `HttpClient.newBuilder()...build()` construction swapped (:54–59); unused `Duration` import removed. `build()` signature unchanged.
5. **BC** — additive public class only; no existing signature touched. pom dep is additive `okhttp-jvm:5.5.1` (D1 verified correct — see evidence).
6. **Style** — anonymous classes throughout (no lambdas), section comments (`// VARIABLES`, `// CONSTRUCTORS`, `// SEND`, `// TRANSLATION`, `// INTERNAL`), one-param-per-line ctor, `catch`/`else` on new lines, messages end with periods and `[brackets]`. `Optional`/enhanced-for appear but are either interface-forced (`HttpClient` accessors) or match existing repo practice (`NetworkRequestSenderModule.java:410` uses the same enhanced-for). Exceptions are the `java.net.http` contract — ProcessingResult correctly not applied. Compiled under `-Werror`.
7. **Tests** — 11 tests, all required legs present and verified green by me: wrong-SAN self-SAN-less cert where trust-all succeeds AND a control JDK client replicating the OLD builder config fails with `SSLHandshakeException` (:115–144 — the Bug 1 regression pin); TLS version enforcement both directions (:147–177); connect timeout accessor + transport (:180–204); ofString/ofByteArray/ofInputStream handlers; async 2-arg + 3-arg; cancellation; accessor surface; multi-value headers; byte[] publisher.
8. **Security** — class-level comment block (:59–87) documents BOTH bypasses and the unchanged SEC-001 double opt-in; scope limited to this client; `CookieManager` accessor documented as not wired to transport; OkHttp `CookieJar` stays default NO_COOKIES.
9. **Verification** — I reproduced the implementer's test evidence myself (11/11 + 9/9 green). Full-suite 1619-test claim not rerun; module-scoped evidence is consistent and plausible.

## Non-blocking observations (do not hold the step)

- `ByteBufferBodySubscription.drain()` (:640) recurses if a subscriber issues small synchronous `request()` calls inside `onNext` — deep recursion is possible for very large bodies with a per-chunk-demand subscriber. All JDK `BodyHandlers` used in the ecosystem request large/upfront demand, and tests pass; note for future hardening only.
- `Content-Type` on a **bodyless** GET/HEAD is captured in `newCall` (:346–352) but dropped because `toRequestBody` returns null before applying it (:379–380). JDK client would send the header. Edge case; production sends Content-Type only with POST/PUT bodies.
- Test keystore password is passed to the `keytool` subprocess via `new String(STORE_PASSWORD)` (Test:91–92) — test-only fixture, `char[]` field itself is correct; acceptable.
- `sendAsync` 3-arg overload silently ignores `PushPromiseHandler` — documented in code and class comment; zero callers per audit.
- `HttpHeaders.of` accept-all predicate (:519–527) could throw on exotic header values containing characters outside the HTTP token set; OkHttp already validates on the wire side, so risk is minimal.

## Deviations confirmed acceptable

- **D1** `okhttp` → `okhttp-jvm`: verified — `okhttp-5.5.1.jar` is an empty Gradle-metadata stub; `okhttp-jvm` carries the classes. pom comment documents this.
- **D2** `followRedirects(false)`: matches JDK `Redirect.NEVER` default (audit §7.1); plan.md's "default true" was wrong. Correct call.
- **D3/D4**: TLS test server built in-test via keytool (no SAN → exercises the exact Bug 1 shape); `HttpRequest.timeout()` → OkHttp `call.timeout()` whole-call bound — documented, bounded by outer `future.get(timeout)` in `NetworkRequestSenderModule`.

## Follow-up

No re-review required. S5 must still run the full `mvn clean verify` (incl. advisory japicmp — expect additions-only diff) and the env-config consistency audit should note the `okhttp`→`okhttp-jvm` coordinate.
