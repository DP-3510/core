# Review — fix-07 (round 1)

- Step: fix-07 — Bound perf metric series retention (D18 RESOLVED: evict on close)
- Stage: implementation → review
- Review round: r1
- Date: 2026-12-15
- Reviewer: independent subagent reviewer
- Verdict: **APPROVED**

## Evidence inspected

- `plan/external-audit/sections/01-defect-fixes.md` — fix-07 schema + acceptance (lines 112–127)
- `plan/external-audit/sections/02-decision-points.md` — D18 RESOLVED option (a) (lines 153–163)
- `plan/external-audit/research/memory-gc-oom.md` — claim I.2 unbounded `SERIES` (lines 208–212, 235–236)
- `plan/external-audit/STATUS.md` — step table row, deviation log (fix-07 implementer note), evidence log
- Production diff: `core/src/main/java/io/github/dp3510/core/modules/perf/PerfMetricsRegistryModule.java` (uncommitted, `git diff`)
- Test diffs: `PerfMetricsRegistryModuleTest.java`, `PerfMetricsFacadeTest.java` (uncommitted)
- Read-path audit: `PerfMetricsPersistenceModule.java:133-253` (flushIfDue/flush/recordScopeClosed), `PerfStatsCommand.java:319-377`, `PerfMetricsFacade.java` (no snapshot query surface), `ExecutionMetricsRegistryModule.java:130-360` (separate ExecutionMetricSeries store — unaffected), `ExecutionTaskLogSupport.java:124-162,270-285` (task/workload scope keys + closeScope emission), `WorkloadMetricSeries.java:369-380` (close() idempotent)
- Commands run by reviewer:
  - `mvn -B -ntp -f core/pom.xml test -Dtest='PerfMetricsRegistryModuleTest,PerfMetricsFacadeTest,PerfMetricsPersistenceModuleTest'` → **Tests run: 16, Failures: 0, Errors: 0, BUILD SUCCESS** (self-produced evidence)
  - `git diff --check` → clean
  - `git status` → only expected files modified (GcControllerModule* belong to fix-06, not this review)

## Acceptance criteria check

1. **Evict on close after persistence** — `closeScope` (`PerfMetricsRegistryModule.java:421-466`): `findSeries` → `series.close()` (:433) → `PERSISTENCE.recordScopeClosed(this, scopeKey.trim())` (:443) → `SERIES.remove(scopeKey.trim(), series)` inside `SERIES_LOCK` (:457-459). Ordering preserved: `recordScopeClosed` internally calls `registry.fetchSeriesSnapshot(scopeKey)` (`PerfMetricsPersistenceModule.java:207`) which reads the still-registered series; the eviction comment at :441-442 explicitly documents the MUST-run-before constraint. The task-scope `event=scope-summary` .perf.log record is therefore written before the series leaves the map — verified against `PerfMetricsPersistenceModuleTest` (4/0/0 green in the run above).
2. **Key+value remove form** — `SERIES.remove(scopeKey.trim(), series)` uses the two-arg `Map.remove(key, value)`, so a late `recordElements`/`getOrCreateSeries` that already recreated the key keeps its fresh open series. Correct under the auto-create contract (`:646-666`).
3. **Observation seam** — package-private `int seriesCount()` at `:151-155`, reads `SERIES.size()` under `SERIES_LOCK`, matches the existing `fetchPersistence()`/`sampleTick()` quiet-internal-helper style; preferred option per spec, no public API added.
4. **Semantic change = exactly D18 option (a)** — closed scopes non-queryable: `fetchSeriesSnapshot`/`fetchAllSeriesSnapshots` report not-found for evicted keys. Read-path audit found no consumer needing a closed series post-close:
   - `flush`/`flushIfDue` iterate `fetchAllSeriesSnapshots` → only open scopes are flushed now; closed task scopes already persisted via `recordScopeClosed`, workload scopes (no `/`) never had a scope-summary record anyway — no data loss vs. the approved contract.
   - `PerfStatsCommand.printWorkloadMetricsTable` (:331) shows only live scopes — this is precisely the leak being fixed (previously every finished task stayed in the table forever).
   - `unregisterWorkloadProfile` (:254-281) iterates `SERIES` matching `workloadId`; evicted series are simply absent — still-open scopes for the workload are removed as before; returns the existing not-found error when nothing remains (test updated accordingly).
   - `PerfMetricsFacade` exposes no snapshot query surface — only record/register/unregister/closeScope delegates.
   - `ExecutionMetricsRegistryModule` keeps its own `ExecutionMetricSeries` store keyed by the same `taskScopeKey`/`workloadScopeKey` scheme — completely independent of perf `SERIES`; engine completion records unaffected.
   - `rollSeriesWindows`/`applyGcCorrelation` snapshot `SERIES.values()` per tick — evicted closed series no longer ticked (they were closed anyway; `rollWindow` on a closed series was wasted work).
   - No aggregate fold-in needed: verified there is no parent-rollup design — task scopes (`workloadRunId/taskRunId`) and workload scopes (`workloadRunId`) record independently, and `recordScopeClosed` persists the per-task summary. Implementer's documented choice is correct.
