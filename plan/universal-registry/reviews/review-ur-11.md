# Review — ur-11 (ProcessingResult emission through the log event pipeline)

**Verdict: CHANGES-NEEDED** — the rewire itself is correct and
byte-identical (verified line-by-line against `HEAD`), all lock and
recursion invariants hold, and the test suite is green. Two small
required fixes: (F1) a console/primary-sink write failure is now
swallowed *silently* — the ur-10 router contract requires sink failures
to go through `printStreamFailure`, and today they produce no report at
all and also skip the file-sink write; (F2) the pinned concurrency model
(`research/concurrency-model.md` §5/§9) still claims "`OUTPUT_LOCK`
itself acquires no lock at all" — ur-11 adds an `OUTPUT_LOCK →
ROUTES_LOCK` edge that is safe (ROUTES_LOCK is a leaf) but must be
recorded.

## 1. Emit-path correctness (diff vs `HEAD`)

Old path (`git show HEAD:.../ProcessingResult.java`): constructor →
`tryOutPut()`/`tryOutPutWithStackTrace()` → per-status
`isOutPutEnabled() || isFileOutPutEnabled()` gate → `printOutput()`
builds `getLog()` + raw stackTrace + `\n\t`-indented
`Output.format("data", ...)` block → `LogOutputModule.print(out,
errStream, logStatus, isOutPutEnabled())`.

New path: constructor → `emitLogEvent()` → `LogEvent` (same
`createdAt` instance, `logStatus`, `success`, `message`, `data`,
`stackTrace`, `dataOutput`; `callerContext=null` — the old line never
carried one) → `LogOutputModule.emitEvent` → pipeline
(intercept → process → route) → `LogEventRouterModule.formatEvent` +
`dispatchLocked`.

Verified equivalent:

- **Timestamp**: event is built with `this.createdAt` (ProcessingResult
  :304), not generation-time `now()` — byte-identical, no ms drift.
  `ProcessingResultEventPipelineTest:190` asserts `getCreatedAt()`
  equality through an interceptor.
- **Format builder**: `formatEvent` (router :156-175) is a faithful port
  — same `String.format("[%s] [%s]\t%s\t%s", ...)`, same
  `minusHours(TOGGLE_TIME_HOURS)`, same ANSI prefix switch (identical
  constants), stackTrace appended raw, data block `"\n\t"` +
  `replace("\n","\n\t")`. `getLog()`/`logBuilder()` retained unchanged
  for the lazy `getLog()` API; the test asserts routed line ==
  `result.getLog()` byte-for-byte (:61).
- **Stack-trace split**: old code ran exactly one of
  `tryOutPut`/`tryOutPutWithStackTrace`; new single event appends
  `stackTrace` when non-null — same single line, same order
  (header → stackTrace → data block).
- **Error-stream derivation**: `isErrorStream` = ERROR/EXCEPTION/
  SECURITY — identical to old inline condition. Test :67-90 covers all
  four statuses.
- **Gating**: processor `process()` (:34-36) reproduces the old
  `!console && !file → return` early-exit exactly
  (`isConsoleOutputEnabled`/`isFileOutputEnabled` are the same toggle
  reads, now `public static` and shared with the router's console-route
  re-check — the emit/no-emit and console-route decisions cannot
  disagree). File sink self-gating (`FileLogSinkModule` :86,:160-165)
  unchanged — `dispatchLocked` is a verbatim extraction of the old
  `print()` body.
- **`dispatchLocked`/`getOutputLock`**: package-private, router is
  same-package. Flattened `print(...)` overloads delegate to
  `dispatchLocked` under `OUTPUT_LOCK` — identical semantics for
  pre-formatted callers (progress lines, `printCommandOutput`).

## 2. T-0002 / lock audit

- Lock order inside `route()`: `OUTPUT_LOCK` → `ROUTES_LOCK`
  (`fetchAdditionalSinks` snapshot, :131/:215). `registerRoute`/
  `unregisterRoute` take `ROUTES_LOCK` only and build their
  `ProcessingResult` *after* release (:80-84) — `ROUTES_LOCK` is a leaf,
  no cycle possible. **But** this makes `concurrency-model.md` §9's
  "`OUTPUT_LOCK` itself acquires no lock at all" stale — see F2.
- No `ProcessingResult` is constructed while `OUTPUT_LOCK` or
  `ROUTES_LOCK` is held: `route()`'s results are built at :145/:148,
  outside the `synchronized` block (:128-143); `registerRoute`/
  `unregisterRoute` likewise. `dispatchLocked` only queues
  `printStreamFailure` (queue + `FAILURE_REPORTER_LOCK` leaf) — same as
  before.
- Interceptor chain is `CopyOnWriteArrayList` — `emit()` iterates
  lock-free; registration from any thread is safe. Chain order =
  registration order (:105-117), matching the ur-10 pinned semantics
  (`getInterceptorId` is identity, not ordering).
- `SINK`/`FILE_SINK` volatile swaps vs in-flight print — unchanged
  accepted edge (concurrency-model §11).

## 3. Recursion safety

Every pipeline-internal result uses `*WithoutOutput` fabrics:
generator (:32,:35), processor (:32,:36,:38,:41), router
(:75-148), pipeline itself (:61-158), `emitRaw` (:151-158). The
`outputSuppressed` early-return (:124-125) keeps `*WithoutOutput`
producers out before event construction. `emit()`'s catch-all returns
quiet — a throwing interceptor drops the event (safe direction;
contract violation by the interceptor, producer unaffected). A custom
interceptor/sink that itself constructs an *emitting* `ProcessingResult`
would re-enter the pipeline — forbidden by the
`LxLogInterceptorInt` Javadoc contract; same pre-existing hazard class
as a sink emitting under `OUTPUT_LOCK` (reentrant monitor → recursion,
not deadlock). No new exposure.

## 4. Suppression semantics — deviation #2: ACCEPTABLE

Events are now generated (one `LogEvent` allocation) even when both
channel toggles are off, so interceptors observe policy-suppressed
events. This is *correct* pipeline semantics: interception precedes
processing, and suppression is the processor's policy decision — the
ur-10 contracts pin exactly this order. With zero registered
interceptors (the default) the only cost is the allocation; routed
output is identical (processor suppresses before routing). Accepted.

## 5. Bypass channels — all intact

- `printStreamFailure` reporter: untouched — queue + dedicated daemon
  thread, no application lock, ThreadLocal guard.
- `RuntimeDegradedModeModule`: `errorWithoutOutput` + direct
  `System.err.println(EMERGENCY_OUT_OF_MEMORY_LINE)` FORBIDDEN row —
  untouched.
- `FileLoggingControllerModule`: lifecycle controller, emits ordinary
  results through the pipeline exactly as before; `LIFECYCLE_LOCK`
  leaf discipline kept.
- Task-log sessions: own writer under `TASK_LOG_LOCK`, records return
  `successWithoutOutput`/quiet fabrics — never travel the pipeline.
- Flattened `print()`/`printCommandOutput`: unchanged direct path.

## 6. Async file sink (ki-14)

`dispatchLocked` → `FILE_SINK.print(out, err, status)` is the identical
call the old `print()` made; `AsyncFileLogSinkModule` enqueue/
backpressure/close-drain code untouched. Ordering preserved (single
FIFO queue, writes still serialized under `OUTPUT_LOCK`).

## 7. Interceptor chain contract

Registration order = chain order ✓; `unregisterInterceptor` removes by
instance (CopyOnWriteArrayList) ✓; interceptor error *result* drops the
event before processing ✓ (pipeline :109-110); `null`/missing event
data also drops ✓. A *thrown* exception kills the chain and drops the
event via `emit()`'s catch — acceptable (contract says interceptors must
not throw; drop is the safe failure direction). Nit: unregister reports
success even when nothing was registered and omits the id from the
message.

## 8. Tests

14 new tests (6 `LogEventPipelineModuleTest` + 8
`ProcessingResultEventPipelineTest`) are meaningful: byte-identity vs
`getLog()`, all-status error-stream matrix, `dataOutput` suffix,
console-off/file-only delivery, quiet fabrics, throwing-sink bypass,
interceptor observation with `createdAt`, registration order, drop,
replacement, processor suppress/pass. Ran
`mvn -B -ntp -f core/pom.xml test -Dtest='io.github.dp3510.core.tools.debugging.**'`:
**143 tests, 0 failures, 0 errors** (incl. audit 38,
FileLoggingIntegrationTest 29, TerminalSessionCaptureDeadlockTest).

## 9. Cold-start / bootstrap

`LogOutputModule` ctor wires generator+processor+router; no
`ProcessingResult` is built during construction, so bootstrap cannot
recurse. `ModuleManager.getDebuggingModule()`/`getFileLoggingModule()`
null-fallbacks (`new DebuggingModule()`/`new FileLoggingModule()`)
mirror the old `fetch*` helpers exactly. Spot-checked format
equivalence manually (section 1) — identical.

## 10. Style / T-0002 / D29

4-space indent, same-line braces, `catch`/`else` on new line, section
comments, `*Result` naming, kebab-case ids, `ProcessingResult` returns —
all consistent. `ProcessingResult` gained a class Javadoc (ur-10 SPI
precedent). Nit: `LogEventPipelineModule` lacks the `// VARIABLES`
member marker used elsewhere.

