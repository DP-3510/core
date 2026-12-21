# Review — hard-H (perf residuals: bounded scheduler drain, GC throttle monotonic clock, RSS operator surface)

**Reviewer:** independent subagent
**Date:** 2026-12-16
**Branch:** `dev`
**Scope:** `MemoryManagerModule.stop` / `GcControllerModule.stop` bounded
drain, `GcControllerModule.evaluateGcRequest` nanoTime migration,
`PerfSample.processRssBytes` / `PerformanceMetrics.PROCESS_RSS_BYTES`
operator surface (footer, `$ perf-stats`, persisted line), tests, docs.

## Verdict: APPROVED (with one corrected violation)

All three claimed items verified in the working-tree diff. The frozen-doc
violation was confirmed and **reverted by the reviewer** (see below); the
RSS surface is now documented in the evergreen tree instead.

## Actions taken by reviewer

- **`git checkout -- docs/2.0.0/components/PerformanceMonitorModule.md
  docs/2.0.0/performance/metrics-and-persistence.md`** — reverted. Both
  files were the only `docs/2.0.0/` changes in the working tree
  (`git status docs/2.0.0/` now clean; `git diff docs/2.0.0/` empty).
  Confirmed via `git status` + STATUS.md that hard-H was the only lane
  touching them; hard-G's STATUS entry explicitly documents the same
  "docs/2.0.0/ frozen per DOCUMENTATION_STANDARDS" convention, so this
  was a real violation of the doc-08 rule, not a convention difference.
- **Applied the same content to the evergreen pages** (trivial mirror
  edits, so the field documentation is not lost):
  - `docs/core/performance/metrics-and-persistence.md` — PerfSample
    field list gained process RSS, `[perf-metrics]` line format gained
    `processRssMB=`, prf-stats section gained "process RSS", footer
    bullet gained `[rss …]`.
  - `docs/core/performance/PerformanceMonitorModule.md` — System field
    table gained `PROCESS_RSS_BYTES` + `-1`/`n/a` note, footer example
    line now shows `[alloc 4.2M/s] [direct 12M] [rss 1.8G]`.
- No source files edited; no commits.

## Findings

### 1. Bounded scheduler drain — correct, mirrors hard-C exactly

`MemoryManagerModule.java:~554-589` and `GcControllerModule.java:~352-387`
implement `shutdown()` → `awaitTermination(1000 ms)` → WARNING +
`shutdownNow()` → second bounded `awaitTermination(1000 ms)`;
`InterruptedException` restores the interrupt flag and forces
`shutdownNow` (returns `false`). This is byte-for-byte the same semantics
as `PerformanceMonitorModule.awaitSchedulerTermination` /
`ExecutionWorkerPoolModule.shutdown` (hard-C). Both `stop()` call sites
swap bare `schedulerSnapshot.shutdown()` for the helper
(MemoryManagerModule:~162, GcControllerModule:~173). Constants
`SCHEDULER_SHUTDOWN_DRAIN_MS` / `SCHEDULER_SHUTDOWN_FORCE_AWAIT_MS` =
1000 ms match the hard-C values. Helper is `private`, returns
`ProcessingResult` via logging constructors, wrapped in try/catch —
house style holds. INFO only: the helpers duplicate the same ~35 lines in
three modules now; a shared utility could be a future refactor, but the
per-module duplication matches the established pattern and is acceptable.

### 2. nanoTime throttle — correct, sentinel handled

`GcControllerModule.java`:

- `System.currentTimeMillis()` fully removed from `evaluateGcRequest`;
  `nowNanos = System.nanoTime()` at :214. Grep confirms no
  `currentTimeMillis`/`Millis`-bookkeeping remains (remaining `Millis`
  identifiers are unrelated: `fetchPauseWarningThresholdMillis`,
  `awaitTermination` param name).
- `ALLOWED_REQUEST_TIMES_MILLIS` → `ALLOWED_REQUEST_TIMES_NANOS` (field,
  constructor init, all uses in the deque drain/size/add sites) — rename
  complete, no stale references.
- `lastAllowedRequestTimeMillis` → `lastAllowedRequestTimeNanos`, init
  `NO_ALLOWED_REQUEST_RECORDED = Long.MIN_VALUE` (:54, :100).
- Sentinel guard correct: cooldown check
  `lastAllowedRequestTimeNanos != NO_ALLOWED_REQUEST_RECORDED` before
  subtraction — so the sentinel can never produce a spurious
  `nowNanos - MIN_VALUE` overflow comparison. Subtraction-based window
  comparisons (`nowNanos - peek > windowNanos`) are wraparound-safe
  within nanoTime's ~292-year range.
