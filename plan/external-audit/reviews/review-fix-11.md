# Review — fix-11 (registry fixed-root integrity, D7 option a)

- Step: fix-11 — Harden `storeFixedRootModule` and close the `LxProgressControllerInt` typed/keyed desync
- Stage: implementation review
- Date: 2026-12-16
- Round 1 verdict: **CHANGES_REQUESTED** (retained below)
- Round 2 verdict: **APPROVED** (see "Round 2" section at end of file)

## Evidence inspected

- `plan/external-audit/sections/01-defect-fixes.md` fix-11 schema + acceptance (incl. required ModuleManager reroute coupling)
- `plan/external-audit/sections/02-decision-points.md` D7 (RESOLVED option a)
- `plan/external-audit/research/registry-lifecycle-shutdown.md` claim O + typed/keyed divergence
- `plan/external-audit/STATUS.md` (step table, deviation log, evidence log)
- Uncommitted diff: `core/src/main/java/io/github/dp3510/core/core/ModuleManagerModule.java`, `core/src/main/java/io/github/dp3510/core/core/ModuleManager.java`, `core/src/test/java/io/github/dp3510/core/core/ModuleManagerModuleTest.java`, `core/src/test/java/io/github/dp3510/core/ModuleManagerRuntimeTest.java`
- Repo-wide greps: `storeFixedRootModule`, `LxProgressControllerInt`, `setTerminal(null`, `setNetworkClient(null`, `setTerminalProgressController(null`, `removeModule(`/`replaceModule(` on fixed-root types
- Commands run by reviewer:
  - `mvn -B -ntp -f core/pom.xml test -Dtest='ModuleManagerModuleTest,ModuleManagerRuntimeTest'` → **Tests run: 17, Failures: 0, Errors: 0 — BUILD SUCCESS** (evidence produced by reviewer)
  - `mvn -B -ntp -f core/pom.xml test -Dtest='TerminalProgressModuleWiringTest,NetworkRequestFailureClassificationTest,LogsAuditCommandTest'` → **Tests run: 50, Failures: 2** — `TerminalProgressModuleWiringTest.testInitializerCreatesDefaultControllerExactlyOnce:25` and `testNullSetterClearsModuleForLaterInitialization:73` (evidence produced by reviewer)
  - `mvn -B -ntp -f core/pom.xml test -Dtest='PerformanceMonitorModuleTest,PerfStatsCommandTest,TerminalModuleTest'` → **Tests run: 34, Failures: 5** — `PerformanceMonitorModuleTest` ×3 (`testProcessingFailsWithWarningWhenNoTerminalIsInstalled:347`, `testMonitorWritesStatsEntryIntoTerminalSessionFile:541`, `testStaleMetricsLeaseIsReclaimedAfterMonitorDiesWithoutRelease:596`), `PerfStatsCommandTest.testProcessingFallsBackToOneShotSectionWithoutTerminal:144`, `TerminalModuleTest.testInitTerminalRegistersFixedRootEntry:424` (evidence produced by reviewer)

## Acceptance criteria check