## Required fixes

- **F1 (contract deviation — deviation #1 ruled NOT fully acceptable):**
  `LogOutputModule.dispatchLocked` :241-242 calls `SINK.print`
  unguarded. A primary/console sink failure now propagates to
  `route()`'s catch and is swallowed by `errorWithoutOutput` — **no
  `printStreamFailure` report at all**, and the `FILE_SINK` write is
  skipped. `LxLogRouterInt`/`LxLoggerInt` pin: "sink failures are
  reported through the stream-failure reporter path
  (`printStreamFailure`), not thrown back." Wrap the console write in
  try/catch → `printStreamFailure("Console sink failed ...")`, mirroring
  the file-sink block (reporter call inside `OUTPUT_LOCK` is already the
  established pattern). This also upgrades the flattened `print()` path
  to the same contract. *Ruling:* not propagating to the producer is
  correct; silent loss is not.
- **F2 (stale pinned doc):** update
  `plan/universal-registry/research/concurrency-model.md` §5/§9 —
  record the new `OUTPUT_LOCK → ROUTES_LOCK` edge (ROUTES_LOCK leaf;
  taken only for the route-table snapshot inside `route()`), replacing
  the now-false "OUTPUT_LOCK acquires no lock at all".

## Non-blocking nits

- `LogEvent.java:19` Javadoc `{@link ProcessingResult#printOutput}`
  references the removed method — retarget or drop the link.
- `unregisterInterceptor` (:75-89): returns success when the instance
  was not registered and the message omits the interceptor id.
- `LogEventPipelineModule`: add `// VARIABLES` section marker for
  consistency.
- Deviation #3 (registerRoute = additional targets alongside built-in
  fan-out): ACCEPTABLE — matches the contract's routeKey→sink binding
  model; built-in console/file remain the router's default route set.

## Files/commands

- Read: `ProcessingResult.java`, `LogOutputModule.java`,
  `LogEvent{,Pipeline,Processor,Router,Generator}Module.java`,
  `interfaces/logging/LxLog*Int.java`, `Console/File/AsyncFileLogSink`,
  `TaskLogSessionControllerModule`, spec `01-architecture-plan.md`
  ur-11, `review-ur-10-r2.md`, `concurrency-model.md` §5/§9/§10,
  `log-channel-inventory.md`; `git show HEAD:` of both rewired files.
- Ran: `mvn -B -ntp -f core/pom.xml test
  -Dtest='io.github.dp3510.core.tools.debugging.**'` — green.
