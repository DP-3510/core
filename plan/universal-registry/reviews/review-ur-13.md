# Review ur-13 — Structured registry-operation log events (spec Part IX)

**Verdict: APPROVED** (three non-blocking nits recorded below)

Scope: adversarial review of `RegistryOperationEvent`,
`RegistryOperationKind`, `RegistryOperationEventEmitter`, the rewired
`RegistryModule`/`RegistryManagerModule` mutation paths, and the new
`RegistryOperationEventTest` (10 tests), against the ur-13 acceptance
criteria, the ur-10/11 pipeline contracts, T-0002, and the ur-04/ur-05
invariants. Spec Part IX is not in-repo; reviewed to step acceptance
criteria as stated.

## 1. Exactly-one-event-per-mutation — VERIFIED

Every mutation outcome path in `RegistryModule` routes through exactly
one of `toOperationResult` / `rejectOperation` / `failOperation`
(RegistryModule.java:1211-1294), each of which makes exactly one
`RegistryOperationEventEmitter.emit(...)` call producing one
`LogEvent<RegistryOperationEvent>` via `LogOutputModule.emitEvent`.

Traced every public mutation entry point:

- `requestUnlock()` (:167): root pre-lock reject -> `rejectOperation`
  WARNING `root-unlock-requires-token`; normal path -> DeferredResult
  under MUTATION_LOCK, `toOperationResult` after release; catch ->
  `failOperation`. One event each.
- `requestUnlock(token)` (:191): foreign/missing token ->
  `rejectOperation` WARNING `unlock-token-rejected`; same shape
  otherwise.
- `requestLock()` (:212), `mutateUnlocked` (:237, incl. null/empty
  batch reject at :243 and the WARNING/ERROR/EXCEPTION DeferredResult
  shapes from `applyUnlockedBatch`), typed register/replace/remove
  (:282,:305,:354), keyed register/replace/remove (:431,:454,:526):
  all identical — validate/pre-lock reject -> `rejectOperation`,
  DeferredResult -> `toOperationResult`, catch -> `failOperation`.
- Invalid-arg calls keep the pre-existing double-log: the validators
  still emit their plain `ProcessingResult.error` lines
  (:118-153) AND the entry point emits one structured event — exactly
  as specified (verified by `testInvalidArgumentsEmitErrorOperationEvents`).
- `RegistryManagerModule`: `registerRegistry` (:56),
  `unregisterRegistry` (:81), `completeBootstrap` (:189),
  `issueUnlockToken` (:221) — same three-helper discipline; manager
  `DeferredResult` has no cause field so `toOperationResult` correctly
  passes `null` (no throwable-carrying rejects exist inside
  `REGISTRIES_LOCK`).

Zero-emission paths confirmed deliberate and correct:
`applySeedBatch` (:707, discards DeferredResult — the ur-05
construction-time recursion hazard), `clearForTests` (:730),
`lockIfUnlocked` (:264, boolean, no result object), and every read
(`get`/`exists`/`require`/`getEntry`/`getEntries`/`getRegistered*`/
`getLockState`, manager reads) still use plain `ProcessingResult`
with no operation event. `grep` confirms no stray `toResult` remains.

## 2. Byte-identical routed line — VERIFIED

`RegistryOperationEventEmitter.emit` (emitter :51-85) builds
`LogEvent(logStatus, success, message, null, operationEvent,
stackTrace, false)` and returns `*WithoutOutput` results preserving
message/logStatus/success/data/stackTrace. `dataOutput=false` means
`LogEventRouterModule.formatEvent` (:169) never renders `getData()`,
so the routed line is identical to the pre-ur-13 `ProcessingResult`
emission (which also ran `dataOutput=false` for these results). The
only behavioral delta is `event.getData()` content — the intended
feature. Stack trace uses the same `ExceptionDiagnostics.build` as
`ProcessingResult.parseStackTrace`. Per-status gating is unchanged:
the event flows through `LogEventProcessorModule.isConsoleOutputEnabled`
/ file toggles exactly like before (WARNING denials stay gated by
`WARNING_OUT_PUT` — toggle-tested).

## 3. T-0002 / lock audit — VERIFIED

All `toOperationResult`/`rejectOperation`/`failOperation` call sites
sit either before `synchronized (MUTATION_LOCK)`/`synchronized
(REGISTRIES_LOCK)` (pre-lock arg rejection) or textually after the
synchronized block closes (DeferredResult pattern). Exception unwinding
releases the monitor before the catch runs. No `ProcessingResult`,
`LogEvent`, or emitter call occurs inside either monitor — confirmed by
reading every critical section; the in-lock bodies only fill
`DeferredResult`. `emitEvent`'s only new lock acquisition is
`OUTPUT_LOCK` inside `route()` — the identical caller-lock context the
old `ProcessingResult` constructor had. `lockIfUnlocked()` correctly
emits nothing (emitting under `REGISTRIES_LOCK` would create the
forbidden `REGISTRIES_LOCK -> OUTPUT_LOCK` edge; the enclosing
`REGISTRY_UNREGISTER` event covers the audit). No new lock-order edge.