- `TimeUnit.MILLISECONDS.toNanos` on both cooldown and window — saturates
  on overflow, so extreme config values cannot wrap the comparisons.
- Deny messages still report the ms config values (`cooldownMs`,
  `windowMs`) — operator-facing units unchanged. Correct.
- New public getter `getLastAllowedRequestTimeNanos()` (:112) mirrors the
  hard-A getter convention for testability.
- Residual nit (INFO, not a defect): if `System.nanoTime()` ever returned
  exactly `Long.MIN_VALUE` after a recorded allow, the cooldown check
  would treat it as unrecorded for one tick — a ~1-in-2^64 event, and the
  sentinel choice is documented in the field comment. Acceptable.

### 3. RSS operator surface — correct, -1 convention consistent

- Footer: `PerformanceLineBuilderModule.buildLineSegments` adds
  ` [rss <bytes>]` after `[direct …]` (:110-113) via `formatBytesText`,
  which returns `"n/a"` for `bytes < 0` (:196-200). -1 → `n/a`. ✔
- `$ perf-stats` one-shot System section: `PROCESS_RSS_BYTES` formatted
  via the command's own `formatBytesText` (`PerfStatsCommand.java:111`),
  -1 → `n/a`. Registry LATEST_SAMPLE row `PROCESS_RSS` (:226) same
  formatter. ✔
- Persisted line: `PerfMetricsPersistenceModule.buildSampleLine` appends
  `processRssMB=` via `toMegabytes`, which returns `UNAVAILABLE = "-1"`
  for `bytes < 0` (:579-591) — consistent with every other field on the
  same line. ✔ (STATUS said "-1 per the line's UNAVAILABLE convention" —
  accurate.)
- Field/capture plumbing (`PerfSample.processRssBytes`,
  `PerformanceMetrics.PROCESS_RSS_BYTES`, `captureProcessRssBytes`
  instanceof-guarded returning `UNAVAILABLE_BYTES`) was hard-C's approved
  work; hard-H only added the render sites — verified the diff hunks
  match that split.

### 4. Tests — deterministic

- `MemoryManagerModuleTest.testStopInterruptsHungSamplerTickAndDrainsScheduler`:
  `BlockingCaptureModule` parks `captureSample()` on a `CountDownLatch`
  until `shutdownNow` interrupts; asserts `stop()` bounded (<15 s, actual
  bound ~2 s) and thread count returns to baseline within 5 s. Latch-based,
  no sleeps-as-synchronization; generous timeouts. Deterministic.
- `GcControllerModuleTest.testAllowedRequestRecordsMonotonicTimestampOnlyOnAllow`:
  asserts sentinel → recorded nanoTime within a 1-day window of
  `System.nanoTime()`, untouched on deny. Deterministic.
- `PerformanceLineBuilderModuleTest`: ` [rss ` assertion + new
  `testProcessRssSegmentRendersFormattedBytesAndNotAvailable` covering
  `3M` and `n/a`. Deterministic (reflection `setMetricField` on the
  immutable snapshot — pre-existing test seam).
- `PerfStatsCommandTest`: `PROCESS_RSS_BYTES` one-shot assertion +
  `PROCESS_RSS ` (trailing space) registry-row assertion — correctly
  disambiguated from the longer key. Deterministic.
- `PerfMetricsPersistenceModuleTest`: `processRssMB=` in flushed
  `[perf-metrics]` line. Deterministic.

## Verification

- `mvn -B -ntp -f core/pom.xml test -Dtest='*Memory*,*Gc*,*Perf*,*Performance*'`
  → BUILD SUCCESS, **145 tests, 0 failures**.
- `mvn -B -ntp -f core/pom.xml test` (full) → BUILD SUCCESS,
  **Tests run: 1214, Failures: 0, Errors: 0, Skipped: 0** (46.5 s, first
  attempt — no sibling flake).
- `bash tools/docs/check-docs.sh` → **GREEN** (485 files, markdownlint 0
  issues, links OK, mermaid OK, freshness OK) — run after the reverts and
  the evergreen doc edits.

## Frozen-tree adjudication detail

`git status` before revert showed exactly two modified files under
`docs/2.0.0/` (`components/PerformanceMonitorModule.md`,
`performance/metrics-and-persistence.md`) — matching STATUS.md's "2 docs
pages" claim; no other 2.0.0 files were touched by hard-H. The diffs were
purely additive documentation of the new fields (no removals), i.e. the
content was accurate — the violation was location-only. The identical
edits were ported verbatim-adapted to the evergreen
`docs/core/performance/` pages, which are the correct living location
(per hard-G's documented convention and `docs/MIGRATION_MAP.md` split).
