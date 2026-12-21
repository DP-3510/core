# mat-09 decomposition — P3 Reliability program (phase-gate plan)

Scope: `sections/04-maturity-program.md` Step mat-09 (EPIC). Goal per spec: fault-injection
harness (kill/throw at module boundaries), memory-pressure tests, network-failure matrix
(connect/timeout/TLS/DNS — complements the execution-management network-adapter work),
shutdown-under-load tests, bounded soak test. `depends_on: [mat-07, mat-08, fix-10]` — all
APPROVED. This document is the fresh planning pass required by the mat-09 acceptance gate;
it decomposes the EPIC into reviewable sub-steps and folds in the mat-08 deferred partials
flagged by reviewer-mat-08 for pickup at this gate.

## 0. Inputs verified at gate time

- **mat-08 deferred partials** (`research/feature-test-matrix.md` §partial, 18 rows):
  loader/adapters signature-only — MOD-LDR-01 `DataLoadControllerModule`,
  MOD-LDR-02 `NetworkSecretsEnvLoaderModule`, MOD-LDR-03 `VaultSecretsEnvLoaderModule`,
  MOD-TOOL-02 `VaultServerAdapterModule`; commands without dedicated tests —
  `StartCommand`, `StopCommand`, `TerminateCommand`, `InterruptCommand`, `ClearCommand`;
  registration/dispatch internals — MOD-SET-01 `CommandSetterModule`,
  MOD-DBG-02 `ConsoleLogSinkModule`. (Interface-marker partials IFC-* stay
  transitive-coverage per mat-07 verdict; builder partials all closed by mat-08.)
- **Network adapter state**: NET-01..04 all APPROVED. `tools/network/` has
  `NetworkRequestSenderModule implements LxNetworkClientInt`, `NetworkRequestStage` enum,
  `classifyFailure` taxonomy (§1.2 of `plan/execution-management/sections/03-network-adapter.md`),
  §1.3 stage/attempt/target messages, step-progress wiring, ki-04 retry knobs. NET-04
  verified the failure matrix with **stubbed `HttpClient` subclasses**
  (`NetworkRequestFailureClassificationTest`, 25 classification cases). mat-09's network leg
  must therefore be the *real-socket complement* (loopback), not a stub-matrix redo.
- **D4/OOM**: RESOLVED by ki-10 (APPROVED) — `RuntimeDegradedModeModule` first-OOM flag on
  `ModuleManager.OUT_OF_MEMORY_DETECTED`, exactly-one bounded `errorWithoutOutput(EXCEPTION)`
  report with preallocated `System.err` fallback, `emergencyReporter` test seam,
  `ProcessingResult.errorWithoutOutput(LogStatus, String, Throwable)` quiet overload, OOM
  catches at inventoried hot sites, shed guards on `emit*`/`record*`. ki-16 added scoped
  `catch (Throwable)` around `acquirePermit` + `permitHeld=false` fall-through. **Memory/OOM
  tests can now assert the designed degraded behavior deterministically via injected
  `OutOfMemoryError` — no real heap exhaustion needed.**
- **Memory capture seam already exists (no production change needed)**:
  `MemoryCaptureModule(MemoryMXBean, List<BufferPoolMXBean>, List<MemoryPoolMXBean>,
  MemoryAllocationProbeInt)` public ctor accepts fakes; `MemoryManagerModule` accepts an
  injected `MemoryCaptureModule`. `MemoryPressureMachineTest` already drives the state
  machine with injected `MemorySample`s — mat-09e targets the *module-level* path
  (capture → sample → pressure machine → cleanup gating → GC evaluation) end to end.
- **Test profiles (mat-06/D21, live in `core/pom.xml`)**: surefire `excludedGroups` =
  `slow,concurrency,integration` by default; opt-in profiles `slow-tests`,
  `concurrency-tests`, `integration-tests`, `all-tests` re-include one tier each.
  **No test in the tree carries a `@Tag` yet** — mat-09 introduces the first tags; every
  new slow/concurrency/integration test MUST be tagged or it silently joins the default run.
