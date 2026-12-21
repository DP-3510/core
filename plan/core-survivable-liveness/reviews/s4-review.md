# S4 review — documentation (env-var reference, lifecycle/bootstrap docs, trust-all docs, CHANGELOG, guarantees registry)

- Step: S4 (`core-survivable-liveness`), stage: documentation review (round 1)
- Date: 2026-12-19
- Reviewer: independent reviewer subagent
- Verdict: **APPROVED**

## Evidence inspected

Read in full:

- `docs/reference/configuration/variables/main/MAIN_MODULE_NEVER_TERMINATE_MODE.md` (rewritten)
- `docs/reference/configuration/variables/main/MAIN_MODULE_FAILSAFE_MODE.md` (rewritten)
- `docs/core/bootstrap/JvmLivenessSentinelModule.md` (new page)
- `docs/core/http-clients.md`, `docs/core/network/HttpClients.md`
- `docs/testing/guarantees-registry.md` (rows at lines 77–79)
- `CHANGELOG.md` diff (+39 Added / +14 Fixed under `[2.0.0-beta-01] - Unreleased`)
- Full `git diff HEAD` of all remaining touched doc pages: `docs/core/bootstrap-and-lifecycle.md`, `bootstrap/{CoreBootstrapModule,CoreStarterModule,README,ShutdownControllerModule,TerminalKeepAliveModule}.md`, `operations/known-issues.md`, `reference/configuration/variables/clients/{BUILD_TRUST_EVERY_ONE_HTTP_CLIENT,TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED,TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE,TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION}.md`
- `impl-notes/s4.md`, `sections/steps.md` S4, `reviews/s2-review.md`, `reviews/s3-review.md`

Spot-verified source (claims checked against actual code, not impl-notes):

- `core/src/main/java/io/github/dp3510/core/core/CoreStarterModule.java` — sentinel install after `BASIC_STARTED` (line 146), before `CORE_AUTO_START` early return (line 195), both flags via null-safe `isJvmLivenessFlagEnabled` (lines 160–164, 335–350); NT-only keep-alive with WARNING-on-failure (lines 177–182).
- `core/src/main/java/io/github/dp3510/core/lifecycle/JvmLivenessSentinelModule.java` — thread name `jvm-liveness-sentinel` (line 29), non-daemon (line 76), ~30 s interruptible loop (lines 30, 146–158), exits on interrupt/`SHUTTING_DOWN`/`TERMINATED` (lines 148, 160–176), never initiates exit (no handler/System.exit reference), engagement-latch `isSentinelEngaged()` (lines 52–54), `resetForTests()` interrupt+bounded-join (lines 93–126).
- `core/src/main/java/io/github/dp3510/core/lifecycle/ShutdownControllerModule.java` — `terminate()` additive bypass → `runShutdown(0, true)` (lines 87–90), `shutdown(int)` delegates with `false` (line 95), `status == 0 || intentionalTerminate` claim (line 119), `stop()` routes through `terminate()` (line 74), suppression evaluation outside lock (lines 137–159), `keepAliveAlreadyEngaged` snapshot BEFORE re-invoke with veto only when `neverTerminateMode && keepAliveAlreadyEngaged` fails (lines 240–248), NT evaluated first/subsumes FAILSAFE (lines 204–221), FAILSAFE still requires fresh keep-alive success.
- `core/src/main/java/io/github/dp3510/core/builders/env/modules/MainModuleBuilder.java` — strict `MAIN_MODULE_FAILSAFE_MODE` parse at lines 41–46 (`failsafeModeResult.getSuccess()` gate → `tryToBuild()` returns null → bootstrap failure); `MAIN_MODULE_NEVER_TERMINATE_MODE` has no earlier parser → asymmetry claim accurate.
- `core/src/main/java/io/github/dp3510/core/tools/network/TrustEveryOneHttpClientImpl.java` — trust-all `X509TrustManager` + always-true `HostnameVerifier` (lines 136–152), OkHttp `ConnectionSpec` TLS pin (lines 136–138), buffered body before BodyHandler (lines 462–464), `Redirect.NEVER` (lines 186–188), CookieManager unwired (lines 98, 115), push handler ignored (lines 290–298), daemon async executor (lines 116–125).
- `docs/2.0.0/**` — `git diff HEAD -- docs/2.0.0` is empty; frozen tree untouched.

Commands run by reviewer (evidence produced by me):