1. **3-arg `storeFixedRootModule(Class,String,T)` validates fixed-root type+key; WARNING + no mutation on rejection; null module rejected not cleared** — PASS. `ModuleManagerModule.java:384-395`: null type/key early-return, `!isFixedRootType(type) || !isFixedRootKey(key)` → WARNING + return, `module == null` → WARNING "cannot be cleared" + return; both `put`s only after all guards. Covered by `testStoreFixedRootModuleRejectsNonFixedRootArgs` (3 arg combos) and `testStoreFixedRootModuleRejectsNullClearing`.
2. **Keyed-only overload null rejection justified by D7** — PASS. `ModuleManagerModule.java:418-421` rejects null with WARNING; zero production callers repo-wide (grep: only the new tests call it); D7 mandates "no null-clearing of fixed roots". Consistent.
3. **`LxProgressControllerInt` in `isFixedRootType`** — PASS. `ModuleManagerModule.java:89`.
4. **Required reroute: typed+keyed written atomically; no remaining typed `storeModule` that silently no-ops** — PASS. `ModuleManager.java:469` (`setTerminalProgressController`) and `:482` (`initTerminalProgressController`) both call the 3-arg store. Verified every `storeModule(` call site in `ModuleManager.java` (lines 99-869): none passes a fixed-root type, so the silent no-op guard at `ModuleManagerModule.java:436` is not triggered anywhere. No other production callers of `storeFixedRootModule` exist outside `core/core/`.
5. **Regression tests cover all listed cases incl. `getTerminalProgressController()` after set** — PARTIAL. New tests cover bypass rejection (3 combos), null-clear rejection (3-arg + 2-arg), `replaceModule`/`removeModule` rejection on `LxProgressControllerInt` with keyed slot intact, and `ModuleManagerRuntimeTest.testSetTerminalProgressControllerWritesTypedAndKeyedEntries` asserts typed getter + keyed slot + `getTerminalProgressController()` after set. Bootstrap self-registration test still green. HOWEVER see finding F1 — pre-existing tests asserting the removed clear-semantics were not updated and now fail.
6. **Other callers that silently no-op or break** — **FAIL (blocking).** See F1.
7. **`setTerminal(null)`/`setNetworkClient(null)` no-op consistent with D7** — PASS for production intent (D7 = "no null-clearing of fixed roots", user-approved). The consequence was not fully propagated to the test suite — see F1.
8. **DP-3510 style** — PASS. WARNING + period-terminated messages, no signature changes, `//` comments, generics preserve compile-time type pairing.
9. **Required test command green** — PASS for the two named classes (17/0/0), but see F1: the wider suite is red, so the step cannot be accepted.

## Findings

### F1 — BLOCKING: fix-11 breaks at least 7 pre-existing tests that relied on fixed-root clearing

The approved D7 semantics remove the *only* public way to clear a fixed root (null module is now rejected in both `storeFixedRootModule` overloads; `removeModule`/`replaceModule`/`storeModule` already rejected fixed-root types/keys). Existing tests across the repo use exactly those now-dead paths, and the diff does not update them:

- `core/src/test/java/io/github/dp3510/core/TerminalProgressModuleWiringTest.java`
  - `:24-25` `setTerminalProgressController(null)` + `assertNull(getTerminalProgressController())` — fails whenever a controller is already installed; observed failing with a leaked `RecordingProgressController` (see below).
  - `:52` same clear-then-init pattern in `testProgressControllerIsRegisteredAsFixedRoot`.
  - `:69-77` `testNullSetterClearsModuleForLaterInitialization` asserts the removed contract verbatim — deterministic failure (`expected: <null> but was: <TerminalProgressControllerModule>`).
- `core/src/test/java/io/github/dp3510/core/terminal/TerminalModuleTest.java:423-424` — `setTerminal(null)` then `assertNull(fetchTerminal())` + `assertFalse(existAdditionalModules(TERMINAL_KEY))`; deterministic failure when a terminal is installed (`expected: <null> but was: <TerminalModule>`). Its `finally { setTerminal(originalTerminal) }` at `:441` also no-ops when `originalTerminal == null`, leaking the `initTerminal()`-created `TerminalModule` into subsequent tests — cascading pollution.
- `core/src/test/java/io/github/dp3510/core/tools/performance/PerformanceMonitorModuleTest.java:342` — `testProcessingFailsWithWarningWhenNoTerminalIsInstalled` relies on `setTerminal(null)`; fails (`expected: <false> but was: <true>`). `:541` and `:596` also fail in the same run (terminal-session-file / stale-lease paths — consistent with a leaked/installed terminal changing monitor behavior).
- `core/src/test/java/io/github/dp3510/core/terminal/available_commands/status/PerfStatsCommandTest.java:132` — `testProcessingFallsBackToOneShotSectionWithoutTerminal` relies on `setTerminal(null)`; fails (`expected: <true> but was: <false>`).
- `core/src/test/java/io/github/dp3510/core/tools/network/NetworkRequestFailureClassificationTest.java:64` and `core/src/test/java/io/github/dp3510/core/terminal/available_commands/status/LogsAuditCommandTest.java:49` — `@AfterEach` restore paths call `ModuleManager.removeModule(LxProgressControllerInt.class)` when the captured original was null; now rejected → fake/stub controllers (`RecordingProgressController`, `FakeProgressControllerInt`) leak into later tests in the same JVM. Observed concretely: the leaked `NetworkRequestFailureClassificationTest$RecordingProgressController` surfaced inside `TerminalProgressModuleWiringTest`.

