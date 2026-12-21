# PERF-01 review — PerformanceTuningModule + env builder

- Step: PERF-01 (implementation, sections/07 §3)
- Review round: 1
- Date: 2026-12-15
- Reviewer: reviewer-subagent
- Verdict: **APPROVED**

## Evidence inspected

Files read in full:

- `core/src/main/java/io/github/dp3510/core/modules/PerformanceTuningModule.java` (new, untracked)
- `core/src/main/java/io/github/dp3510/core/builders/env/modules/PerformanceTuningModuleBuilder.java` (new, untracked)
- `core/src/main/java/io/github/dp3510/core/core/ModuleManager.java` (get/setPerformanceTuningModule at lines 143–145, 184–187)
- `core/src/main/java/io/github/dp3510/core/builders/ModuleBuilderControllerModule.java` (key line 30, BASIC_MODULE_KEYS lines 39–45, entry line 235, placeModuleByType lines 356–364)
- `core/src/test/java/io/github/dp3510/core/builders/env/modules/PerformanceTuningModuleBuilderTest.java` (13 tests)
- `docs/2.0.0/arguments/perf-module/` — 35 var pages + `docs/2.0.0/arguments/README.md` index section (lines ~131–215)
- `plan/execution-management/sections/07-perf-module.md` §3 (normative spec), `plan/execution-management/STATUS.md` PERF-01 row + implementer notes
- Sibling reference: `PerformanceModuleBuilder.java` (house pattern parity confirmed)

Commands run by reviewer:

1. `git status` / `git log` — HEAD `295d4cd`, no commits by implementer; all PERF-01 artifacts uncommitted as required. Repo-wide rename/EXE/PERF sibling turbulence present but PERF-01 files are disjoint.
2. Mechanical cross-check: extracted `"PERF_*"` literals from builder parses, module field names, and doc filenames → **all three sets identical, 35/35** (`diff` clean).
3. Doc-defaults extraction: `awk` pull of `## Default` value from all 35 pages vs builder parse defaults → **all 35 identical** (`diff` clean).
4. Isolated compile: `javac -cp jackson-3.3.0 -sourcepath core/src/main/java` on PerformanceTuningModule + PerformanceTuningModuleBuilder + ModuleBuilderControllerModule + ModuleManager → **clean, 0 errors**.
5. Isolated test run: compiled `PerformanceTuningModuleBuilderTest` against junit-jupiter 6.1.3 and ran via JUnit Platform Launcher → **13 tests found, 13 successful, 0 failed**.
6. `mvn -B -ntp -f core/pom.xml clean verify` → **BUILD FAILURE at testCompile**, sole errors in sibling-owned `execution/ExecutionStrategyAndSchedulersTest.java` (`LxExecutionListenerInt` not found — EXE step in flight). Main compile of the entire tree passed (failure is testCompile-only). Classified as sibling turbulence, not a PERF-01 defect; isolate-verify performed per assignment.

## Acceptance criteria check

- `mvn clean verify` green incl. new tests: implementer reported BUILD SUCCESS 693 tests; reviewer could not reproduce full-suite green due to sibling testCompile breakage, but isolated compile + 13/13 tests + clean main compile support the claim. No PERF-01-caused failure observed.
- Every §3 env var parses via `Environment.parse*` and appears in docs: verified 35/35 by name-set diff and doc-file diff.
- `ProcessingResult.error` on invalid threshold ordering: verified — `validateInputArgs` logs `ProcessingResult.error(LogStatus.ERROR, ...)` per gate before returning false → `tryToBuild` returns null → `build()` returns error; proven by 4 ordering/interval tests.
- No `Configurations`-terminology identifiers: grep clean on all three new files.

## §3 conformance detail

