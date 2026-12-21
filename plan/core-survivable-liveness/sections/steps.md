# core-survivable-liveness — STEPS (handoff spec for core agent)

Target repo root: `/home/main/Projects/Repositories/own/sdks/core`
Module: `core/` (pom at `core/pom.xml`). Java 21, Maven, JUnit tests under `core/src/test/java/io/github/dp3510/core/`.
Style: read `/home/main/.codex/skills/dp3510-java-style/SKILL.md` first — ProcessingResult discipline, `// SECTION` comments, member ordering, no streams/lambdas/var/Optional/enhanced-for where style forbids, catch→ProcessingResult.error, messages end with period + `[brackets]` for values.
Public repo rules (AGENTS.md): work on `dev` only; never commit to `main`; push dev + green CI before any main promotion (promotion itself only on explicit user request).

Global rules for every step:
- Fresh implementer per step; independent reviewer per step; CHANGES_REQUESTED loops back to implementer.
- `mvn -B -ntp -f core/pom.xml test` (or module-scoped `-Dtest=`) must stay green; full `mvn -B -ntp -f core/pom.xml clean verify` at S5.
- BC gate: no existing public/protected signature may change. New public types are additive-OK. If pom has japicmp/revapi, run it.
- Do NOT touch SDK/QRE/apps repos — read-only evidence only.
- Update `plan/core-survivable-liveness/STATUS.md` + write `impl-notes/<step>.md` per step; reviews to `reviews/`.

---

## S0 — audit (read-only, produces research/s0-audit.md)

1. Grep core+SDK+QRE for `BodyHandlers.`, `BodyHandler<`, `.send(`, `.sendAsync(` on java.net.http types — list every BodyHandler type actually used in production paths (expect ofString dominant; note ofByteArray/ofInputStream/ofLines/custom).
2. Check `core/pom.xml` for existing HTTP client deps, test deps (junit version), and any japicmp/revapi/baseline plugin.
3. Pick OkHttp version: latest stable release ≥7 days old (check Maven Central); record choice + rationale.
4. Verify `java.net.http.HttpClient` abstract methods to implement: `send`, `sendAsync` (x2), `cookieHandler`, `connectTimeout`, `followRedirects`, `proxy`, `sslContext`, `sslParameters`, `authenticator`, `version`, `executor`.
5. Output: research/s0-audit.md with handler-usage table, dep choice, abstract-method checklist, BC verdict.

## S1 — trust-all OkHttp adapter

Files (new unless noted):
- `core/src/main/java/io/github/dp3510/core/tools/network/TrustEveryOneHttpClientImpl.java` (or builders/clients/ per S0 convention pick — MUST live where builders can reach it; public class OK since ModuleManager exposes HttpClient type only).
- `core/src/main/java/io/github/dp3510/core/builders/clients/TrustEveryOneHttpClientBuilder.java` (EDIT: swap HttpClient construction only).
- `core/pom.xml` (EDIT: add okhttp dep).
- Tests under `core/src/test/java/io/github/dp3510/core/tools/network/` (or matching package).

