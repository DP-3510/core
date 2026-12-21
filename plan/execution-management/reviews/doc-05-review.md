# DOC-05 review — performance/ scaffold + index + arguments

- Step: DOC-05 (docs), stage: implementation review, round 1
- Date: 2026-12-15
- Reviewer: reviewer-subagent (independent)
- Verdict: **APPROVED**

## Evidence inspected

- `git status`/`git log`: HEAD = `295d4cd` on `2.0.0-beta-01`, **no commits** by
  this step. DOC-05 footprint = untracked `docs/2.0.0/performance/README.md`
  (index content), untracked `docs/2.0.0/arguments/perf-module/README.md`,
  untracked `docs/2.0.0/usage/performance-tuning.md`, plus edits inside already
  staged/untracked index files (`docs/2.0.0/README.md`, `usage/README.md`,
  `arguments/README.md`). The 7 PERF-11 feature pages under
  `docs/2.0.0/performance/` are untracked and were NOT re-authored by DOC-05
  (PERF-11 review r1 APPROVED already covers them).
- Files read in full: `docs/2.0.0/performance/README.md` (50 lines),
  `docs/2.0.0/arguments/perf-module/README.md` (88 lines),
  `docs/2.0.0/usage/performance-tuning.md` (65 lines),
  `docs/2.0.0/README.md` doc-map row (line 51), `usage/README.md` row (line 12),
  `arguments/README.md` "Performance tuning configuration" section (lines
  ~133-216).
- Plan inputs: `sections/16-docs.md` DOC-05 block (lines 195-205), STATUS.md
  DOC-05 row + implementer notes, PERF-11 boundary note ("PERF-11 = feature-page
  content, DOC-05 = index/scaffold/placement").

## Independent verification (evidence produced by reviewer)

- **Link check re-run**: own python script over all md files under
  `docs/2.0.0` → **184 files, 0 broken relative targets** — reproduces the
  implementer's claim exactly.
- **35-file count**: `ls arguments/perf-module/*.md | grep -v README | wc -l`
  → **35**; README table rows counted per group = 4+6+6+7+7+5 = **35**, names
  identical to `arguments/README.md` "Performance tuning configuration"
  tables (CPU/worker, Memory thresholds & pressure, Cleanup policy, GC policy,
  Adaptive policy engine, Monitoring / metrics persistence — same six group
  headers and same variable order).
- **Command claims**: `$ gc` registered at
  `core/.../setters/CommandSetterModule.java:85` → `GcCommand`, which calls
  `System.gc()` unconditionally (GcCommand.java:24) — "unconditional override"
  claim accurate. `$ prf-stats` at CommandSetterModule.java:119 →
  `PerfStatsCommand`, which prints "Perf module" (line 143) and "Workload
  metrics" (lines 327-372) sections — usage-page claim accurate.
- **Defaults in usage page** cross-checked vs `arguments/README.md`:
  MAX_REAL_CORES=0, RESERVED_CORES=0, MAX_WORKER_THREADS=0, HEAP_WARNING=75 /
  HEAP_CRITICAL=90, GC_MONITOR_ENABLED=true, GC_AUTO_REQUEST_ENABLED=false,
  ADAPTIVE_ENABLED=false — all match.
- **Boundary respected**: `performance/README.md` is index/descriptions only —
  intro paragraph + 8-row pages table with one-line "Covers" summaries +
  pointer sections; zero policy/behavior detail authored. `arguments/perf-
  module/README.md` is a pure directory index deferring types/defaults/gates
  to `arguments/README.md` (no duplicated tables → no drift). 
  `usage/performance-tuning.md` is a pointer/quickstart. PERF-11 feature-page
  content untouched.
- **Index rows**: `docs/2.0.0/README.md:51` "Performance module" row has the
  quick-path link to `usage/performance-tuning.md` and the skeleton marker is
  gone (execution/ row at :50 correctly retains its DOC-04 skeleton mark —
  DOC-04 is still under review). `usage/README.md:12` gained the
  performance-tuning row. `arguments/README.md:140` gained the
  `perf-module/README.md` directory-index pointer. Root repo `README.md`
  verified to contain no per-section doc-map row needing an update (only
  `tools/performance` monitor prose) — implementer's "nothing owed" claim holds.

## Findings

Blocking: none.

Non-blocking observations:

1. `arguments/perf-module/README.md` is the **first** directory-level README
   inside `arguments/` (all sibling group dirs — clients/, debugging/,
   execution/, file-logging/, main/, network/, performance/, secrets/, vault/ —
   have none; `arguments/README.md` is the sole canonical index). This is an
   anomaly vs. local convention, but it was explicitly assigned by DOC-05's
   goal/"arguments enumeration" scope and is kept a pure index consistent with
   arguments conventions. Acceptable; DOC-08's sweep may want to confirm no
   other group dir gets an inconsistent treatment.
2. `usage/performance-tuning.md` line 22 comment `# 0 = derive from the
   ceilings above` for `PERF_MAX_WORKER_THREADS=0` — plausible and consistent
   with the var's `0` default semantics, but the derivation wording is the one
   claim not byte-verified against `PerformanceTuningModuleBuilder` in this
   pass (PERF-11 already cross-checked all 35 vars vs builder fields/defaults;
   risk minimal).

## Re-review requirement

None — all acceptance criteria satisfied on round-1 evidence.
