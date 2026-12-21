# Review — mat-09e (memory-pressure + OOM-path tests)

**Verdict: APPROVED**

Reviewer: independent subagent review, 2026-12-16/17. Repo `DP-3510/core`, branch `dev`.
Spec: `plan/external-audit/research/mat-09-decomposition.md` §mat-09e; inventory `research/memory-gc-oom.md`.

## Files reviewed

- NEW `core/src/test/java/io/github/dp3510/core/modules/perf/MemoryManagerPressureDriveTest.java` (3 tests)
- NEW `core/src/test/java/io/github/dp3510/core/tools/debugging/RuntimeDegradedModeIntegrationTest.java` (4 tests)
- NEW `core/src/test/java/io/github/dp3510/core/modules/perf/PerfMetricsSeriesChurnTest.java` (1 test)
- `plan/external-audit/research/feature-test-matrix.md` (15 citation rows)
- Sibling edit: `core/src/test/java/io/github/dp3510/core/execution/ExecutionManagerFaultInjectionTest.java` (mat-09d file, +1 import)

## 1. Non-vacuity — PASS

**MemoryManagerPressureDriveTest** asserts real state transitions, not just "no exception":
- Full hysteresis cycle verified against `MemoryPressureMachine` constants (`PRESSURE_HYSTERESIS_PERCENT = 5.0`, warning 75 / critical 90, `PerformanceTuningModule` defaults): 500→7499 NORMAL, 7500 WARNING, 7200 held-WARNING (release floor 70), 9500 CRITICAL + sweep=1 + verdict=1 allowed with `CleanupPoint.PRESSURE` + `isAutomatic`, 8700 held-CRITICAL (floor 85, no re-fire — `sampleTick` early-returns when `nextState == previousState`, MemoryManagerModule.java:425-430), 8000 WARNING, 6000 NORMAL, second 9500 CRITICAL → sweep=2, verdict=2 **denied by the real `GcControllerModule` 60 s cooldown** (`PERF_GC_REQUEST_COOLDOWN_MS=60000`, deny reason contains "cooldown"). `RecordingGcMonitoring` delegates to a real `GcControllerModule` — rate limits are exercised, not stubbed.
- Denied-verdict leg: sweep still runs, denial surfaced in `requestCleanup` result message.
- Unavailable-heap leg: null `getHeapMemoryUsage()` → `captureSample` error → no sample, machine unevaluated; later good reading drives normally. Matches `MemoryCaptureModule.captureSample` null-check (MemoryCaptureModule.java:~80).
- Sweep precondition is real: `requestCleanup(PRESSURE, null)` is a global sweep releasing only expired/closed-owner entries, so tests correctly use beginScope/endScope-closed scopes (implementer-documented fix, verified against §1.5 semantics).
- Drive mechanism is deterministic: private `ACTIVE` flag + `sampleTick` reflection, sampler scheduler never started — zero sleeps, consistent with mat-07/ki precedent.

**RuntimeDegradedModeIntegrationTest** proves the ki-10 invariants:
- `testPermitGateOutOfMemoryStillRunsTaskAndWorkerSurvives`: OOM thrown at the `acquirePermit` gate catch (ExecutionWorkerPoolModule.java:433-439 — distinct hot site from the `task.run()` catch at :451), task still runs, worker accepts follow-up work, flag set, exactly 1 report.
- `testOutOfMemoryAcrossHotSitesProducesSingleBoundedReport`: 2 task-run OOMs via `TaskRunExecutionSupport.runTaskRunAndNotify` + 1 gate OOM → `reportCount == 1`. Asserts slot counter released exactly once (`remainingTaskRuns == 0`), `TaskRunOutcome.FAILED`, exactly-once listener notifications. The flag check-and-set in `RuntimeDegradedModeModule.reportOutOfMemory` (:56-66) is genuinely global — verified.
- `testDegradedModeShedsProgressSessionsOnManagerPath`: real `ExecutionManagerModule.runWorkloadSync` with degraded flag → zero sessions via `RecordingProgressController`; flag cleared → sessions resume. Matches shed guards at ExecutionManagerModule.java:1458/1490.
- `testTerminalLoopSurvivesOutOfMemoryAndReportsOnce`: OOM injected through the `ModuleManager` file-logging seam inside the real `TerminalModule` input loop; loop survives and dispatches the next command; exactly 1 report.
- ≥3 distinct hot sites (task-run catch, permit-gate catch, terminal-loop catch) + manager shed-guard path — no 1:1 duplication with `RuntimeDegradedModeModuleTest` (unit seam) or `ExecutionOutOfMemoryHandlingTest` (task.run/adapter/pool-body). Minor weakness (non-blocking): in the cross-site test the flag is already set by the first two OOMs, so the `isOutOfMemoryDetected` assertion there is trivially true — but `reportCount == 1` is the meaningful global-bound assertion and the latch proves the gate path executed.