5. **PerfMetricsFacadeTest deviation — justified and correct.** The file is outside the step's declared `touches`, but the D18-approved semantic necessarily breaks its assertions (post-close `fetchSeriesSnapshot` success + `isClosed()` + `unregisterWorkloadProfile` success). The edit is minimal and faithful: snapshot captured pre-close with `assertFalse(snapshot.isClosed())` (closed-state coverage remains in `WorkloadMetricSeriesTest`), post-close assertions flipped to not-found/evicted, `unregisterWorkloadProfile("wl")` now asserts failure because the series was already evicted. Deviation is logged in STATUS.md deviation log. Accepted — leaving the test red would have been worse; the alternative (weakening assertions without semantic coverage) would lose the evict verification, which the new registry test restores.
6. **Tests deterministic + bounded-growth assertion** — `testClosedScopeSeriesAreEvictedSoSeriesCountStaysBounded` drives 300 unique `wl-run-i/task-run-i` keys (the exact `ExecutionTaskLogSupport.taskScopeKey` leak shape) + 1 workload-scope key, all open/record/close, then asserts `seriesCount()` and `fetchAllSeriesSnapshots().size()` equal exactly the 3 still-open scopes; also asserts closed-scope not-found on both read paths and that a repeated close errors. No scheduler started, no threads, no timing — fully deterministic. `testUnknownScopeAutoCreatesButCloseScopeRejectsUnknown` updated to the evict contract (`seriesCount()==0` after close).
7. **DP-3510 style / no public API break** — 4-space indent, same-line braces, `catch` on new line, UPPER/lowercase comment sections, result-variable naming, English sentences with periods, no Javadoc/Lombok/streams/lambdas added. `closeScope` signature unchanged; `LxPerfMetricsInt` contract untouched; `seriesCount()` is package-private (additive, non-API). Success message updated from the stale "stays queryable until unregistered" contract to "was closed and its series was evicted" — the old `:432`-era comment obligation from the spec is satisfied.
8. **Verification** — reviewer independently ran the required command: 16 tests, 0 failures/errors, BUILD SUCCESS. Implementer's broader evidence (perf package 104/0/0, ExecutionTaskLogSupportTest 3/0/0) is consistent with what was inspected.

## Findings

### Blocking

None.

### Non-blocking observations

1. **Concurrent double-`closeScope` on the same key** can both reach `recordScopeClosed` and emit a duplicate `event=scope-summary` line (two threads both `findSeries` the same instance; `WorkloadMetricSeries.close()` is idempotent `:369-380`). This race predates the change — the second close previously also re-recorded — and `SERIES.remove(key, series)` is idempotent, so no new hazard is introduced. Worth noting only because the eviction makes the second caller's snapshot fetch return not-found (silent skip inside `recordScopeClosed`), which is a benign degradation.
2. **Late-record auto-create on a closed key** recreates a fresh open series (pre-existing contract, unchanged). If the engine ever emits a record after `closeScope` for the same scope key, that series lives until its own close — correct per the auto-create design, and the new test's `remove(key, series)` form specifically protects it.
3. **`seriesCount()` returns `int`** while `SERIES.size()` is an `int` already — no truncation concern; seam is test-scoped by package visibility, consistent with `fetchPersistence()`.
4. The fix-06 implementer's note about a transient `PerfMetricsFacadeTest` compile break during concurrent work is consistent with the final green state observed; no action needed.

## Re-review requirement

None — APPROVED as-is. No production edits were made by this review; no commits made.
