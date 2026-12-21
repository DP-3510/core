# Review — CORE-1 (round 1)

- Step: CORE-1 — LogEventCategory + pipeline processor/router/sink-contract plumbing
- Stage: implementation · Initiative: core-2-0-stage-1 · Section: 03 §3 D5/D6/D8, §4, §6
- Date: 2026-12-17 · Reviewer: independent (assignment CORE-1)
- Verdict: **APPROVED**

## Evidence inspected

**Diff reviewed (git diff, working tree on `dev`):**

- `tools/debugging/LogEventCategory.java` (new) — enum `ROUTINE`/`CORE`, Javadoc mirrors the file-family convention.
- `tools/debugging/LogEvent.java` — new `private final LogEventCategory category`; both pre-existing constructors delegate with `ROUTINE`; new 9-arg constructor null→`ROUTINE`; `getCategory()` getter. Immutability preserved.
- `tools/debugging/LogEventProcessorModule.java:34-39` — CORE-category events return success before the all-channels-off suppression; ROUTINE path byte-identical (`:41-45`).
- `tools/debugging/LogEventRouterModule.java:119-143,214-219` — category read from event; console toggle is `CORE_EVENT_OUT_PUT` for CORE, `isConsoleOutputEnabled(logStatus)` for ROUTINE; `errorStream`/`formatEvent` unchanged; additional sinks get the 4-arg `print`.
- `tools/debugging/LogOutputModule.java:241-271,273-285` — `dispatchLocked` gained `LogEventCategory` param (package-private); file sink called via 4-arg overload; console sink keeps 2-arg call; flattened `print(...)` wrapper passes `ROUTINE`.
- `tools/debugging/LogEventPipelineModule.java:36,62-69` — field typed `CopyOnWriteArrayList`; `contains`→`add` TOCTOU closed via atomic `addIfAbsent` with identical success/failure semantics.
- `interfaces/logging/LxLogSinkInt.java` — new default 4-arg `print` delegating to the 3-arg overload; foreign sinks unaffected.
- `modules/DebuggingModule.java` — `CORE_EVENT_OUT_PUT` field, default `true`, compat ctor overloads chain correctly, `ARE_SET` preserved.
- `modules/FileLoggingModule.java` — `FILE_LOGGING_CORE_EVENT_OUT_PUT` + `FILE_LOGGING_CORE_EVENT_FILE_NAME` (`"core-events.log"` default); `hasSameLifecycleSettings` includes the file name, `hasSameSettings` includes both new fields.
- `builders/env/modules/DebuggingModuleBuilder.java` — `DEBUGGING_MODULE_CORE_EVENT_OUT_PUT` parsed via `parseBoolean(..., true)`, folded into the combined success check.
- `builders/env/modules/FileLoggingModuleBuilder.java` — `FILE_LOGGING_CORE_EVENT_FILE_NAME`/`FILE_LOGGING_CORE_EVENT_OUT_PUT` parsed; `isValidFileName` rejects separators/`.`/`..`; distinctness vs `ALL_IN_ONE` and `TERMINAL_SESSION` names validated (mirrors the existing session-vs-all-in-one check).

**New tests:** `LogEventCategoryTest` (5 tests: defaults/null-fallback, CORE bypass of all-off suppression, interceptor-sees-CORE-before-processor, console gating by `CORE_EVENT_OUT_PUT` only, 4-arg sink delivery), `DebuggingModuleBuilderTest` (3), `FileLoggingModuleBuilderTest` (5) — all acceptance-mandated cases present.

**Verification commands run by this reviewer (own evidence):**

- `mvn -B -ntp -f core/pom.xml test -Dtest='LogEventTest,LogEventPipelineModuleTest,LogEventPipelineConcurrencyTest,LogEventRouterModuleTest,ProcessingResultEventPipelineTest,ProcessingResultTest,LogEventCategoryTest,DebuggingModuleBuilderTest,FileLoggingModuleBuilderTest'` → **Tests run: 41, Failures: 0, Errors: 0 — BUILD SUCCESS**.
- `mvn -B -ntp -f core/pom.xml -DskipTests compile` → **BUILD SUCCESS**.
- `mvn -B -ntp -f core/pom.xml test -Dtest='ConsoleLogSinkModuleTest,FileLogSinkModuleTest,AsyncFileLogSinkModuleTest'` → **11 tests green** (AsyncFileLogSinkModuleTest is excluded by the default `slow,integration` groups — pre-existing surefire config, not a regression; its compilation is covered by the compile gate).

## Acceptance criteria check

- Category dimension end-to-end emit→intercept→process→route→sinks: met.
- ROUTINE behavior unchanged: all existing `LogEvent` constructors and `ProcessingResult`/`LogEventGeneratorModule` call sites default to `ROUTINE`; processor suppression and per-status console gating untouched for ROUTINE. Met.
- CORE bypass only in processor; router still gates display via `CORE_EVENT_OUT_PUT`: met (`LogEventRouterModule.java:128-130`).
- 4-arg default delegates correctly; `FileLogSinkModule`/`AsyncFileLogSinkModule` compile via default-method delegation until CORE-2: verified — sinks override only ≤3-arg overloads, so the 4-arg default reaches their existing logic unchanged.
- Filename validation: `isValidFileName` reuse + distinctness checks; covered by tests. Met.
- TOCTOU fix in `LogEventPipelineModule`: atomic `addIfAbsent`, semantics preserved. Met.
- Touch domain: only the files listed in the step's `touches` plus the new enum/tests were changed for this step; other working-tree modifications (`registry/`, `security/`, `RootProtection*`, `ModuleBuilderControllerModule`) belong to sibling steps RGP-1/RGP-4a/SEC-*/TOK-* and were not attributed to CORE-1.

## Findings

None blocking.

## Non-blocking observations

1. `LogEventCategory` and the new `LxLogSinkInt` overload carry Javadoc. The canonical style rule discourages Javadoc in production code, but both files already use Javadoc pervasively (`LogEvent`, `LxLogSinkInt` pre-existing), so matching file-local convention is defensible. No action required.
2. `isCoreEventConsoleOutputEnabled()` calls `fetchDebuggingModule()` a second time within `route()` (after `formatEvent` already fetched it). Trivial duplicate lookup on a volatile field; not worth churn.
3. CORE-category events still reach the file sink through the default 4-arg→3-arg delegation, so until CORE-2 they are file-gated by the legacy per-status `FILE_LOGGING_*` toggles rather than the dedicated channel. This is exactly the step boundary the plan drew ("file-sink behavior lands in CORE-2") — recorded for CORE-2's reviewer, not a CORE-1 defect.
4. `FileLoggingModuleBuilder` validates `FILE_LOGGING_CORE_EVENT_FILE_NAME` distinctness even when `FILE_LOGGING_ENABLED=false`; consistent with the existing unconditional validations for the other file names.

## Re-review requirement

No further review pass required for CORE-1. CORE-2 (file-sink category routing) and CORE-3 (emitter retagging, incl. the Planner-B `TokenOperationEventEmitter` currently emitting ROUTINE) remain dependent steps.