Reviewer-produced evidence: the three `mvn test` runs above. These tests are outside the step's declared `touches`, so the implementer must either expand touches (record a deviation) or route the repair through the orchestrator — but the suite must be green; `fix-13`'s `clean verify` gate will fail otherwise. Note there is now **no public API** to uninstall a fixed-root module; tests needing "absent terminal/controller" state need a different approach (restructure the test, accept installed state, or a clearly-marked test seam) — implementer decision, flagged for orchestrator awareness since it slightly widens the approved blast radius into test infrastructure.

### Non-blocking observations

- N1: `setTerminalProgressController`, `setNetworkClient`, `setTerminal` still log unconditional `ProcessingResult.success(... "was set.")` even when the underlying store rejected a null module — mildly misleading logs; acceptable, worth a docs note in fix-12.
- N2: the 3-arg `storeFixedRootModule` does not verify `module instanceof type` (compile-time generics mitigate for typed callers; a raw/cast caller could desync typed vs keyed entries). Consistent with D7's accident-not-adversary scope.
- N3: the keyed-only 2-arg overload still permits overwriting any fixed-root keyed slot with an arbitrary-typed module and still cannot write the typed slot — pre-existing asymmetry, unchanged by this step.
- N4: new tests obtain the concrete registry via `(ModuleManagerModule) ModuleManager.getModuleRegistry()` cast rather than `getModule(ModuleManagerModule.class)` — equivalent bypass surface, fine.
- N5: `storeFixedRootModule(Class,String,T)` permits `MODULE_REGISTRY_KEY` as the key (the 2-arg overload rejects it) — pre-existing, only reachable with `ModuleManagerModule.class` type; noted for completeness.

## Required changes

1. Repair all test-suite usages of the removed fixed-root clear paths so the affected classes pass: `TerminalProgressModuleWiringTest`, `TerminalModuleTest`, `PerformanceMonitorModuleTest`, `PerfStatsCommandTest`, `NetworkRequestFailureClassificationTest`, `LogsAuditCommandTest` (and re-grep for any others, e.g. `setTerminal(null)` at `PerformanceMonitorModuleTest.java:342`, `PerfStatsCommandTest.java:132`, `TerminalModuleTest.java:423`). Update tests asserting the old null-clear contract to the D7 semantics or restructure them; fix `@AfterEach` restores that relied on `removeModule(LxProgressControllerInt.class)`.
2. Re-run at minimum `mvn -B -ntp -f core/pom.xml test -Dtest='ModuleManagerModuleTest,ModuleManagerRuntimeTest,TerminalProgressModuleWiringTest,TerminalModuleTest,PerformanceMonitorModuleTest,PerfStatsCommandTest,NetworkRequestFailureClassificationTest,LogsAuditCommandTest'` and record evidence; `clean verify` remains the fix-13 gate.

## Another review pass required?

Yes — re-review after the test repairs (round 2), focused on F1 resolution and absence of new collateral.

---

# Round 2 — 2026-12-16 — Verdict: APPROVED

Scope: verify F1 resolution (test collateral from removed fixed-root clear path), seam soundness, absence of remaining clear-path reliance, production diff unchanged since r1, style conformance.

## Evidence inspected (round 2, produced by reviewer)

- `core/src/test/java/io/github/dp3510/core/TestSupport.java:148-173` — new `uninstallFixedRootModule(Class,String)` seam.
- `git diff` of all touched test files + `ModuleManager.java` / `ModuleManagerModule.java` (production).
- Repo-wide greps: `setTerminal(null)`, `setNetworkClient(null)`, `setTerminalProgressController(null)`, `removeModule(Lx`, `storeFixedRootModule.*null`, `removeAdditionalModule`/`replaceAdditionalModule`/`addAdditionalModule` on fixed-root keys, typed `storeModule`/`replaceModule` on fixed-root types — in `core/src/test` and `core/src/main`.
- Commands run by reviewer:
  - `mvn -B -ntp -f core/pom.xml test -Dtest='TerminalProgressModuleWiringTest,NetworkRequestFailureClassificationTest,LogsAuditCommandTest,PerformanceMonitorModuleTest,PerfStatsCommandTest,TerminalModuleTest'` → **Tests run: 84, Failures: 0, Errors: 0 — BUILD SUCCESS**
  - `mvn -B -ntp -f core/pom.xml test -Dtest='ModuleManagerModuleTest,ModuleManagerRuntimeTest,ExecutionEngineIntegrationTest,CoreStarterModuleProgressTest,RebuildToolsCommandTest,TerminalProgressRendererResolverLifecycleTest'` → **Tests run: 31, Failures: 0, Errors: 0 — BUILD SUCCESS**

