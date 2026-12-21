# PERF-03 review — perf-module runtime assembly and registration

- Step: PERF-03 (stage: implementation, review round 1)
- Date: 2026-12-15
- Reviewer: reviewer-subagent
- Verdict: **APPROVED**

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/modules/perf/PerformanceConstraintsModule.java` (full read)
- `core/src/main/java/io/github/dp3510/core/modules/perf/PerfCoordinatorModule.java` (full read)
- `core/src/main/java/io/github/dp3510/core/modules/perf/package-info.java`
- `core/src/main/java/io/github/dp3510/core/interfaces/LxPerformanceConstraintsInt.java`, `LxPerfModuleInt.java`, `LxStartableInt.java`, `LxStoppableInt.java` (frozen contracts cross-checked)
- `core/src/main/java/io/github/dp3510/core/modules/PerformanceTuningModule.java` (field names/defaults cross-checked)
- `core/src/main/java/io/github/dp3510/core/core/ModuleManager.java` (getPerfModule/getPerformanceConstraints, typed registry add/replace/getModule/existModule)
- `core/src/main/java/io/github/dp3510/core/core/ModuleManagerModule.java` (registry impl exists)
- `core/src/main/java/io/github/dp3510/core/builders/ModuleBuilderControllerModule.java` (assemblePerfModuleWithResult + upsertTypedModule, lines 120–163)
- `core/src/main/java/io/github/dp3510/core/core/CoreStarterModule.java` (assembly call placement, lines 179–196; all advance() sites counted)
- `core/src/main/java/io/github/dp3510/core/core/CoreBootstrapProgressModule.java` (TOTAL_STEPS=14, FULL_BOOTSTRAP_SKIPPED_STEPS=7)
- `core/src/main/java/io/github/dp3510/core/lifecycle/ShutdownControllerModule.java` (stop order: performanceMonitor → perfModule → fileLoggingController → handler)
- `core/src/test/java/io/github/dp3510/core/modules/perf/PerfCoordinatorModuleTest.java` (9 tests, full read)
- `core/src/test/java/io/github/dp3510/core/CoreBootstrapProgressModuleTest.java`, `CoreStarterModuleProgressTest.java` (updated expectations)
- `plan/execution-management/sections/07-perf-module.md` §2/§4/§5 + PERF-03 block; `sections/08-memory-gc-adaptive.md` PERF-04+ step blocks
- `git status` / `git log`: HEAD 295d4cd, no commits by this step; all changes uncommitted (pre-existing staged renames belong to earlier FND/REN steps)

## Reviewer-produced verification

- `mvn -B -ntp -f core/pom.xml test -Dtest=PerfCoordinatorModuleTest` → exit 0; fresh surefire reports (2026-12-15 18:09):
  - `PerfCoordinatorModuleTest`: Tests run: 9, Failures: 0, Errors: 0, Skipped: 0
  - `CoreStarterModuleProgressTest`: 4/4 green; `CoreBootstrapProgressModuleTest`: 7/7 green
  - Whole test tree compiled cleanly (no sibling testCompile turbulence at review time)
- Implementer's full `clean verify` claim (BUILD SUCCESS, 741 tests) not independently re-run; targeted run + full test-compile is the cheap verification per assignment.

## Acceptance criteria check (sections/07 §6 PERF-03)

1. **Start order metrics → memory → gc → adaptive, stop reverse; disabled engines start no threads** — VERIFIED. `ENGINE_*` index constants fix the order; `STARTED_ENGINES` records only successfully started engines; `stop()` walks the list backwards (adaptive → gc → memory → metrics). Config gates in `isEngineEnabled`: metrics←`PERF_WORKLOAD_METRICS_ENABLED`, memory←always `true` (no flag exists — correct per §3), gc←`PERF_GC_MONITOR_ENABLED`, adaptive←`PERF_ADAPTIVE_ENABLED`; absent tuning config degrades to `DEFAULT_TUNING_MODULE` no-arg defaults. Test matrix covers all-off→memory-only, single-gate-off, and full order+reverse stop.
2. **`LxPerformanceConstraintsInt` resolvable via `ModuleManager.requireModule`, config values, unlimited (0) when tuning absent** — VERIFIED. Registered under the interface type via `upsertTypedModule`; test asserts `requireModule(LxPerformanceConstraintsInt.class)` returns 7/5/1/4 from env-built config. All four getters delegate to the correct `PerformanceTuningModule` fields; null config → 0 (contract's unconstrained sentinel, incl. `PERF_DEFAULT_WORKER_PRIORITY` 0 = inherit JVM default). Lazy `ModuleManager.getPerformanceTuningModule()` fallback in `fetchTuningModule()` keeps reads live when constructed before registration.
3. **`ShutdownController.shutdown` stops perf umbrella before file-logging** — VERIFIED. Order: `performanceMonitor.stop()` → `perfModule.stop()` → `fileLoggingController.stop()` → handler, matching §5/§09 ordering.
4. **`mvn clean verify` green** — targeted test run green (above); implementer reports full suite 741/0. Carried caveat: full-tree clean verify remains advisable before Stage-3 close (in-flight siblings).

## Wiring check

- `assemblePerfModuleWithResult` is idempotent: `upsertTypedModule` = existModule→replaceModule else addModule for both `LxPerformanceConstraintsInt` and `LxPerfModuleInt`; existing coordinator is `stop()`ed before replacement; new coordinator `start()`ed before return. Failure paths return `ProcessingResult.error`.
- `CoreStarterModule` invokes assembly after `initNetworkClient()` and before `STARTED`, with `bootstrapProgressModule.advance()` and FAILED-path `completeFailed()` — correct "after configs, before STARTED" placement per §5.
- Progress arithmetic verified independently: full path has 13 `advance()` calls + completion = 14 total steps; basic path 6 advances + `skipFullBootstrapUnits()` (7) + completion = 14. 13→14 and 6→7 are exactly consistent (old: 12+1=13, 6+6+1=13). Test expectations (`completed [7], skipped [7], total [14]`, percent sequences /14) match.
- `LxPerfModuleInt` accessors resolve engines live via `ModuleManager.getModule(<engine interface>)` — late PERF-04+ registrations and `replaceModule` swaps stay visible; `start()` is re-entrant via `STARTED_ENGINES.contains` dedup, so a second `start()` picks up late engines (tested).

## Findings

Blocking: none.

Non-blocking observations:

1. **PERF-04+ lifecycle contract discoverability.** Engine interfaces (`LxMemoryManagementInt`, `LxGcMonitoringInt`, `LxAdaptivePolicyInt`, `LxPerfMetricsInt`) do not extend `LxStartableInt`/`LxStoppableInt`; the coordinator dispatches via `instanceof` and skips non-conforming engines with WARNING. This is documented in the `PerfCoordinatorModule` class comment and STATUS implementer notes (judgment call c), but sections/08 PERF-04a/04b/05/06/07 step blocks do not state the requirement. Recommend the orchestrator carry "engines MUST implement LxStartableInt/LxStoppableInt" into the PERF-04+ step prompts so implementers don't ship undispatched engines.
2. **Asymmetric stop dispatch.** `stop()` silently `continue`s on engines lacking `LxStoppableInt` (no WARNING, unlike the start path). An engine implementing only `LxStartableInt` would be started but never stopped. Cosmetic/edge — all planned engines will implement both — but a WARNING would aid debugging.
3. **Style section headers.** `PerformanceConstraintsModule` lacks the `// VARIABLES`/`// CONSTRUCTORS`/`// GETTERS & SETTERS` member-hierarchy comments; `PerfCoordinatorModule` has `// GETTERS & SETTERS`/`// LIFECYCLE`/`// TOOLS` but no `// VARIABLES`/`// CONSTRUCTORS`. Sibling `WorkloadPerformanceProfile`/`PerformanceMonitorModule` use the full set. Cosmetic only.
4. `isActive()` returns true even when an engine start failed (error result still propagated, so bootstrap fails correctly). Acceptable semantics; noted for completeness.
5. `assemblePerfModuleWithResult` emits no nested progress session; §5's progress-bar clause targets iterative internals, and this step is covered by the core-bootstrap session. Non-blocking.

## Deviations judged

- Assembly placed in `ModuleBuilderControllerModule` + `CoreStarterModule`/`CoreBootstrapProgressModule` touched beyond the literal touches list — justified: no other composition root exists; required by the "started/stopped with core lifecycle" + "bootstrap progress step" outputs. Accepted.
- No `UnconstrainedPerformanceConstraintsModule` sentinel — correctly deferred to EXE-05/EXE-07 consumer-side fallback (not a PERF-03 output). Accepted.
- `fetchRenderedPercentSequence` duplicate-frame collapse in `CoreStarterModuleProgressTest` — test-harness flake fix, not a behavior change. Accepted.

## Recommendation

APPROVED. No further review pass required for PERF-03. Carry observation 1 forward to PERF-04+ dispatch prompts; full-tree `clean verify` remains the standing Stage-3-close gate.
