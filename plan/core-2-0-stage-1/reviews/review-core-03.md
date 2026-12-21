# Review — CORE-3 (implementation), round 2 (re-review after fix cycle)

- Step: CORE-3 — Management-event payload + emitter migration (registry + module manager + lifecycle)
- Stage: implementation · Review round: 2 (round 1 = CHANGES_REQUESTED, see git history of this file / round-1 content preserved below in summary)
- Date: 2026-12-17
- Reviewer: fdcac9d5

## Verdict: APPROVED

All four round-1 blocking findings are resolved, the module compiles
cleanly, and the full acceptance test list passes 56/56 (verified by this
reviewer, not just the implementer report).

## Round-1 findings → resolution

1. **`RegistryBootstrapModule` compile failure** — FIXED. Private
   `private <T> ProcessingResult<T> emitManagementResult(...)` helper now
   exists at `:415`, delegating to `CoreOperationEventEmitter.emit` and
   returning the quiet `*WithoutOutput` fabric. All 16 call sites compile.
2. **`ShutdownControllerModule` untouched** — FIXED. New
   `emitShutdownResult` helper (kind `SHUTDOWN_STEP`) retags the sequence
   catch (`:103`), the four step-failure catches (`:149,165,178,188`),
   the failure aggregate (`:192`→now `emitShutdownResult`) and the drain
   catch (`:238`). Deliberately left ROUTINE: in-progress WARNING `:94`,
   success INFO `:197`, `LogStatus.CORE` banner `:212`, lifecycle-status
   telemetry catch `:215` — adjudicated acceptable (see observations).
3. **`CoreStarterModule` untouched** — FIXED. New `emitBootstrapResult`
   helper (kind `LIFECYCLE_STATE_CHANGED`, subject `"core-bootstrap"`)
   retags all 16 failure returns: the 13 reviewer-listed step failures
   plus `validateSeededModules` errors (`:59,:65`) and the top-level
   catch (`:288`). The extra 3 sites are the same failure class — the
   16-vs-13 count is correct, not scope creep. `LogStatus.CORE` banners
   (`:146,166,282,283`) stay ROUTINE per D5; success INFO `:65` stays
   ROUTINE (validation success, not a management state change).
4. **Missing tests** — FIXED. `CoreOperationEventTest` (4 tests:
   single CORE event + payload, error-with-cause stack trace, rejection
   fabric, kind vocabulary = 7) and `CoreOutputClassificationTest` (3
   tests: registry mutation emits CORE via interceptor; CORE event
   routes to `core-events.log` while ROUTINE stays in `combined.log`;
   ROUTINE routed line byte-identical to `ProcessingResult.getLog()`).

## Evidence inspected (round 2)

- `git diff` of `ShutdownControllerModule.java` and `CoreStarterModule.java`
  — retag shape verified: helpers return `CoreOperationEventEmitter.emit`
  results directly (quiet fabric, one event per outcome, `dataOutput`
  unchanged); messages/severity/payloads byte-identical to pre-change.
- `RegistryBootstrapModule.emitManagementResult` definition read —
  correct generic signature, delegates to the emitter.
- New test files read in full — interceptor-capture pattern matches
  `ProcessingResultEventPipelineTest` precedent; `@TempDir` file-channel
  test asserts channel separation both directions.
- Updated stale tests (`RegistryModuleTest`,
  `RegistryOperationEventTest`): `WARNING_OUT_PUT` gating assertions
  correctly migrated to `CORE_EVENT_OUT_PUT` semantics per plan D6 —
  CORE-category WARNING events are gated only by the dedicated channel.
  Justified, not a regression hide: the tests now assert the stronger
  invariant (per-status toggles off + CORE_EVENT_OUT_PUT on → line still
  routed; CORE_EVENT_OUT_PUT off → muted).
- Grep-audit of remaining `ProcessingResult.success/error(LogStatus…)`
  in migrated files: only legitimate ROUTINE sites remain (validation
  returns, `LogStatus.CORE` banners, invocation traces, getter-side
  logs) — acceptance grep criterion satisfied.
- Token emitter: `security/TokenOperationEventEmitter` already emits
  `LogEventCategory.CORE` (TOK-02/03) — ASSUMPTION-B6 satisfied.

## Verification evidence produced by this reviewer

- `cd core && mvn -q -DskipTests compile` → EXIT=0; confirmed genuine
  (target class timestamps postdate fixed sources — no stale-incremental
  masking this round).
- `mvn test -Dtest='RegistryOperationEventTest,RegistryModuleTest,RegistryManagerModuleTest,RegistryBootstrapModuleTest,ProcessingResultEventPipelineTest,CoreOperationEventTest,CoreOutputClassificationTest' -Dtest.excluded.groups=`
  → **Tests run: 56, Failures: 0, Errors: 0, Skipped: 0 — BUILD SUCCESS**
  (first run hit a transient surefire ClassNotFound discovery issue with
  freshly compiled test classes; clean re-run passed — noted for the
  evidence log, not a code defect).

## Non-blocking observations

- `ShutdownControllerModule:215` — "Exception while updating the core
  lifecycle status during shutdown" catch stays ROUTINE. It is a
  secondary telemetry path inside the shutdown flow; plan named only the
  four step catches + aggregate. Acceptable; CORE-4 docs may mention it.
- `RegistryBootstrapModule` inner helpers (`resolveProtectionMode`,
  `registerModuleRegistryStores`) still return emitting ROUTINE
  `ProcessingResult`s — preserves the pre-change inner+outer line shape;
  outer wrapper emits the CORE event. Consistent with prior behavior.
- `ModuleManager` additional-module "function was invoked" traces and
  `setAppVersion` remain ROUTINE — invocation traces / non-module state;
  the underlying mutations emit registry CORE events. Deliberate reading
  of D7's "set*/init* module placements" scope — accepted.
- STATUS.md still has duplicate CORE-3 rows (`:58` REVIEWING / `:66`
  IMPLEMENTING) — orchestrator bookkeeping to reconcile on approval.

## Another review pass required?

No — step is approved as implemented. Carry the non-blocking
observations forward to CORE-4 (docs) where relevant.