- **Determinism precedent**: mat-07/ki-10/ki-16 tests use CountDownLatch/Atomic*/stub-seam
  orchestration; bounded polls (`awaitCounter`) allowed, `Thread.sleep` only as post-condition
  drain, never as synchronization. Reflection-invoke of private methods has precedent
  (`forceFinalizeRun` in ki-02 tests). `ModuleManager.resetForTests()` (ki-05) restores
  post-seed state incl. builder/factory registries and `APP_VERSION`.
- **mat-11 precedent**: JMH lives in `src/jmh/java`, runs only under `-Pbenchmarks`.
  Soak follows the same opt-in philosophy via `@Tag("slow")`, NOT a new profile.
- **SERIES leak status**: `PerfMetricsRegistryModule.closeScope` now does
  `SERIES.remove(scopeKey, series)` (line ~467) — the unbounded-growth defect from
  `research/memory-gc-oom.md` §6.2 is fixed; soak assertions on bounded registry growth are
  legitimate on fixed paths. `MemoryScopeRegistry.SCOPES` still has no removal API but is
  dormant (no production `beginScope` callers) — do not assert on it.

## 1. Sub-steps

Six sub-steps, ids `mat-09a`..`mat-09f`. All are tests-only; **zero production-code changes
are planned**. Every seam used already exists (public/package-private ctor injection, ki-05
test reset, ki-10 `emergencyReporter`, existing `ModuleManager` typed/keyed store APIs).
If an implementer finds a needed seam missing, the fallback rule applies: additive,
package-private or test-scoped hook, separately reviewed — never a behavior change.

### Wave A — parallel-safe foundation (disjoint touches)

#### mat-09a — Fault-injection test support harness
- goal: a small reusable tests-only fault library under
  `core/src/test/java/io/github/dp3510/core/fault/` (new dir) so 09b/09e/09f share one
  implementation instead of per-file `FailingHttpClient` copies (currently duplicated across
  `NetworkRequestFailureClassificationTest`, `NetworkRequestSenderModuleTest`).
- contents (test-scope classes only):
  - `FaultPolicy` — fail-never / fail-once / fail-on-nth(N) / fail-always; separate
    `Exception` vs `Error` vs `RuntimeException` throwable factories (Error legs are
    required — ki-16 theme: `catch (Exception)`-only paths must be probed with `Error`).
  - `fault/http/` — extracted shared `HttpClient` stubs: `ScriptedHttpClient`
    (per-call throwable or canned `HttpResponse` queue), `HangingHttpClient` (never
    completes), `ResettingHttpClient`; refactor the two existing network test files to use
    them (mechanical move, assertions unchanged).
  - `fault/modules/` — recording/throwing fakes for the role interfaces used at module
    boundaries: `LxNetworkClientInt`, `LxProgressControllerInt`/`LxProgressSessionInt`,
    `LxMemoryManagementInt`, workload-finished listener fakes — installable via
    `ModuleManager` typed/keyed APIs with save/restore + `resetForTests()` hygiene.
  - `FaultInjectingTask`/`LatchTask` helpers if mat-07's private copies are extractable
    without churn (optional; do not refactor mat-07 files beyond import reuse).
- touches: `core/src/test/java/io/github/dp3510/core/fault/**` (new),
  `tools/network/NetworkRequest*Test.java` (stub extraction only).
- inputs: existing stub patterns in the two network test files; mat-07 latch helpers.
- acceptance: `mvn -B -ntp -f core/pom.xml clean verify` green; zero `@Tag` on harness
  classes (they are not tests); existing network tests pass unmodified semantically;
  harness compiles standalone (no dependency on 09b+ code).
- size: one focused test-infra step. backward-compat: none (test tree only).
- absorbs mat-08 partials: none (enabler only).

