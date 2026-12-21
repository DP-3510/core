# Review — step 1: default-preset fallback (round 1)

- Step: 1 — Default-preset fallback (`CORE_DEFAULT_PRESET_FALLBACK`)
- Stage: implementation review
- Review round: 1
- Date: 2026-12-19
- Reviewer: independent reviewer subagent
- Verdict: **APPROVED**

## Evidence inspected

Production code (working tree on `dev`, uncommitted — step-2 files for the
parallel implementer were present but excluded from this review):

- `core/src/main/java/io/github/dp3510/core/interfaces/modules/LxBuildableInt.java`
  — new `default ProcessingResult<T> buildDefaultPreset()` returning
  `ProcessingResult.error(LogStatus.ERROR, "The builder does not support building a default preset.")`.
- `core/src/main/java/io/github/dp3510/core/builders/ModuleBuilderControllerModule.java`
  — `git diff` reviewed in full; `parseDefaultPresetFallbackEnabled` (lines
  423–440), `buildRegisteredModules` signature + fallback branch (lines
  442–483), `tryPlaceDefaultPreset` (lines 485–509), `placeBuiltModule` /
  `placeModuleByType` (lines 511–533).
- All 12 env builders under `core/src/main/java/io/github/dp3510/core/builders/env/modules/`
  — `git diff` reviewed in full plus per-file grep confirming imports
  (`java.util.Map`, `EnvironmentModule`) and override bodies.
- `core/src/main/java/io/github/dp3510/core/tools/EnvironmentModule.java`
  (`of(Map)` never returns null; `parseBoolean(key, default)` exists on
  `LxEnvironmentInt`).
- `core/src/main/java/io/github/dp3510/core/tools/debugging/ProcessingResult.java`
  and `LogOutputModule.java` — confirmed the formatted line embeds
  `"[WARNING]  "` / `"[ERROR]    "` prefixes (ANSI-wrapped) and that the
  console sink receives the 2-arg `print(output, errorStream)`, validating the
  test's `countMarkerLines(marker, "[STATUS]")` approach.
- `core/src/main/java/io/github/dp3510/core/interfaces/logging/LxLogSinkInt.java`
  — both `print` overloads verified against `RecordingSink`.
- Implementer census: `grep -rln "implements LxBuildableInt"` → exactly 15
  implementers (12 env builders + 3 HTTP client builders); the 3 HTTP client
  builders intentionally inherit the unsupported default (asserted by the new
  `HttpClientBuildersTest` case). Read-only SDK root
  (`sdks/infra-plane-integration-sdk`) contains zero `LxBuildableInt`
  implementers — no external breakage possible; the default method is BC-safe
  regardless.
- Test diffs: `ModuleBuilderControllerModuleTest`, `ModulesDefaultsTest`,
  `HttpClientBuildersTest`.

Commands run by reviewer:

- `cd core/core && mvn test -Dtest='io.github.dp3510.core.builders.**'`
  → **Tests run: 179, Failures: 0, Errors: 0, Skipped: 0 — BUILD SUCCESS**
  (independently reproduced; matches implementer's claim).

## Acceptance criteria check

1. **BC — default method signature/semantics.** PASS. `default` method on the
   interface with a sensible error result; all 15 in-repo implementers either
   override (12 env builders) or intentionally inherit the unsupported default
   (3 HTTP client builders, which never reach `tryPlaceDefaultPreset` anyway —
   they are built via `tryToBuildHttpClient`, not `buildRegisteredModules`).
   No implementer broken.
2. **Fallback correctness.** PASS.
   - `tryPlaceDefaultPreset` handles null result, `!getSuccess()`, and null
     data → WARNING "default preset is not available" + returns false →
     `allModulesWereBuilt=false` → group fails. Exception → EXCEPTION log +
     false → group fails.
   - Successful fallback `continue`s without touching `allModulesWereBuilt` →
     group reports success and the fallback module is placed via
     `placeBuiltModule`.
   - Flag parsed once per group call in BOTH `buildBasicModules` (line 107)
     and `buildAdditionalModules` (line 129) from the `environment` param,
     threaded as a boolean; null-guarded; parse failure → false (flag off).
   - Flag off → `tryPlaceDefaultPreset` returns false immediately → identical
     to pre-change behavior (verified by diff: the only change inside the
     failure branch is the guarded `continue`).
   - No exclusions — all 12 keys including `MAIN_MODULE_KEY` fall back, per
     the approved "no exclusions" decision.
3. **All 12 builders override correctly.** PASS. Every override is
   `new XBuilder(EnvironmentModule.of(Map.of())).build()` wrapped in
   try/catch returning `ProcessingResult.error(LogStatus.EXCEPTION, ...)`.
   Spot-checked Debugging (full file), Clients, Vault, plus grep-verified
   pattern uniformity across all 12. The empty-env builder constructor path is
   safe: `EnvironmentModule.of(Map.of())` is non-null so the
   `environment == null → ModuleManager.getEnvironment()` fallback in builder
   constructors is not triggered.
4. **Logging.** PASS. Original `build()` failure keeps its own ERROR
   `ProcessingResult` emission (builders log before returning the error —
   verified in `DebuggingModuleBuilder.build()`); fallback emits WARNING
   `"The module [key] failed to build; fell back to the default preset."` —
   matches the plan's user-specified wording. Preset-unavailable path emits
   WARNING via a discarded `ProcessingResult.error(LogStatus.WARNING, ...)`,
   consistent with the file's existing fire-and-forget log pattern (e.g.
   line 518). Never silent.