- `git status --short` + `git diff --stat HEAD` — full working-tree audit.
- `bash tools/docs/check-docs.sh` → **docs checks: OK** (markdownlint 0 issues / 577 files; check-links OK; check-mermaid OK 22 blocks; check-freshness OK, 0 warnings).
- Footer sweep: all 17 touched doc pages carry `**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-19` (verified individually via grep; previously stale footers bumped from 2026-12-16/18).

## Acceptance criteria verification (steps.md S4)

1. **Env-var reference for both flags documents sentinel semantics** — PASS. Both pages describe the post-`BASIC_STARTED` sentinel engagement, single non-daemon thread, never-initiates-exit, exit on interrupt/SHUTTING_DOWN/TERMINATED, and "only `shutdown(0)`/`terminate()`/`System.exit`/`Runtime.halt` end it." Verified against `CoreStarterModule.java:146–182` and `JvmLivenessSentinelModule.java`.
2. **Trust-all docs state genuine chain + hostname bypass, SEC-001 unchanged, DEFAULT/CUSTOM unaffected** — PASS. `http-clients.md`, `HttpClients.md`, `known-issues.md`, and all four `TRUST_EVERY_ONE_HTTP_CLIENT_*` var pages name `TrustEveryOneHttpClientImpl`, describe the always-true `HostnameVerifier`, preserve the SEC-001 double-opt-in description, and list adapter limitations matching the class comment (`TrustEveryOneHttpClientImpl.java:72–87`).
3. **CHANGELOG entry** — PASS. Added entry covers sentinel/NT keep-alive/`terminate()`/marker fix; Fixed entry covers the OkHttp adapter, unchanged SEC-001/logging/TLS pin, and `okhttp-jvm:5.5.1` dep — all verified accurate against code.
4. **guarantees-registry rows** — PASS. Shutdown-suppression row (line 77) and new sentinel row (line 78) accurately describe suppression semantics, latch-vs-liveness nuance, FAILSAFE fresh-success requirement, and proving test classes that exist (`JvmLivenessSentinelModuleTest`, `ShutdownSuppressionModeTest`, `CoreBootstrapFailsafeModeTest`).
5. **`Last verified` footers accurate** — PASS. All touched pages carry 2026-12-19.
6. **`check-docs.sh` green** — PASS (ran it myself).
7. **Frozen `docs/2.0.0/` untouched** — PASS (empty diff).
8. **Docs/CHANGELOG/impl-notes only — no production/test code modified by S4** — PASS. `git status`/`git diff --stat` show the `src/main` modified set is exactly the S1/S2-approved files (`core/pom.xml`, `TrustEveryOneHttpClientBuilder.java`, `CoreStarterModule.java`, `ModuleManager.java`, `ShutdownControllerModule.java`, `TerminalModule.java`, `TerminateCommand.java`) plus untracked `JvmLivenessSentinelModule.java`/`TrustEveryOneHttpClientImpl.java`; test files are the S2/S3 set (`JvmLivenessSentinelModuleTest.java`, `TrustEveryOneHttpClientImplTest.java`, `HttpClientBuildersTest.java`, `ShutdownSuppressionModeTest.java`, `TerminalKeepAliveModuleTest.java`). Nothing new in `src/` beyond what s1–s3 reviews approved.

## Findings

**Blocking:** none.

**Non-blocking observations:**

1. Doc claim "`$ g-stop`" listed as an exit path unaffected by the sentinel (`JvmLivenessSentinelModule.md:13`, `MAIN_MODULE_NEVER_TERMINATE_MODE.md:38`) — consistent with the command registry; not independently re-verified but low-risk (it is a pre-existing terminal command).
2. `TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS.md` deliberately left unchanged — claim remains accurate (connect timeout applies via OkHttp `connectTimeout`, `TrustEveryOneHttpClientImpl.java:165–166`). Reasonable scope decision.
3. The FAILSAFE strict-parse asymmetry (unparsable FAILSAFE = bootstrap failure vs unparsable NT = silently off) is now documented on both env-var pages and `bootstrap-and-lifecycle.md` — the s3-review doc note is fully discharged.
4. The `KEEP_ALIVE_TERMINAL_ENGAGED` engagement-latch-not-liveness semantics requested by s2-review are documented on all relevant pages — discharged.

## Re-review requirement

None — no changes requested. S4 is ready for the S5 verify gate.
