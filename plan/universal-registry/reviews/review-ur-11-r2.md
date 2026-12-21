# Review ur-11 r2 — LogOutputModule pipeline rewire (fix cycle)

**Verdict: APPROVED**

Scope: re-verify F1 (console-sink failure silently swallowed), F2
(stale concurrency-model.md re OUTPUT_LOCK), and the claimed nits
after the fix cycle on `dev`.

## F1 — console-sink failure now reported, file sink still writes — FIXED

`LogOutputModule.dispatchLocked`
(`core/src/main/java/io/github/dp3510/core/tools/debugging/LogOutputModule.java:235-264`):

- Console write (`SINK.print(output, errorStream)`, :241-249) is now
  wrapped in try/catch mirroring the file-sink block; the catch calls
  `printStreamFailure("Console sink failed while writing the log
  line: ...")` — the dedicated reporter bypass, so no
  `ProcessingResult` is constructed inside `OUTPUT_LOCK` (deadlock
  rule preserved; `printStreamFailure` itself is fully guarded,
  :103-120, and cannot recurse — `STREAM_FAILURE_REPORT_GUARD` +
  queue + daemon reporter thread).
- Ordering confirmed: console write (:241-249) precedes the file-sink
  write (:251-263) inside the same `OUTPUT_LOCK` hold
  (`print(...)` :272-276, `LogEventRouterModule.route()` :128-143).
  The catch is local to the console block, so a console failure
  falls through and the file sink still receives the line.
- The flattened `print(output, errorStream, logStatus, consoleOutput)`
  path shares `dispatchLocked`, so it gets the same contract — claim
  verified.
- Registered-route sinks in `route()` (:131-142) were already
  individually guarded → `printStreamFailure`; unchanged and correct.

## F2 — concurrency-model.md updated — FIXED

`plan/universal-registry/research/concurrency-model.md`:

- §5 (:174-178): new bullet records `OUTPUT_LOCK -> ROUTES_LOCK`,
  taken only inside `LogEventRouterModule.route()` for the
  route-table snapshot; `ROUTES_LOCK` is a leaf; no cycle.
- §9 (:340-346): the edge is added to the lock-order analysis with
  file:line pointers (`LogEventRouterModule.java:128-143,:215-219`),
  and :365-367 repeats it in the no-cycle conclusion. The stale
  "OUTPUT_LOCK acquires no lock" claim is gone; §7 row (:260) and
  §10 T-0002 remain consistent (ROUTES_LOCK stays in the leaf list
  at :336 — correct, since "leaf" means no further lock acquired
  inside, which holds: `registerRoute`/`unregisterRoute` take
  `ROUTES_LOCK` alone and build results after release).

## Nits

- `LogEvent.java:19` javadoc retargeted to
  `{@link ProcessingResult#getLog()}` — verified.
- `unregisterInterceptor` success-when-absent nit
  (`LogEventPipelineModule.java:75-89`) is unchanged — still returns
  success when the instance was not registered and the message omits
  the interceptor id. Non-blocking per r1; noted for the record.
- `// VARIABLES` marker present in `LogEventPipelineModule` (:35).

## Regression test — non-vacuous

`ProcessingResultEventPipelineTest.testConsoleSinkFailureIsReportedAndFileSinkStillWrites`
(:175-207): installs `ThrowingSink` as console `SINK` (both overloads
throw, :339-357) plus a `RecordingSink` file sink, captures `System.err`,
and asserts (a) the file sink received the line with
`LogStatus.MESSAGE`, and (b) the async reporter printed a
"Console sink failed" report (polled up to 10 s, :270-283).

Pre-fix this fails on both assertions: the unguarded `SINK.print`
threw inside `OUTPUT_LOCK`, `route()`'s catch returned
`errorWithoutOutput` (quiet — emits nothing), so the file-sink write
was skipped AND no failure report existed. Non-vacuous.

## Residual silent-loss audit

- All sink writes (console, file, each registered route) are now
  guarded and reported through `printStreamFailure`; the reporter
  thread writes `System.err` with its own try/catch and a
  ThreadLocal recursion guard — the only remaining loss is
  `System.err` itself being broken, which is inherent.
- Observation (non-blocking): `route()`'s outer catch (:147-149)
  returns `errorWithoutOutput`, which is quiet by design. A failure
  in `formatEvent`/`fetchAdditionalSinks` (outside the sink guards)
  would drop the event with no report — same silent class as F1 but
  for pipeline-internal failures, not sink I/O. `createdAt` is
  non-null and `Output.format`/`DebuggingModule` paths are the same
  code that ran pre-pipeline, so the practical risk is minimal; the
  quiet-fabric contract is pinned, so this is consistent with the
  approved design.
- `ProcessingResult.emitLogEvent()` (:303-307) ignores the
  `emitEvent` result — safe because all stage results are quiet
  fabrics and every failure path inside the pipeline is either
  reported via `printStreamFailure` or returns a quiet error.

## Commands run

- `mvn -B -ntp -f core/pom.xml test
  -Dtest='io.github.dp3510.core.tools.debugging.**'` —
  **144 tests, 0 failures, 0 errors, 0 skipped** (BUILD SUCCESS).
  `ProcessingResultEventPipelineTest`: 9/9 green including the new
  regression test.

## Files reviewed

- `core/src/main/java/io/github/dp3510/core/tools/debugging/LogOutputModule.java`
- `core/src/main/java/io/github/dp3510/core/tools/debugging/LogEventRouterModule.java`
- `core/src/main/java/io/github/dp3510/core/tools/debugging/LogEventPipelineModule.java`
- `core/src/main/java/io/github/dp3510/core/tools/debugging/LogEvent.java`
- `core/src/main/java/io/github/dp3510/core/tools/debugging/ProcessingResult.java` (:115-140, :270-308)
- `core/src/test/java/io/github/dp3510/core/tools/debugging/ProcessingResultEventPipelineTest.java`
- `plan/universal-registry/research/concurrency-model.md` §5/§7/§9/§10
- `plan/universal-registry/reviews/review-ur-11.md` (r1 findings)