5. **Tests assert the contract.** PASS. Four new controller tests cover:
   fallback places module + WARNING + original ERROR preserved (asserts
   `assertSame(fallbackModule, ModuleManager.getPerformanceModule())`, counts
   exactly 1 `[ERROR]` marker line and 1 `[WARNING]` fallback line);
   fallback failure keeps group failure + preset-unavailable WARNING;
   flag off → group fails, fallback module NOT placed, no fallback WARNING;
   additional-modules group also falls back (real `NetworkModuleBuilder`
   empty-env preset, asserts `ARE_SET`). `ModulesDefaultsTest` adds 12
   preset tests asserting success + non-null + `ARE_SET`. `HttpClientBuildersTest`
   asserts the 3 HTTP builders' default is unsupported. The `RecordingSink`
   approach is sound: it hooks the real `LogOutputModule` singleton, the
   console sink genuinely receives only the 2-arg `print` (status travels in
   the pre-formatted `[STATUS]` prefix — confirmed in
   `ProcessingResult.logBuilder()`/`getColoredPrefix`), `@AfterEach` restores
   sink/fileSink/environment, and `CopyOnWriteArrayList` is concurrency-safe.
   Assertions count unique message markers, so ambient log traffic cannot
   produce false positives.
6. **Style.** PASS. No streams/lambdas/`var`; indexed loops; every method
   try/catch-wrapped returning `ProcessingResult`; result variables and
   messages follow conventions; import sections intact (no new imports were
   needed in builders — `Map`/`EnvironmentModule` already imported); Javadoc
   on the new interface method matches the file's existing documented style.

## Findings

Blocking: none.

Non-blocking observations:

1. `placeBuiltModule` (lines 511–523) swallows placement failures: it logs
   EXCEPTION but returns `void`, so `tryPlaceDefaultPreset` returns `true`
   even if `ModuleManager.getModuleRegistry().storeModule(...)` throws — the
   group would report success with the module absent. This is **pre-existing
   behavior identical on the normal build path** (line 472 calls the same
   method), not introduced by step 1, and the failure is still logged
   (EXCEPTION, not silent). Recommend noting it for a possible later
   hardening pass; fixing it would change `placeBuiltModule`'s contract and
   is arguably out of step-1 scope.
2. `ProcessingResult.error(LogStatus.WARNING, ...)` is an error-fabric result
   used purely for its WARNING log emission (result discarded). Slightly
   unusual but precedented in this file and produces the correct WARNING
   output; no action needed.
3. The working tree also contains step-2 changes
   (`TerminalKeepAliveModule`, `ModuleManager`, `TerminalModule`,
   `CoreBootstrapModule` modifications) from the parallel implementer. They
   were excluded from this review per scope; the step-1 files reviewed are
   disjoint from step-2 files except none overlap — no conflict observed.
   `STATUS.md` agent log already records step 2 as IMPLEMENTING.

## Re-review requirement

None — approved as-is. Observation 1 may be revisited in a later step if the
orchestrator chooses to harden placement-failure propagation.