Requirements:
- Extends `java.net.http.HttpClient`; ctor takes (SSLContext or trust-all material, protocols[], connectTimeoutMs) — design per style; keep trust-all X509TrustManager generation inside impl or reuse builder's.
- OkHttpClient: `sslSocketFactory` with trust-all manager + `TrustAllHostnameVerifier` (`(hostname, session) -> true`), `connectionSpecs`/`sslSocketFactory.enabledProtocols` honoring the configured TLS version string, connectTimeout, followRedirects default true (match java.net.http default), retryOnConnectionFailure false (match JDK default? verify — JDK default is false for HttpClient? actually JDK HttpClient doesn't retry; set false).
- Request translation: method, URI, version (HTTP_1_1/HTTP_2 → OkHttp handles), headers (skip restricted? java.net.http restricts some headers — pass through what's allowed), BodyPublisher→RequestBody (byte[]/String/InputStream/StringPublisher support; audit S0 for what's needed — support at least ofString/ofByteArray paths; document limitations).
- Response: statusCode, headers (multimap→Headers arrays), `HttpResponse<T>` impl; body via JDK BodyHandler driving (see plan.md Bug1). Buffer body fully (ecosystem bodies ≤ configured caps anyway — NetworkRequestSenderModule enforces caps upstream? verify; if streaming needed, document).
- `sendAsync` x2 → CompletableFuture on daemon executor; cancellation best-effort.
- Remaining abstract methods return configured values (cookieHandler→empty CookieManager or throw UnsupportedOperationException? Prefer returning a CookieManager instance; document choice).
- Builder: preserve ALL guards/messages; replace only client construction; keep SECURITY log message (update text to reflect real trust-all? keep message, it's accurate).
- Tests MUST include: wrong-SAN TLS server (reuse pattern: com.sun.net.httpserver.HttpsServer with self-signed cert generated in-test via keytool-equivalent or test resources — check existing core test utilities for TLS test servers first!) asserting trust-all succeeds where a DEFAULT-style client fails; body-handler round-trips for each used type; TLS version enforcement; timeout propagation.

## S2 — liveness sentinel + never-terminate workability (REVISED per user directive 2026-12-19)

User directive: NEVER_TERMINATE must REALLY work — app stays alive AND workable (terminal must function); standard shutdown keeps flag verification; `$ terminate` gets an explicit bypass path no flag check can block. FAILSAFE keeps existing lazy/bootstrap-window semantics (user did not ask to change it).

Files:
- NEW `core/src/main/java/io/github/dp3510/core/lifecycle/JvmLivenessSentinelModule.java`
- EDIT `core/src/main/java/io/github/dp3510/core/core/CoreStarterModule.java` (install after BASIC_STARTED)
- EDIT `core/src/main/java/io/github/dp3510/core/terminal/TerminalModule.java` (marker fix: normal-session mark only when non-daemon)
- EDIT `core/src/main/java/io/github/dp3510/core/core/ModuleManager.java` (resetForTests stop hook)
- Tests: `core/src/test/java/io/github/dp3510/core/lifecycle/JvmLivenessSentinelModuleTest.java` + extend existing suites.

Requirements (from research/jvm-liveness.md §7 — READ IT FIRST):
- Single-flight `ensureSentinelEngaged()`; thread name `jvm-liveness-sentinel`; NON-daemon; interruptible loop (sleep ~30s, check isInterrupted + lifecycle state each iteration); exits on SHUTTING_DOWN/TERMINATED or interrupt; NEVER initiates exit.
- Gate: parse `MAIN_MODULE_FAILSAFE_MODE`/`MAIN_MODULE_NEVER_TERMINATE_MODE` via `LxEnvironmentInt.parseBoolean(name,false)` null-safe; install in CoreStarterModule after BASIC_STARTED; flags off → no thread, no log noise (or one INFO line — match style).
- NEVER_TERMINATE or FAILSAFE set → permanent pin (option A semantics — both pin; difference stays in existing suppression logic, do NOT change ShutdownControllerModule suppression semantics for FAILSAFE).
- NEVER_TERMINATE workability (NEW): when MAIN_MODULE_NEVER_TERMINATE_MODE=true, CoreStarterModule ALSO engages TerminalKeepAliveModule.ensureNonDaemonTerminalAlive() at bootstrap (same install point as sentinel) → non-daemon terminal session for app lifetime → terminal actually works after main()-return. Log engagement/failure loudly (WARNING on failure). FAILSAFE does NOT get proactive engagement.
- Explicit terminate bypass (NEW): add dedicated intentional-terminate entry on ShutdownControllerModule (e.g. `terminate()` → private bypass that skips suppression entirely regardless of flags); route TerminateCommand (`$ terminate`), `stop()` (LxStoppableInt) and any graceful-stop callers through it. `shutdown(status)` keeps flag verification for ALL statuses — semantics for status==0 callers that do NOT go through the new path must be evaluated: if any non-intentional caller uses shutdown(0), keep its behavior or route deliberately — document choice. Additive public method OK; no signature removals.
- NEVER_TERMINATE suppression must not depend on a FRESH keep-alive success at shutdown time (already engaged at bootstrap); ensureNonDaemonTerminalAlive is idempotent — keep the re-invoke as belt-and-braces but suppression decision for NEVER_TERMINATE should not be vetoed solely because keep-alive result fails when it was already engaged (evaluate: if keepAliveResult fails AND isKeepAliveTerminalEngaged() is true → still suppress).
- Marker fix: in `TerminalModule.start()`, set NORMAL_TERMINAL_SESSION_ESTABLISHED only when session will be non-daemon (`!daemonThread` field value at start time, or after ensureNonDaemon upgrade — verify exact condition; keep-alive-engaged check stays). Grep ALL consumers of the marker first (ShutdownControllerModule suppression + tests) — update tests that assumed daemon-start marks session.
- `ModuleManager.resetForTests()`: interrupt sentinel + join(timeout) + clear engaged flag; add `JvmLivenessSentinelModule.resetForTests()` static if pattern fits.
- Sentinel must be invisible to shutdown: shutdown(0) → System.exit kills it; document in javadoc.
- Tests: flag on→thread alive&non-daemon; flag off→no thread; both flags; unparsable→off; resetForTests stops it; marker: daemon start does NOT set normal-session, non-daemon start does; suppression window stays open after daemon start (integration with ShutdownSuppressionModeTest harness).

## S3 — integration/verification tests

- Extend `ShutdownSuppressionModeTest` / `CoreBootstrapFailsafeModeTest` / `TerminalKeepAliveModuleTest` for new semantics.
- Scenario test (hermetic): simulate L2-style path — CoreStarterModule with flags on, no HTTP traffic, main-equivalent returns → assert sentinel thread still alive (proves pin without depending on JDK HttpClient accident). Use fake ShutdownHandler; do NOT actually exit JVM.
- Ensure NO test leaves a non-daemon thread (surefire would hang) — every engagement test must resetForTests/stop in @AfterEach.

## S4 — docs

- Env-var reference pages for `MAIN_MODULE_FAILSAFE_MODE` + `MAIN_MODULE_NEVER_TERMINATE_MODE`: document sentinel semantics (flag on → JVM pinned for app lifetime regardless of layer outcomes; only shutdown(0)/terminate exits).
- Trust-all docs: state it now genuinely bypasses chain AND hostname verification (SEC-001 double opt-in unchanged); warn DEFAULT/CUSTOM unaffected.
- CHANGELOG entry; guarantees-registry if it tracks this.
- Keep `**Last verified:**` footers accurate; run `bash tools/docs/check-docs.sh` if present in core repo (check tools/docs exists — core may share the gate; if absent skip).

## S5 — verify gate

- `mvn -B -ntp -f core/pom.xml clean verify` → BUILD SUCCESS, all tests green.
- BC check: japicmp/revapi if configured; else manual: `git diff` public API surface (no signature changes).
- Scope audit: only core/pom.xml + core/src/{main,test} + plan/ touched.
- Env-config consistency audit (universal rule): TRUST_EVERY_ONE_* vars still parsed same; new okhttp dep doesn't add env vars; docs match code.

## S6 — publish

- Split commits on `dev`: (1) trust-all impl+dep, (2) sentinel+marker, (3) tests, (4) docs+plan artifacts — order: impl before tests before docs.
- Commit style: short capitalized sentence ending with period + Devin trailer.
- Push `dev`; open PR dev→main ONLY on explicit user request; merge only after green CI on dev AND explicit user request.