#### mat-09b — mat-08 deferred partials: loaders, adapters, secrets paths
- goal: close the four signature-only module partials with behavioral tests focused on
  negative/failure paths (the matrix's stated "prime targets").
- coverage targets:
  - MOD-LDR-01 `DataLoadControllerModule` — dedicated test: null/invalid args →
    `ProcessingResult.error`; missing seeded deps → named error (ki-03 semantics);
    happy-path load dispatch smoke.
  - MOD-LDR-02 `NetworkSecretsEnvLoaderModule` — env-parse failure legs (mirror
    `ModulesNegativePathsTest` style but at loader level): missing `NETWORK_*` vars,
    unparsable values, SSL-enabled-without-keystore; remote-fetch failure legs via
    scripted `HttpClient`/stubbed `LxNetworkClientInt` (connection refused, timeout,
    non-2xx → SECURITY per OQ-N4 preserved semantics); ki-01 fallback-flag matrix
    (custom/default on, trust-all off by default).
  - MOD-LDR-03 `VaultSecretsEnvLoaderModule` — same shape: env legs + Vault fetch
    failure legs + secret wipe-on-error (ki-13 `char[]` hygiene: assert no `JsonNode`
    retained after failed fetch where observable).
  - MOD-TOOL-02 `VaultServerAdapterModule` — fetch failure paths (DNS/connect/TLS/timeout
    via scripted client), non-2xx handling, token-header behavior incl. ki-13 path
    redaction (`/***` in sanitized targets), `useAndClear` wipe semantics.
- touches: `core/src/test/java/io/github/dp3510/core/{loaders,tools/adapters,secrets}/**`
  (new/extended test files), reuses `fault/` from 09a.
- inputs: mat-04 matrix rows MOD-LDR-01..03/MOD-TOOL-02; ki-01/ki-04/ki-13 behavior.
- acceptance: each of the 4 modules has ≥1 dedicated behavioral test file (or clearly
  named additions to an existing dedicated file) covering ≥1 failure path each;
  `feature-test-matrix.md` rows flipped partial→covered with test citations; totals
  recomputed; `mvn clean verify` green.
- size: one test wave (4 modules). backward-compat: none.
- absorbs: MOD-LDR-01, MOD-LDR-02, MOD-LDR-03, MOD-TOOL-02.
- depends_on: mat-09a (uses scripted-client fakes; may start with local stubs if 09a
  lands late — keep decoupled by coding against the role interfaces, not the harness
  internals).

#### mat-09c — mat-08 deferred partials: commands, setter, log sink
- goal: close the five command partials + MOD-SET-01 + MOD-DBG-02 with dedicated tests.
- coverage targets:
  - `StartCommand`/`StopCommand`/`TerminateCommand`/`ClearCommand` — dedicated tests:
    happy-path dispatch effect on the command controller/manager seams, wrong-state
    rejection, exception-in-processing → error result (not thread death), args ignored
    or validated per implementation.
  - `InterruptCommand` — already partially covered by
    `TerminalModuleTest.testInterruptCommandInterruptsActiveCommand`; add dedicated test
    for no-active-command / repeated-interrupt / interrupt-during-finalize legs.
  - MOD-SET-01 `CommandSetterModule` — dedicated test of registration wiring: each
    `$ kebab` command placed, `$ help` replaced, alias lines, null-terminal guard.
  - MOD-DBG-02 `ConsoleLogSinkModule` — dedicated test: print routing, severity/format
    passthrough, flush/close behavior, behavior when console unavailable (headless).
- touches: `core/src/test/java/io/github/dp3510/core/{terminal,setters,tools/debugging}/**`.
- inputs: mat-04 matrix rows (commands §5, MOD-SET-01, MOD-DBG-02);
  `TerminalModuleTest` existing coverage to complement, not duplicate.
- acceptance: 28/28 command rows covered or explicitly justified; MOD-SET-01/MOD-DBG-02
  rows → covered; matrix updated; `mvn clean verify` green.
- size: one test wave (7 items, mostly small). backward-compat: none.
- absorbs: Start/Stop/Terminate/Interrupt/Clear command partials, MOD-SET-01, MOD-DBG-02.
- depends_on: none on 09a (terminal commands don't need HTTP fakes); **parallel-safe
  with 09b** — disjoint test dirs.

### Wave B — reliability test waves (depend on harness where noted)

#### mat-09d — Module-boundary fault-injection tests (kill/throw)
- goal: the spec's headline item — kill/throw injected at module boundaries, asserting
  the engine's documented resilience (exactly-once notification, slot/counter restore,
  degraded-mode reporting, worker survival).
- legs (each a small deterministic test; reuse mat-07/ki-10/ki-16 precedents):
  1. **Listener faults**: workload-finished/task-finished listener that throws
     `Exception` and one that throws `Error` → run still finalizes, notification CAS
     exactly-once preserved for remaining listeners, error logged not propagated.
  2. **Progress-controller faults**: `LxProgressControllerInt` fake returning error and
     throwing → execution proceeds (progress is best-effort per CNF-01 convention),
     no slot leak.
  3. **Registry-mutation-during-shutdown**: `replaceModule`/`removeModule` racing
     `ShutdownControllerModule.shutdown` drain → document/assert current contract
     (B-REGISTRY-MUTATION-DURING-SHUTDOWN is D9-scoped design; test asserts no crash +
     defined outcome, flagged as characterization test).
  4. **Error-path probes** (the `Error`-not-`Exception` theme): inject
     `StackOverflowError`/`OutOfMemoryError` at permit-gate (ki-16 already has one —
     extend to scheduler/dispatch seams if gaps remain), secrets-fetch boundary, and
     body-reader boundary → assert worker/pool survives, slots consumed, OOM flag path
     fires where ki-10 wired it.
  5. **Bootstrap fault**: seeded-module getter throwing during `CoreStarter`
     late-bootstrap → partial-failure semantics already covered by mat-07's
     `testLateBootstrapFailure...`; add only if a distinct boundary (e.g. module
     `execute()` throwing `Error`) is uncovered.
- touches: `core/src/test/java/io/github/dp3510/core/{execution,lifecycle,modules,core}/**`
  + `fault/` reuse.
- inputs: mat-07 gap-closure doc (orchestration patterns + deferred verdicts),
  ki-10/ki-16 seams, B-* inventory for boundary list.
- acceptance: ≥1 kill/throw test per boundary class above (listener, progress, registry,
  Error-path); every race leg deterministic (latches/atomics, bounded polls); results
  that characterize *current* behavior are named `...Characterization...` and noted in
  STATUS for the hardening backlog; `mvn clean verify` green; race legs tagged
  `@Tag("concurrency")` only if they exceed default-run budget justification — prefer
  keeping them in the default run when < ~2 s each (mat-06 rule: tag only genuinely
  expensive tiers).
- size: one test wave, possibly split 09d1/09d2 at implementer discretion if > ~15 tests.
- backward-compat: none.
- absorbs: none directly (it is the spec's fault-injection deliverable; complements
  mat-08 partial closure).
- depends_on: mat-09a.

#### mat-09e — Memory-pressure and OOM-path tests
- goal: spec item "memory-pressure tests", bounded by the resolved D4 design (ki-10):
  assert degraded-mode behavior under *injected* pressure, never real heap exhaustion.
- legs:
  1. **Injected-MXBean pressure drive**: fake `MemoryMXBean`/`BufferPoolMXBean` readings
     (heap% ramping NORMAL→WARNING→CRITICAL with hysteresis) through
     `MemoryCaptureModule` → `MemoryManagerModule` tick → `MemoryPressureMachine` →
     `requestCleanup` gating → `GcControllerModule.evaluateGcRequest` verdicts. Assert
     transition points match `PerformanceTuningModule` thresholds, cleanup fires once per
     escalation, GC rate limits (cooldown/max-per-window) hold — this is the module-level
     complement to `MemoryPressureMachineTest`'s unit coverage. Invoke ticks via the same
     seam mat-07/ki tests use (direct method call or reflection precedent); NO sleeps —
     drive samples synchronously.
  2. **Deterministic OOM injection**: task/listener/sink throwing `OutOfMemoryError`
     through the ki-10-wired hot sites → assert `OUT_OF_MEMORY_DETECTED` flag set once,
     exactly-one bounded degraded report (recording `emergencyReporter` seam), shed guards
     skip `emit*`/`record*` allocations, worker survives, slot counters restored in
     `finally`, terminal loop survives command `Error` (ki-10 wired `TerminalModule`).
     Reuse ki-10's `RuntimeDegradedModeModuleTest` fakes; extend to integration-level
     (execution engine end-to-end with an OOM-throwing task).
  3. **Registry-growth bound under churn** (bounded, fast): N task-run scope keys through
     `PerfMetricsRegistryModule` open/close → assert `SERIES` returns to baseline
     (regression guard for the fixed §6.2 leak); `MemoryScopeRegistry` asserted only for
     documented dormant behavior, not growth.
- touches: `core/src/test/java/io/github/dp3510/core/modules/perf/**`,
  `core/src/test/java/io/github/dp3510/core/execution/**` (OOM-integration leg),
  `fault/` reuse for OOM-throwing tasks.
- inputs: `research/memory-gc-oom.md` (full OOM inventory + catch-site table),
  ki-10 implementation (`RuntimeDegradedModeModule`, shed guards, quiet overload),
  ki-16 permit-gate pattern, D4 resolution record.
- acceptance: pressure-drive test asserts at least one full NORMAL→CRITICAL→NORMAL
  hysteresis cycle and one denied-GC-verdict leg; OOM legs assert flag+single-report+
  survival on ≥3 distinct hot sites not already covered 1:1 by
  `RuntimeDegradedModeModuleTest` (justify any overlap); churn test bounded (<5 s);
  `mvn clean verify` green; genuinely slow legs (if any) tagged `slow`/`integration`.
- size: one test wave (~10-15 tests). backward-compat: none.
- absorbs: none (D4 already resolved; this verifies it).
- depends_on: mat-09a (fault policies for OOM injection); independent of 09b/09c/09d —
  **parallel-safe** (disjoint dirs: modules/perf + execution vs loaders/terminal).

#### mat-09f — Network failure matrix: real-loopback complement + shutdown-under-load + bounded soak
- Split into three reviewable legs inside one step (implementer may land as 3 commits):
  - **9f-1 Network real-socket matrix** (`@Tag("integration")`): JDK built-in
    `com.sun.net.httpserver.HttpServer` bound to `127.0.0.1` ephemeral port — no new
    dependency, no external network. Legs: (a) connect-refused → closed loopback port →
    `[connect]` stage; (b) unresolvable host `*.invalid` → `[dns-resolve]`
    (deterministic — RFC 2606); (c) server accepts then never responds → client timeout →
    `[timeout]` (bounded by sender timeout arg, assert elapsed < bound — no sleep-sync);
    (d) server resets/closes mid-body → body-read stage via `HttpResponseBodyReaderModule`
    path; (e) TLS leg: OPTIONAL — only if a test keystore already exists in test resources;
    otherwise document that TLS stays covered at stub level (SSLException injection in
    `NetworkRequestFailureClassificationTest`) and mark the real-TLS leg deferred with
    rationale. Complements NET-04's stub matrix — asserts the *real* `java.net.http`
    stack produces the taxonomy stages end-to-end through `LxNetworkClientInt.send`.
  - **9f-2 Shutdown-under-load** (`@Tag("concurrency")` + `@Tag("integration")` if it
    boots a starter): N (e.g. 8-16) concurrent workloads with latch-gated tasks →
    `ShutdownControllerModule.shutdown` mid-flight → assert: drain runs first, stragglers
    force-finalized within drain budget, every workload+task notification fires exactly
    once (ki-02/ki-09 CAS), pool fully stopped (no surviving workers), repeated shutdown
    idempotent under load (ki-07), `OUT_OF_MEMORY_DETECTED` unaffected. Extends
    `ShutdownControllerModuleTest`/`ExecutionManagerModuleTest` load legs — check
    existing coverage first and add only the missing scale/concurrency variants.
  - **9f-3 Bounded soak** (`@Tag("slow")`): deterministic-iteration soak, NOT wall-clock:
    property-overridable iteration count (default modest, e.g. `-Dsoak.iterations=200`,
    `all-tests` profile runs it, default `verify` skips via tag). Each iteration:
    schedule→run→complete a small workload through `ExecutionManagerModule` (or the
    lightest real engine path), then assert invariants every K iterations and at end:
    `activeRuns`/registered workloads empty, listener exactly-once counters balanced,
    `PerfMetricsRegistryModule` series count returns to baseline (fixed-leak guard),
    no non-daemon thread growth (enumerate `Thread.getAllStackTraces()` delta),
    `ModuleManager` keyed/typed store sizes stable. Optionally a short bounded
    CoreStarter boot/shutdown cycle subset. NO real-time soak loop; iteration count is
    the bound. mat-11-style: opt-in via tag, never in default verify.
- touches: `core/src/test/java/io/github/dp3510/core/tools/network/**` (new
  `NetworkLoopbackFailureMatrixTest`), `core/src/test/java/io/github/dp3510/core/
  {lifecycle,execution}/**` (shutdown-load), new `.../SoakTest`-style file under
  `execution/` or `core/`; possibly `core/src/test/resources/` if TLS leg lands.
- inputs: NET-04 evidence (stub matrix — do not duplicate), execution-management §03
  taxonomy + `NetworkRequestStage`, ki-02/ki-07/ki-09/ki-10/ki-11/ki-16 shutdown+load
  semantics, mat-06 tag profiles, mat-11 opt-in precedent.
- acceptance: loopback legs green on `clean verify -P integration-tests` (and `all-tests`);
  each leg asserts the stage tag or documented outcome — no assertion on wall-clock
  timing beyond generous upper bounds; soak completes default 200 iterations in < ~120 s
  on dev hardware (record measured time in STATUS); soak asserts the five invariants;
  TLS leg either landed with keystore or explicitly deferred-with-rationale in STATUS;
  `mvn clean verify` (default, tags excluded) stays green and fast.
- size: largest sub-step — land as three separate reviewed commits (9f-1, 9f-2, 9f-3).
- backward-compat: none (tests only; `HttpServer` is JDK `jdk.httpserver` module —
  verify it's resolved in the test classpath; it is part of the JDK, no pom change
  expected, but confirm at implementer time).
- absorbs: none (network matrix complements, does not absorb, the NET-04 stub coverage).
- depends_on: mat-09a for scripted-client reuse in 9f-1 (loopback legs mostly bypass it —
  real `HttpClient` — so 9f-1 can start earlier if desired); 9f-2/9f-3 independent of 09a.

## 2. mat-08 partial absorption map

| mat-08 partial | Absorbed by |
| --- | --- |
| MOD-LDR-01 `DataLoadControllerModule` | mat-09b |
| MOD-LDR-02 `NetworkSecretsEnvLoaderModule` | mat-09b |
| MOD-LDR-03 `VaultSecretsEnvLoaderModule` | mat-09b |
| MOD-TOOL-02 `VaultServerAdapterModule` | mat-09b |
| `StartCommand` | mat-09c |
| `StopCommand` | mat-09c |
| `TerminateCommand` | mat-09c |
| `InterruptCommand` | mat-09c |
| `ClearCommand` | mat-09c |
| MOD-SET-01 `CommandSetterModule` | mat-09c |
| MOD-DBG-02 `ConsoleLogSinkModule` | mat-09c |

After 09b+09c land, expected matrix state: all 11 mat-08-deferred partials → covered;
remaining partials = the 7 IFC-* marker/composite rows (transitive coverage, accepted per
mat-07 verdict) → mat-09 closes the last actionable test gaps; mat-10+ unaffected.

## 3. Constraints (apply to every sub-step)

- **Tests-only preferred.** No production edits planned anywhere in mat-09a..f. If a seam
  is genuinely missing: additive + package-private/test-scoped where possible, separately
  reviewed commit, flagged in STATUS — never bundled into a test commit.
- **Tagging (mat-06/D21)**: any test exceeding ~a few seconds, any concurrency-stress leg,
  any loopback/network leg, and the soak MUST carry `@Tag("slow")`, `@Tag("concurrency")`,
  or `@Tag("integration")` per tier. Default `mvn clean verify` must stay fast and green;
  verify with `-Pall-tests` before closing the EPIC.
- **Determinism**: CountDownLatch/Atomic*/stub-seam orchestration; bounded polls for
  conditions; `Thread.sleep` only as post-condition drain, never as synchronization;
  iteration-count bounds for soak (no wall-clock loops); loopback-only networking (no
  external hosts — `*.invalid` for DNS failure is the single allowed "external" name and
  it must fail fast).
- **Java 21 + DP-3510 style**: ProcessingResult conventions, `for (int i...)` loops, no
  streams/lambdas/var/Optional in test code either (match existing test style),
  UPPER CASE section comments, Result-suffixed variables, English sentences with periods.
- **Matrix is a living artifact**: every partial→covered flip updates
  `feature-test-matrix.md` row + citations + recomputed totals (mat-07/mat-08 precedent).
- **STATUS.md evidence**: each sub-step logs implementer + reviewer entries; soak timing
  and TLS-leg disposition recorded.
- **Shared-worktree caution** (recurring in ki/mat evidence): sibling agents' `mvn clean`
  can wipe `core/target` mid-run — rerun rather than debug phantom compile errors.
- **No commits** by implementers; publication only via the pipeline's approved final
  stage (split commits by concern: harness / partial-closure b / partial-closure c /
  fault-injection / memory-pressure / network+shutdown / soak).

## 4. Recommended execution order

```
Wave A (parallel-safe, disjoint touches):
  mat-09a  fault-injection harness ............ foundation for 09d/09e
  mat-09b  loader/adapter/secrets partials .... needs 09a fakes (soft dep)
  mat-09c  command/setter/sink partials ........ independent — start immediately

Wave B (after 09a; 09b/09c may still be in flight — different dirs):
  mat-09d  module-boundary fault injection ..... needs 09a
  mat-09e  memory-pressure + OOM paths ......... needs 09a (OOM policies)
  mat-09f  network loopback + shutdown-load + soak  9f-1 soft-needs 09a; 9f-2/9f-3 independent
```

Suggested commit/step ordering for reviewability: 09c and 09a first (smallest, unblock
everything), then 09b, then 09d → 09e → 09f-1 → 9f-2 → 9f-3 (each 09f leg its own
review). 09d and 09e can run in parallel once 09a lands (execution+lifecycle vs
modules/perf dirs are disjoint; both touch `execution/` only lightly — 09d listener/
registry legs vs 09e OOM-integration leg; assign file-level ownership in implementer
briefs to avoid same-file edits).

EPIC exit criteria (for the mat-09 STATUS row): all six sub-steps APPROVED, matrix partial
count reduced to the accepted IFC-* transitive rows only, `mvn clean verify` green AND
`-Pall-tests` green (slow/concurrency/integration tiers executed at least once with
evidence), soak invariants recorded, any characterization tests cross-referenced into
`03-hardening-backlog.md` B-* items they evidence.
