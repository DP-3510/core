# S3 review — integration/verification tests

- Step: S3 (`core-survivable-liveness`), stage: implementation review (round 1)
- Date: 2026-12-19
- Reviewer: independent reviewer subagent
- Verdict: **APPROVED**

## Evidence inspected

Read in full:

- `core/src/test/java/io/github/dp3510/core/lifecycle/JvmLivenessSentinelModuleTest.java` (796 lines, 18 `@Test`, 10 `@Tag("integration")`)
- `git diff` of `core/src/test/java/io/github/dp3510/core/builders/clients/HttpClientBuildersTest.java` (+55, one new test)
- `git status` / `git diff --stat HEAD` on `dev` — full working-tree audit
- `core/src/main/java/io/github/dp3510/core/builders/env/modules/MainModuleBuilder.java` (full, 83 lines) — deviation verification
- `plan/core-survivable-liveness/sections/steps.md` S3, `impl-notes/s3.md`, `reviews/s1-review.md`, `reviews/s2-review.md`

Commands run by reviewer (evidence produced by me, not reused):

- `mvn -B -ntp -f core/pom.xml test -Dtest='JvmLivenessSentinelModuleTest,HttpClientBuildersTest'` → **Tests run: 18, Failures: 0, Errors: 0 — BUILD SUCCESS** (3.9 s; untagged set: 8 sentinel + 10 HttpClientBuilders; no surefire hang)
- `mvn -B -ntp -f core/pom.xml test -Pintegration-tests -Dtest='JvmLivenessSentinelModuleTest'` → **Tests run: 18, Failures: 0, Errors: 0 — BUILD SUCCESS** (all 18 incl. tagged bootstrap scenarios; no hang)

## Acceptance criteria verification

### 1. Scope — S3 touched ONLY test files — PASS

`git status` shows the working tree contains exactly the S1/S2 paths plus the two S3 test files:

- `src/main` modified set is identical to what s1/s2 reviews approved: `core/pom.xml`, `TrustEveryOneHttpClientBuilder.java`, `CoreStarterModule.java`, `ModuleManager.java`, `ShutdownControllerModule.java`, `TerminalModule.java`, `TerminateCommand.java`, plus untracked `JvmLivenessSentinelModule.java` and `TrustEveryOneHttpClientImpl.java`. **Nothing new in `src/main` from S3.**
- `MainModuleBuilder.java` is unmodified (last commit `93dd9d0`, clean in `git status`) — confirms the documented deviation is pre-existing behavior, not an S2/S3 defect.
- S3 deltas: `JvmLivenessSentinelModuleTest.java` (untracked file, +4 tests vs the 14-test S2 state — file now has 18 `@Test`) and `HttpClientBuildersTest.java` (+55 lines, 1 test). `ShutdownSuppressionModeTest`/`TerminalKeepAliveModuleTest` diffs are the S2-reviewed +157/+7 — no new S3 edits there (impl-notes coverage audit confirmed existing coverage was sufficient; verified plausible — the 4 claimed pre-existing tests exist at the cited locations).

### 2. The 5 new tests assert what they claim — PASS

1. **`testBootstrapWithUnparsableFailsafeFlagEngagesNoSentinel`** (Test:440–453, `@Tag("integration")`) — asserts `bootstrap(values)` with `MAIN_MODULE_FAILSAFE_MODE=not-a-boolean` returns `!getSuccess()`, `isSentinelEngaged()` false, zero `jvm-liveness-sentinel` threads, no keep-alive, no terminal. Matches the deviation claim exactly (see §3).
2. **`testSentinelSurvivesBootstrapCallerThreadReturn`** (Test:507–538, tagged) — runs `bootstrap()` on a dedicated `Thread`, `join(60000)`, asserts caller dead, result success, sentinel alive and NON-daemon, exactly 1 thread. Hermetic (piped-free FAILSAFE path, `MAIN_MODULE_CORE_AUTO_START=false` returns after BASIC_STARTED), no HTTP, no shutdown invoked so no fake handler needed — claim accurate. Proves the pin does not depend on the caller thread.
3. **`testNeverTerminateEndToEndSuppressesFailureShutdownThenTerminateBypasses`** (Test:548–615, tagged) — piped `System.in` + `MAIN_MODULE_NEVER_TERMINATE_MODE=true` real bootstrap → asserts sentinel NON-daemon alive, `isKeepAliveTerminalEngaged()`, `terminal-thread` NON-daemon → `shutdown(1)` suppressed (WARNING, message names the flag, `events` empty, lifecycle stays `BASIC_STARTED`, terminal + sentinel still alive) → `terminate()` → handler receives status 0, `TERMINATED` marked, sentinel exits within 5 s. Full contract asserted; fake `RecordingShutdownHandler` prevents real exit. Matches claim.
4. **`testCleanupLeavesNoLivenessThreads`** (Test:622–663, untagged) — engages sentinel + `TerminalKeepAliveModule.ensureNonDaemonTerminalAlive()`, runs the exact `@AfterEach` sequence mid-test (`terminal.stopAndWait(5000)` + `ModuleManager.resetForTests()`), then asserts zero `jvm-liveness-sentinel` and zero `terminal-thread` threads via `Thread.getAllStackTraces()`, both dead, and all three engagement markers false. Surefire-hang guard made explicit. Sound.
5. **`testTrustEveryOneClientSendsThroughNetworkRequestSenderModule`** (`HttpClientBuildersTest.java`:96–138, untagged) — reuses the existing `trustEveryOneModule(...)` helper (line 218, pre-existing — good module reuse, no duplication), builds the real `TrustEveryOneHttpClientBuilder`, wraps in `NetworkRequestSenderModule(client, 1, 0)`, `trySend` of `ofString()` against a real `com.sun.net.httpserver.HttpServer` on 127.0.0.1 → asserts success, 200, body `"trust-all-sender-ok"`. Server stopped in `finally`. Plain-HTTP leg is correct — TLS transport is already covered by `TrustEveryOneHttpClientImplTest`; this test's purpose is the sender-module drop-in, which it proves.

