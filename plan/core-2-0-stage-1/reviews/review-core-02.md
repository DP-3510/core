# Review — CORE-2 (File sink category routing + AsyncFileLogSinkModule passthrough)

- Step id: CORE-2 · Stage: implementation · Review round: 1 · Date: 2026-12-17
- Verdict: **APPROVED**

## Evidence inspected

- Plan spec: `plan/core-2-0-stage-1/sections/03-root-protection-core-output.md` §3 D6 file-routing paragraph (lines ~182-208) and §6 CORE-2 step spec (lines ~392-403).
- Diff `core/src/main/java/io/github/dp3510/core/tools/debugging/FileLogSinkModule.java` (+52): new 4-arg `print` override; `writeCoreEvent` private method.
- Diff `core/src/main/java/io/github/dp3510/core/tools/debugging/AsyncFileLogSinkModule.java` (+29/-): `PendingLogEntry` 4th field `category`, `enqueue` 4-arg, 4-arg `print` override, dispatch calls delegate 4-arg.
- Full read of `FileLogSinkModule.java` (328 lines) post-change.
- `FileLoggingModule.java` diff (CORE-1 fields `FILE_LOGGING_CORE_EVENT_FILE_NAME`/`FILE_LOGGING_CORE_EVENT_OUT_PUT`, compatibility ctor overload, `hasSameSettings` extension) and `FileLoggingModuleBuilder.java` validation (`isValidFileName`, differs-from all-in-one/session names).
- `FileLoggingControllerModule.java` — confirmed **unmodified** in `git status`; constructs `AsyncFileLogSinkModule(new FileLogSinkModule(...))` at `:137`, dispatch flows through `LxLogSinkInt`, so no wiring change needed. Claim verified.
- Test diffs: `FileLogSinkModuleTest` +5 tests (169 lines), `AsyncFileLogSinkModuleTest` +1 test, new `FileLoggingModuleBuilderTest` (109 lines, 6 tests).
- Commands run by reviewer (all from repo root, no `mvn clean`):
  - `mvn -B -ntp -f core/pom.xml test -Dtest='FileLogSinkModuleTest,FileLoggingModuleBuilderTest'` → **18 tests, 0 failures** (12 + 6), BUILD SUCCESS.
  - `mvn -B -ntp -f core/pom.xml -DskipTests compile` → BUILD SUCCESS.
  - `mvn -B -ntp -f core/pom.xml test -Dtest='AsyncFileLogSinkModuleTest' -Dtest.excluded.groups='slow,integration'` → **10 tests, 0 failures**.
  - `mvn -B -ntp -f core/pom.xml test -Pintegration-tests -Dtest='FileLoggingIntegrationTest,FileLoggingRebuildIntegrationTest'` → **34 tests, 0 failures** (these carry `@Tag("integration")`, excluded by default surefire config; run via the repo's `integration-tests` profile).

## Acceptance criteria check (§6 CORE-2)

- `FileLogSinkModule` overrides 4-arg `print`: category CORE → `FILE_LOGGING_CORE_EVENT_OUT_PUT` gate + `FILE_LOGGING_CORE_EVENT_FILE_NAME` target in all modes + immediate flush — **verified** (`FileLogSinkModule.java:79-99, 135-163`).
- `AsyncFileLogSinkModule` carries category in `PendingLogEntry` — **verified** end-to-end (`AsyncFileLogSinkModule.java:269-290`, dispatch `:161-164`).
- New tests required by spec: CORE-category WARNING writes `core-events.log` with `FILE_LOGGING_WARNING_OUT_PUT=false` (`testCoreCategoryWarningWritesToCoreEventsFileRegardlessOfStatusToggles`); disabled core-event output drops file write but event still created/routed (`testCoreCategoryEventIsDroppedWhenCoreEventOutputDisabled`, `testDisabledCoreEventOutputStillRoutesEventWithoutFileWrite`); filename validation rejects path separators (`FileLoggingModuleBuilderTest` cases `dir/core-events.log`, `dir\core-events.log`, `..`) — **all present and green**.

## Independent correctness checks

- **CORE never mixes into per-status/all-in-one files:** `writeCoreEvent` bypasses `fetchFileNames`/`isEnabled` entirely and writes only `FILE_LOGGING_CORE_EVENT_FILE_NAME`; builder additionally rejects equality with all-in-one and terminal-session names. Verified.
- **ROUTINE path byte-identical:** 4-arg `print` delegates null/ROUTINE to the existing 3-arg overload (`:89-92`), which calls the unchanged `write(output, logStatus)`. 2-arg/3-arg signatures untouched. Verified.
- **Null category treated as ROUTINE:** explicit `category == null ||` check. Verified.
- **Async dispatch preserves category:** `PendingLogEntry` carries `LogEventCategory`; `CLOSE_MARKER` (null category) routes through ROUTINE path with null output → early return, same as before. Verified.
- **No signature breaks:** `LxLogSinkInt` 4-arg is a default method (CORE-1, already approved); both sinks `@Override` it. `FileLoggingControllerModule` needs no change — confirmed unmodified.
- **Immediate flush:** `writeCoreEvent` calls `flushWriters()` unconditionally after each CORE write (equivalent to the spec's `requiresImmediateFlush`-for-CORE intent; also flushes pending ROUTINE buffered lines, which is the safer audit semantic). `unflushedWrites` counter reset handled inside `flushWriters`.
- **Style conformance:** 4-space indent, params one-per-line, `) {` on own line, section comments, no lambdas/streams/`var` in production code. Matches house style.

## Findings

None blocking.

## Non-blocking observations

1. `writeCoreEvent`'s explanatory comment ends a sentence with a lowercase continuation ("...per-status toggles. the line is flushed immediately...") — cosmetic only.
2. `writeCoreEvent` increments `unflushedWrites` then immediately calls `flushWriters()` which resets it to 0 — harmless and consistent with `write()`'s accounting; noted for completeness.
3. CORE-category lines strip ANSI colors via the same `stripConsoleColors` as ROUTINE — consistent with existing file-sink behavior.

## Follow-up

No further review pass required for CORE-2. Step may proceed to VERIFIED pending orchestrator acceptance; dependent step CORE-3 (emitter retag) is now unblocked on the sink side.
