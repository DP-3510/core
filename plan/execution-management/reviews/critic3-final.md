# Critic 3 — FINAL SWEEP (light consistency verification)

- Lens: final internal-consistency sweep (dependency graph, contract identity, naming, step-table integrity, stale text) after 3 revision rounds.
- Plan version: `plan/execution-management/` as of 2026-12-15 (STATUS.md "critic round 2" state, all planner revision rounds applied).
- Method: mechanical extraction — parsed all 93 STATUS.md step rows, all `depends_on:` lists in `sections/*.md`, expanded ranges, checked referent existence, ran DFS cycle detection, grepped for stale ids/names.

## Verdict: CHANGES

One blocking leftover remains — a single bare pre-split step id that the sweep was explicitly chartered to catch. Everything else verifies clean.

## Check results

### 1. Dependency graph — FAIL (one stale id; graph itself acyclic)

- **93 step rows parsed, zero duplicate ids.** Every `depends_on: [...]` list in `sections/*.md` resolves to existing step rows (the only scanner artifacts were cosmetic range shorthand `SDK-02..SDK-06`, which correctly denotes SDK-02/03/04/05/06 — all exist).
- **Acyclic: confirmed.** DFS over the STATUS.md dependency edges (deps extracted only from the `depends`/`depends_on` clauses, not prose mentions) yields **no cycles**. The known C1 cycle `FND-01→NMT-01→AUD-02→FND-08→FND-02b→FND-01` is broken: FND-01 now depends only on `[REN-08]` (NMT-01 edge removed, STATUS.md:130, deviation log :186). FND-08/FND-08b are correctly oriented one-way (08b→08, no back-edge). PERF-10→EXE-11 and LOG-06→PERF-10 do not close a loop (EXE-11 does not depend on PERF-10; PERF-10 does not depend on LOG-06).
- **FAIL — bare pre-split id remains:** `sections/06-execution-config-modules.md:84` — "`[ASSUMPTION]` post-rename keeps this lazy-init pattern (**FND-02** ModuleManagerModule)." `FND-02` no longer exists (split into FND-02a/FND-02b); the ModuleManagerModule registry-core work is **FND-02b**. Required fix: change `FND-02` → `FND-02b`.

### 2. Contract identity — PASS

- `LxPerformanceConstraintsInt` canonically defined in `sections/07` §2 and consumed identically in 04/05/06: exactly four getters, `0`=unconstrained; `PerformanceConstraintsModule` impl registered via PERF-03; resolver `ConfigurationResolverInt.resolve` takes it as an **explicit param** and never reads ModuleManager (sections/04:165, :182, :205, :415); worker pool re-reads **live via `ModuleManager.requireModule` at `acquirePermit`**, tighten-only, absent→`UnconstrainedPerformanceConstraintsModule` sentinel (sections/04:208, sections/05:73). Consistent across EXE-05/EXE-07/PERF-02/PERF-03/PERF-10/LOG-06 rows.
- `LxWorkloadContextInt`/`LxExecutionContextInt` hierarchy present with `getWorkloadCancellationToken()` documented including the covariant-override semantics (sections/04:96, :118).
- `checkpoint(String location)` boolean hot-path method on `LxCancellationTokenInt` (sections/05:90–95).
- Internal engine SPI correctly placed in `execution/spi/` **without** `Lx` prefix (ExecutionStrategyInt, TaskSchedulerInt, WorkerPoolInt, ExecutionSchedulerInt, LifecycleControllerInt, CycleControllerInt, ConfigurationResolverInt, DatasetPartitionerInt, BatchDistributorInt) because signatures reference internal models; consumer contracts stay `Lx...Int` in `interfaces/` (sections/04:12–13, :222; sections/05:24).

### 3. Naming — PASS

- New-module names follow the binding §2a decision: `ExecutionModule` (EXE-15/16/17), `PerformanceTuningModule`/`PerformanceTuningModuleBuilder` + `PerfCoordinatorModule` umbrella (PERF-01/03). `ExecutionConfigurations`/`PerfModuleConfigurations` appear in sections only inside the sections/02 rename mapping table (:132–133) — legitimate old→new documentation, not live usage.
- Command-naming doc has a single owner: NMT-01 creates `docs/<version>/conventions/command-naming.md`; FND-10 links-only, REN-07 explicitly excludes it, DOC-03/NMT-02/DOC-02 consume it. No duplicate-creation path found.

### 4. Step table integrity — PASS

- EXE-18 row exists (STATUS.md:167) with full deps `[EXE-12, FND-04b, NMT-01]`; NMT-02 depends on it for command-status flips.
- 93 rows = PLAN.md "93 steps total" claim. Stage values are only `implementation`/`tests`/`docs`/`expl` — sane.

### 5. Leftover stale text — FAIL (same single hit as check 1)

- `sections/06-execution-config-modules.md:84` — bare `FND-02` (see check 1).
- No `NTW-`, `RENAME-`, `MOD-`, wildcard `depends_on *`, or bare `FND-04`/`FND-06`/`FND-09`/`FND-08`-vs-`08b` confusion found in sections or STATUS step rows. (`FND-*` prefix-family prose in sections/01:152, 07:16, 07:160 and "depends_on EXE-11"-style narrative mentions are descriptive, not dependency declarations — see non-blocking.)

## Blocking findings

1. **sections/06-execution-config-modules.md:84** — replace bare `FND-02` with `FND-02b` (ModuleManagerModule is FND-02b's scope). One-word fix; required because check 1/5 explicitly forbid remaining bare pre-split ids and an implementer resolving the reference finds no such step.

## Non-blocking nits (fix opportunistically, do not gate)

- **STATUS.md FND-10 row (:144)** — shorthand `depends FND-04b..FND-09b+NMT-01` is a malformed range: literal expansion yields nonexistent `FND-5b`/`FND-7b` and drops unsplit `FND-05`/`FND-07`. The authoritative `sections/01-foundation-module-orientation.md:491` block has the correct explicit list `[FND-04b, FND-05, FND-06b, FND-07, FND-08b, FND-09a, FND-09b, NMT-01]`; consider mirroring it verbatim in STATUS for grep-ability.
- **PLAN.md:55 (§7 Data contracts)** — still names `ExecutionConfigurations` clamps and `PerfModuleConfigurations` env surface; post-rename names are `ExecutionModule` and `PerformanceTuningModule`. Summary-doc staleness only; sections are canonical.
- **Wildcard/prefix prose** — `FND-*` family references (sections/01:152, 07:16, 07:160) and narrative "depends on EXE-11"/"depends_on EXE-07, EXE-11" mentions outside step blocks are acceptable shorthand but could be normalized to concrete ids in a future polish pass.

## Open questions / unverified assumptions

- None new. All OQ-* items remain correctly parked for the user gate (PLAN.md §13).

## Recommendation

Apply the single-word `FND-02`→`FND-02b` fix (and optionally the two cosmetic nits), then the plan is **ready for the user gate** — dependency graph acyclic, contracts reconciled, 93-step table intact, naming decisions consistently applied.