**PerfMetricsSeriesChurnTest**: 250 unique `workloadRunId/taskRunId` keys through the real `PerfMetricsFacade` → `PerfMetricsRegistryModule`; `seriesCount()` returns to exactly 2 (D18 evict-on-close, `SERIES.remove(key, series)` at PerfMetricsRegistryModule.java:467), closed keys non-queryable, double-close rejected, baseline scopes still open. Bounded, no sleeps.

## 2. Package-private seam justification — PASS

`RuntimeDegradedModeModule.emergencyReporter` is `static EmergencyReporterInt` with no access modifier (RuntimeDegradedModeModule.java:39) — genuinely package-private, commented "TEST SEAM ... production always uses the default". Placing the integration test in `tools.debugging` (same package as `RuntimeDegradedModeModuleTest`) is the minimal-coupling choice; no production visibility was widened.

## 3. Sibling-file edit — PASS (flagged for mat-09d reviewer)

`ExecutionManagerFaultInjectionTest.java:18` gained `import io.github.dp3510.core.execution.spi.CycleControllerInt;`, used at line 222 (`CycleControllerInt cycleController = new CycleControllerModule(...)`). `CycleControllerModule` needs no import (same package). The missing import was a hard compile error, not a masked logic defect — the one-line fix is correct and benign. mat-09d reviewer should be aware their file now carries this line.

## 4. Matrix edits — PASS

15 rows cite the new test classes (lines 60, 62, 71, 74, 126–128, 221, 223, 267, 274, 276–277, 279, 307 of `feature-test-matrix.md`), all appended to existing evidence lists with status `covered` unchanged; totals row still 229 = 220/7/2. Citation-only, no status flips needed — consistent with claim. (Note: `plan/` is gitignored, so no VCS diff available; verified by inspection.)

## 5. src/main untouched — PASS

All three deliverables are under `core/src/test/`. `RuntimeDegradedModeModule` emergencyReporter seam and all exercised APIs pre-date mat-09e (ki-10 commit `f8504a6`). Other `src/main` modifications in the shared tree (e.g. ur-08b disposition comments in PerfMetricsRegistryModule, ExecutionManagerModule/TerminalModule diffs) belong to sibling in-flight steps, not mat-09e.

## 6. Spot-run — PASS

```
mvn -B -ntp -f core/pom.xml test -Dtest='MemoryManagerPressureDriveTest,RuntimeDegradedModeIntegrationTest,PerfMetricsSeriesChurnTest'
→ Tests run: 8, Failures: 0, Errors: 0, Skipped: 0 — BUILD SUCCESS (~4.6 s)
```

Test-compile succeeded despite sibling mat-09d in-flight files (the added import unblocked it). Full-suite redness reported by implementer is attributable to mat-09d files, not these.

## Acceptance criteria check (spec §mat-09e)

- ≥1 full NORMAL→CRITICAL→NORMAL hysteresis cycle: YES (two escalations)
- Denied-GC-verdict leg: YES (both via real cooldown and via denying fake)
- OOM legs: flag + single bounded report + survival on ≥3 distinct hot sites: YES (4 sites incl. shed-guard path)
- Churn test bounded (<5 s): YES (~sub-second)
- No sleeps-as-sync, no new seams, no src/main changes: YES
- `mvn clean verify` green: deferred to mat-09 EPIC gate per implementer; targeted run green

## Notes for orchestrator / mat-09d reviewer

- Sibling file `ExecutionManagerFaultInjectionTest.java` carries the one-line `CycleControllerInt` import added by mat-09e — benign compile fix, verify mat-09d's own assertions separately.
- Full `mvn test` on the shared tree remains red from mat-09d in-flight files (VaultServerAdapterErrorPathTest, NetworkBodyReaderErrorPathTest, phantom NoClassDefFound) — outside mat-09e scope.