- All 35 var names match the §3.1–§3.6 tables exactly (verified against section file line-by-line); `PERF_STATS_LOG_*` correctly excluded (owned by `PerformanceModule` per §3.6).
- All defaults match §3 table: 0-unlimited ints, 75/90 heap %, 5000/1000/10000/60000/30000/60000 ms intervals, 80/85/60/85/3 percents, bool gates — confirmed field-by-field and builder-by-builder.
- `ARE_SET` semantics: no-arg ctor `ARE_SET=false`, full ctor `ARE_SET=true` — house convention.
- Validation gates vs §3 line 107: `*_WARNING_PERCENT < *_CRITICAL_PERCENT` ✓; adaptive low < high ✓; feature-gated intervals (adaptive check/cooldown when `PERF_ADAPTIVE_ENABLED`, GC cooldown when `PERF_GC_AUTO_REQUEST_ENABLED`, workload file-log interval when `PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED`) ✓; "cooldown > 0 when auto-GC enabled" ✓.
- Extra unconditional gates: `PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS > 0` and `PERF_MONITOR_INTERVAL_MS > 0`. §3 has **no enable flag** for either sampler (no `PERF_MONITOR_ENABLED`/`PERF_PRESSURE_ENABLED` var exists), so "intervals >0 when their feature enabled" reduces to unconditional for these always-on cadences. Judgment call is correct and is documented in the README gate list and implementer notes.
- Builder shape matches `PerformanceModuleBuilder` precedent: env ctor fallback to `ModuleManager.getEnvironment()`, `tryToBuild()` → null on any parse/validation failure, `build()` → success/error/EXCEPTION `ProcessingResult`. Parse-failure aggregation via single `||` chain over all 35 `getSuccess()` checks (house pattern).
- `LxBuildableInt.build()` is the interface method (plan's `processing()` wording is generic; sibling builders identical).

## Wiring

- `PERFORMANCE_TUNING_MODULE_KEY = "performance-tuning-module"` in `BASIC_MODULE_KEYS` after `PERFORMANCE_MODULE_KEY` (line 30, 39–45) — matches §5 "basic modules group" placement.
- `createModuleBuildEntries` line 235 registers `PerformanceTuningModule.class` + `PerformanceTuningModuleBuilder`.
- `placeModuleByType` stores by concrete class → `getPerformanceTuningModule()`/`setPerformanceTuningModule()` (`ModuleManager.java:143–145, 184–187`) resolve correctly; no new volatile fields, consistent with module-registry direction.

## Deviations assessment

- `PERF_DEFAULT_WORKER_PRIORITY = 0` sentinel: **sane** — 0 is outside valid `Thread` priority range (1–10), documented in the var page as "no explicit priority — workers inherit the JVM default", consistent with the `0 = unlimited` convention used by the other ceiling ints and by `LxPerformanceConstraintsInt`. §3 table says "JVM default" with no number, so a sentinel was required.
- Unconditional interval validations: **justified** (see above); also matches implementer note and README documentation.
- No percent range checks (e.g. 0–100): §3 specifies only the listed gates; not adding extras is correct scope discipline.

## Non-blocking observations

1. `validateInputArgs` in the builder lacks the try/catch wrapper the style guide describes for validators; identical to sibling `PerformanceModuleBuilder`/`NetworkModuleBuilder` precedent and cannot throw (primitive comparisons only). Consistency wins; no action.
2. All 35 doc pages list the variable **itself** first under "Related variables"; established template (e.g. `network/SSL_ENABLED.md`, `performance/PERFORMANCE_MODULE_STATS_LOG_INTERVAL_MS.md`) lists only *other* related vars. Cosmetic, uniform across the set; optional cleanup.
3. `build()` success/error messages use the screaming-snake `PERFORMANCE_TUNING_MODULE` literal — matches sibling builders' convention exactly.

## Scope / hygiene

- No commits (HEAD `295d4cd` unchanged). New files confined to claimed touch domain; shared-file edits (`ModuleManager`, `ModuleBuilderControllerModule`, `arguments/README.md`, `STATUS.md`) are additive and consistent with in-flight sibling steps.
- Style: UPPER_SNAKE `public final` fields, `// java / // mvn / // own` import sections, no Javadoc/`var`/streams/lambdas/`Optional`/enhanced-for in new code.

## Follow-up

- No further review pass required for PERF-01. Recommend the orchestrator re-run full `mvn clean verify` once sibling EXE/PERF steps land, before Stage-3 close (same recommendation pattern as prior reviews).