### 3. Documented deviation — verified real — PASS (non-blocking note for S4)

`MainModuleBuilder.tryToBuild()` (MainModuleBuilder.java:41–46) parses `MAIN_MODULE_FAILSAFE_MODE` via `environment.parseBoolean(...)` alongside the other basic-module flags; any `!getSuccess()` → returns null → `build()` errors ("Failed to build the MAIN_MODULE module.") — all BEFORE `BASIC_STARTED` is reached, so the sentinel gate in `CoreStarterModule` never sees the flag. The claim in impl-notes/s3.md §1 is accurate (cited lines 41–46 match). `MAIN_MODULE_NEVER_TERMINATE_MODE` has no earlier parser, so its unparsable case does reach the gate's null-safe fallback (existing test at Test:417 confirms flag-off behavior).

**Assessment:** real asymmetry — unparsable FAILSAFE = hard bootstrap failure; unparsable NT = silently treated as off. It is pre-existing committed behavior (file untouched since `93dd9d0`), arguably correct strictness for a flag gating shutdown suppression, and outside S3's test-only scope. Worth the one-line S4 docs note the implementer flagged; **not a defect, not blocking.**

### 4. Thread-leak / tagging hygiene — PASS

- Every engagement path terminates in `@AfterEach` → `terminal.stopAndWait(5000)` + `resetForTests()` (sentinel interrupt+join) — Test:52–67. `@BeforeEach` also resets (Test:46–50).
- Tagged convention `@Tag("integration")` matches existing bootstrap tests in the same file; the two untagged additions (cleanup-leaves-no-liveness-threads, trust-all-through-sender) are localhost/sub-second and self-cleaning — consistent with the file's and `HttpClientBuildersTest`'s existing conventions.
- Both my surefire runs completed in ~4 s each with no hang — no leaked non-daemon threads.
- `testCleanupLeavesNoLivenessThreads` additionally proves post-cleanup thread absence deterministically rather than relying on JVM exit.

### 5. Style conformance — PASS

- Anonymous `Runnable`/`HttpHandler` classes throughout new test code — no lambdas/streams/`var`/`Optional` in the additions.
- Section comments (`// ENGAGEMENT`, `// MARKER`, `// BOOTSTRAP GATE`, `// SUPPORT`, etc.) and the class-level comment block match the file's existing structure; member ordering unchanged.
- `HttpClientBuildersTest` has no `// java`/`// mvn` import-section comments — pre-existing file layout; imports appended matching it (implementer-documented, acceptable).
- Enhanced-for in `findThreadByName`/`countThreadsByName` is the file's pre-existing S2 pattern; test code, not production.
- Test methods use JUnit assertions (correct — ProcessingResult discipline applies to production code, not tests).

## Findings

**Blocking:** none.

**Non-blocking observations:**

1. FAILSAFE/NT unparsable asymmetry (bootstrap failure vs flag-off) should get the promised one line in S4 env-var docs — pre-existing `MainModuleBuilder` strict parse, verified at `MainModuleBuilder.java:41–56`.
2. `testSentinelSurvivesBootstrapCallerThreadReturn` does not install a fake shutdown handler — correct, since no shutdown is invoked; noted only to confirm the deviation from the S3 spec's "fake ShutdownHandler" suggestion is justified by the test's narrower claim (pin survival, not shutdown invisibility — that is covered by `testShutdownZeroRunsNormallyWithSentinelEngaged`).
3. The trust-all sender test uses plain `http://` — intentional and sufficient for the sender-path claim; wrong-SAN TLS coverage remains in `TrustEveryOneHttpClientImplTest`.

## Re-review requirement

None — no changes requested. S4 can proceed; carry the two doc notes (unparsable asymmetry, KEEP_ALIVE_TERMINAL_ENGAGED latch semantics from s2-review) into the env-var reference pages.