## 4. Payload correctness — VERIFIED

- Kinds match operations 1:1 (12 enum values; `entryStateOnSuccess`
  returns ACTIVE for register/replace, REMOVED for remove, null
  otherwise — matching tombstone semantics).
- `entryId`: type FQN for TYPED_*, raw key for KEYED_*, affected
  registry id for manager ops, null for registry-wide transitions —
  consistent with the documented contract.
- `lockState`: populated only on successful REQUEST_LOCK/UNLOCK with
  the resulting state (`result.success ? lockState : null`); null
  elsewhere. `entryState` null on all failures.
- Root flagging: `detail="root-registry"` on root `registerRegistry`
  (RegistryManagerModule.java:73); root transitions keep WARNING
  security status via `applyLockTransition`/`applyUnlockedBatch`.
- Batch = single `MUTATION_BATCH` event with `detail="N operation(s)"`
  (size only on the detail string; no per-op fan-out — correct).

## 5. Secret safety — VERIFIED

`RegistryOperationEvent` carries only Strings/enums/boolean/LogStatus;
no entry object, no `char[]`, no token payload (`UNLOCK_TOKEN_ISSUED`
carries only the registry id as entryId — the token itself stays in
the returned `ProcessingResult.data`, not the event). The
`RegistryUnlockToken` object is never placed in event data.

## 6. Edge cases — VERIFIED

- Nested emission during bootstrap: `createWithRootRegistry` ->
  `registerRegistry` emits through the same pipeline; the pipeline
  stages only touch `ModuleManager.getDebuggingModule()`/
  `getFileLoggingModule()` (volatile getters, no registry recursion) —
  same exposure as every existing `ProcessingResult`, no new hazard.
  `applySeedBatch` remains the only emission-free mutation path, as
  required.
- Emitter failure: `catch (Exception)` degrades to a discarded quiet
  `errorWithoutOutput(EXCEPTION)` and still returns the honest op
  result — cannot corrupt the outcome or recurse (the report itself is
  a `*WithoutOutput` fabric, so it cannot re-enter the pipeline).
  `Error`s propagate exactly as they did from the old constructor path.
- `unregisterRegistry` root path calls `lockIfUnlocked()` inside
  `REGISTRIES_LOCK` — pre-existing manager->registry lock order,
  unchanged, and it emits nothing.

## 7. Tests — VERIFIED

`RegistryOperationEventTest` has exactly 10 tests covering: typed and
keyed success paths with full field assertions, denied-mutation
WARNING events for all six entry ops, invalid-arg ERROR events,
lock/unlock transitions incl. root token denials and WARNING root
transitions, single-event batch semantics (success + empty-batch
reject + root token denial), all four manager ops plus manager denials,
read-path silence, and the `WARNING_OUT_PUT` toggle end-to-end through
a recording sink. Meaningful, not ceremonial.

Ran:
- `mvn -B -ntp -f core/pom.xml test -Dtest='io.github.dp3510.core.registry.**,io.github.dp3510.core.tools.debugging.**,io.github.dp3510.core.interfaces.logging.**'` — **180 tests, 0 failures** (incl. the 10 new).
- Regression list `RegistryBootstrapModuleTest,ModuleManagerModuleTest,ModuleManagerRuntimeTest,SecretManagerModuleTest,TerminalModuleTest,CoreStarterSeededModulesTest,ExecutionModuleWiringTest` — **71 tests, 0 failures**.

## 8. Style / D29 — VERIFIED with nits

Public `RegistryOperationEvent`/`RegistryOperationKind` carry Javadoc;
package-private emitter uses the house comment-block style; field/
method conventions, `DeferredResult` naming, and section comments
match the module. `doclint=none` in the pom means javadoc nits cannot
fail the build.

### Non-blocking nits

1. `RegistryOperationEvent.java:27` — `{@link #getData()}` resolves
   against this class, which has no `getData()`; the intended target
   is `LogEvent.getData()`. Harmless (doclint off) but the link is
   wrong.
2. `RegistryModule.java:251` — batch `detail` size is computed from
   the caller-owned live `mutations.getMutations()` AFTER the lock is
   released; a concurrent caller-side mutation could make the reported
   count differ from the applied `ops.size()`. Cosmetic only.
3. Emitter failure path produces a *discarded* quiet EXCEPTION result —
   i.e. fully silent. Consistent with the stated contract and
   unreachable in practice (the pipeline itself never throws), but a
   `printStreamFailure`-style bypass would be more observable if this
   ever matters.
