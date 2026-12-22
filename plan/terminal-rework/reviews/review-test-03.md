# Review — test-03 (tests stage), round 1

- Step: test-03 — Config module + reload-path verification
- Stage: tests
- Review round: 1
- Date: 2026-12-22
- Reviewer: independent reviewer subagent

## Verdict: APPROVED

## Evidence inspected

- `core/src/test/java/io/github/dp3510/core/setters/TerminalConfigurationsReloadTest.java` (339 lines, 7 `@Test`s) — read in full.
- Spec: `plan/terminal-rework/sections/verification-publication-docs.md` §3 Step test-03 (lines 95–105) + `STATUS.md` step table.
- Production path exercised: `BuildModulesCommand.java` (full read — `processing(TerminalCommandInvocation)` → `ModuleBuilderControllerModule.buildBasicModulesWithResult()`/`buildAdditionalModulesWithResult()`), `ModuleBuilderControllerModule.java` (`BASIC_MODULE_KEYS`/`ADDITIONAL_MODULE_KEYS` lines 56–73, `buildRegisteredModules` lines 445–486 — failed builds never reach `placeBuiltModule`, confirming the "old module retained" assertion is real behavior, not test wishful thinking), `TerminalStatsCommand.java` (full read — lazy `ModuleManager.getModule` + no-arg-default fallback + `[ACTIVE]`/`[INACTIVE]` rows), `TerminalConfigurationsModule.java` (defaults 100/8/64/100/16/64/3/300000/64 match every default assertion), `Output.isSensitiveName` (`Output.java:497-516`), `EnvironmentModule.of(Map)` (`EnvironmentModule.java:55`), `LxEnvironmentInt.with` (`LxEnvironmentInt.java:185`), `ModuleManager.setEnvironment/getEnvironment/removeModule/getModuleRegistry/getFileLoggingControllerModule`.
- Reviewer-produced evidence: `core/target/surefire-reports/io.github.dp3510.core.setters.TerminalConfigurationsReloadTest.txt` — **Tests run: 7, Failures: 0, Errors: 0, Skipped: 0** (report timestamp 19:53, source file 19:47 — post-implementation). Whole-suite aggregate from all surefire `.txt` reports: **1904 tests, 0 failures/errors** — consistent with (and exceeding) the implementer's claimed 1877-green `mvn test`.
- `git status`: new file is untracked (`??`) as expected; `CommandSetterModuleTest.java` diff contains only cmd-05's term-stats registration assertions — test-03 did NOT touch it, honoring the C3r2-8 pin (NEW dedicated file, not an extension).

## Acceptance criteria check

1. **Public reload path only** — PASS. Every test drives `new BuildModulesCommand().processing(TerminalCommandInvocation.EMPTY)` (the exact object `$ rb-modules` is registered to) with hermetic `ModuleManager.setEnvironment(EnvironmentModule.of(Map))`. No internals bypassed; `term-stats` likewise driven via `new TerminalStatsCommand().processing(EMPTY)`. Builder parse/validate unit coverage correctly absent (owned by test-02's `TerminalConfigurationsModuleBuilderTest`, which exists).
2. **Coverage matrix** — PASS, all 7 tests:
   - all 9 knobs env-resolve: `testRbModulesRebuildResolvesAllNineTerminalKnobsFromEnvironment` asserts all 9 fields = 137/11/321/77/9/128/5/45000/33 + `ARE_SET`;
   - defaults: `...AppliesSpecDefaultsWhenEnvKnobsAbsent` = 100/8/64/100/16/64/3/300000/64;
   - RELOAD proof: `...PicksUpChangedEnvironmentValues` rebuilds twice via `LxEnvironmentInt.with(...)`, asserts changed knobs move (250, 7) and the other 7 stay stable;
   - partial override: `...KeepsDefaultsForUnsetKnobs` (only HISTORY=42, rest defaults);
   - invalid knob: `...FailsOnInvalidTerminalKnob` (`TERMINAL_HISTORY_MAX_SIZE=0`) → `getSuccess()==false`, `getData()!=TRUE`, and `assertSame(builtModule, getModule(...))` — verified against `buildRegisteredModules` that a failed build never places, so the latch is genuine;
   - term-stats effective values: `...ReflectsEffectiveValuesAfterRebuild` captures `System.out` and asserts the "Terminal configuration" section, `[ACTIVE]`, `ARE_SET=true`, and 8 of 9 knob rows (see flagged finding);
   - absent-module INACTIVE: `...FallsBackToDefaultsWhenModuleAbsent` removes the module, asserts `[INACTIVE]`, `ARE_SET=false`, and default rows.
3. **State hygiene** — PASS. Instance-field snapshots of `LxEnvironmentInt` + all 10 basic + 3 additional module types + `FileLoggingControllerModule` (exactly the set `BuildModulesCommand` can mutate — verified against `BASIC_MODULE_KEYS`/`ADDITIONAL_MODULE_KEYS` and `restartFileLoggingIfNeeded`), restored in `@AfterEach` via `restoreTyped` (removeModule on null, else `storeModule`). JUnit per-method instances make field-init capture correct. `System.out` restored in `finally`.
4. **Flagged finding adjudication** — see below.
5. **Test actually ran** — PASS (surefire evidence above, reviewer-inspected).
6. **Style** — PASS. Zero lambdas/method-refs/streams (only `->` occurrence is inside a comment); anonymous `Runnable` + `AtomicReference` match repo test conventions; import-block comment headers (`// java`, `// mvn`, `// core`…) match house style.

## Flagged finding — adjudication: ACCEPT (non-blocking)

`Output.isSensitiveName` (`Output.java:503-515`) lowercases and strips `_`/`-`/`.`, so `TERMINAL_MAX_SEGMENT_TOKENS` → `terminalmaxsegmenttokens`, which `contains("token")` → the `term-stats` map printer renders that row's value as `<redacted>`. Confirmed real by code inspection; the test honestly asserts only row-name presence for that knob (`assertTrue(output.contains("TERMINAL_MAX_SEGMENT_TOKENS"))`) while the resolved value is verified directly on the module in the rebuild tests.

Ruling: **ACCEPT — not a test-03 defect, do not hold the step.** Rationale:
- test-03's acceptance is reload-path verification; the effective value IS proven end-to-end on the latched module, and the stats row's existence/presence is asserted.
- The redaction is generic name-based behavior in shared `Output` — loosening `isSensitiveName` to exempt this key would weaken a security invariant (secret redaction) with ecosystem-wide blast radius, which is far outside this step's touches and risks under-redaction.
- A cosmetic stats-display gap (operator sees `<redacted>` for a non-secret numeric bound) is a legitimate follow-up candidate — e.g., a targeted print-path change in `TerminalStatsCommand`/config-01 territory — but it belongs to a future step/initiative, not test-03.

Recorded for the orchestrator as a non-blocking observation; recommend noting it in `STATUS.md`/docs-02 env-knob pages if desired.

## Non-blocking observations

- The test drives `BuildModulesCommand`/`TerminalStatsCommand` directly rather than through `TerminalModule.invokeCommand` dispatch. This is the established repo test pattern and exercises the identical production code path; acceptable for a reload-path test (full dispatch coverage lives in loop-01/engine tests).
- `runWithCapturedOutput` mutates `System.out` globally; safe here because tests are sequential and `finally` restores — consistent with existing repo harnesses.

## Another review pass required?

No — verdict is APPROVED with no requested changes.