## Findings

### F1 — RESOLVED

1. **Seam is test-only and cannot affect production.** `TestSupport.java` lives under `core/src/test/java`; no production class references it. `uninstallFixedRootModule` reflectively removes BOTH registry entries — `TYPED_MODULES.remove(type)` and `ADDITIONAL_MODULES.remove(key)` (`TestSupport.java:162-168`) — matching exactly the pair the fixed-root stores write, so no typed/keyed residue survives. Production guards in `ModuleManagerModule` are untouched; no public clear path was reintroduced.
2. **Restores are clean.** Every repaired `@AfterEach`/finally branches on the captured original: non-null → public setter (rewrites both entries atomically via the 3-arg store); null → seam-uninstall returning the registry to the genuinely-absent state. Verified in `TerminalProgressModuleWiringTest:17-23`, `TerminalModuleTest:444-449`, `PerformanceMonitorModuleTest:75-79`, `PerfStatsCommandTest:78-82`, `NetworkRequestFailureClassificationTest:63-67`, `LogsAuditCommandTest:48-52`, `ExecutionEngineIntegrationTest:98-102`, `CoreStarterModuleProgressTest:86-90`, `RebuildToolsCommandTest:35-39`, `TerminalProgressRendererResolverLifecycleTest:27-31`. The r1-noted `finally { setTerminal(originalTerminal) }` no-op leak is fixed by the null branch.
3. **All previously-failing suites green** — reviewer-produced 84/0/0 above covering all six r1-flagged classes, plus 31/0/0 on the fix-11 regression pair and the four proactively-repaired classes.
4. **No remaining clear-path reliance.** Repo-wide grep finds zero `setTerminal(null)`/`setNetworkClient(null)` calls and zero `setTerminalProgressController(null)` outside `TerminalProgressModuleWiringTest:75`, which is the intentional D7 rejection assertion. All `removeModule(...)` calls in tests target non-fixed-root types (`LxSecretStoreInt`, `LxExecutionManagerInt`, `LxPerfMetricsInt`, etc.); the only fixed-root-type removals left are `assertFalse` rejection assertions (`ModuleManagerModuleTest:147-149`, `NetworkRequestSenderModuleTest:111-112`, `TerminalModuleTest:436-438`). The two `storeFixedRootModule(..., null)` calls at `ModuleManagerModuleTest:126,132` are rejection assertions. No `removeAdditionalModule`/`replaceAdditionalModule` on fixed-root keys outside `assertFalse` checks.
5. **Production diff unchanged since r1.** `ModuleManager.java` diff contains only the two approved reroute hunks (`:467-471`, `:480-483`); `ModuleManagerModule.java` diff contains only the r1-approved guards (`isFixedRootType` +`LxProgressControllerInt` at `:89`, 3-arg validation/null-rejection at `:387-395`, keyed-only null rejection at `:418-421`). `ShutdownControllerModule.java` in the tree belongs to concurrent fix-10 work, not fix-11.
6. **Rewritten test faithfully asserts the new contract.** `testNullSetterIsRejectedAndKeepsInstalledModule` (`TerminalProgressModuleWiringTest:71-83`) installs a controller, calls `setTerminalProgressController(null)`, and asserts the installed instance is retained in BOTH typed getter and keyed slot, plus `initTerminalProgressController` preserves it — exactly the D7 "no null-clearing" semantics.
7. **DP-3510 style.** Seam uses one-param-per-line signature, try/catch with `IllegalStateException` and period-terminated message — consistent with the existing reflective helpers in the same file (`markConsoleStreamsInstalled`, `installConsoleController`, etc.). Call-site branching style matches surrounding test code; comments explain the fix-11 rationale.

### Non-blocking observations

- N6: `uninstallFixedRootModule` trusts callers to pass a matched type/key pair; a mismatched pair would remove two unrelated entries. All current call sites pass correct pairs; acceptable for a test seam.
- N7 (carried from r1, unchanged): N1–N5 observations stand; none are regressions.

## Required changes

None.

## Another review pass required?

No — F1 resolved with reviewer-produced green evidence; step may proceed to the fix-13 `clean verify` gate.
