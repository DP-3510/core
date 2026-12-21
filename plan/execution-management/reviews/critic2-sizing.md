# Critic verdict (round 2) — STEP SIZING + DEPENDENCY CORRECTNESS

- Lens: step sizing (fresh-context implementability) + `depends_on`/`touches` correctness (acyclicity, real ordering, placeholder resolution, acceptance observability).
- Reviewed: `plan/execution-management/PLAN.md`, `STATUS.md` step table (post-split ids), `sections/01–17` step schemas. Date: 2026-12-15 revised plan (post round-1).
- Prior verdict: `reviews/critic-sizing.md` (B1–B7, S1–S5).
- Repo spot-checks: `core/src/main/java/io/github/dp3510/core/setters/` contains both `CommandSetter.java` and `SslSetter.java` (same dir, different files — relevant to FND-04b/FND-08 `setters/**` overlap below).

## Verdict: CHANGES

Round-1 revisions are substantially applied — all wildcard range placeholders are gone, the REN→FND→NET/EXE→PERF/LOG→AUD/CNV/NMT→DOC→SDK→PUB ordering is mostly real, FND-08b resolves the loader/adapter overlap, PERF-04a/b and the FND splits exist with acceptance criteria, and PERF-11/DOC-05 plus NMT-01 naming-doc ownership are cleanly disjoint. **However the revision introduced one hard dependency cycle, left stale pre-split step ids inside `depends_on` lists (the same defect class as B1), did not propagate the B7 EXE edges anywhere (sections 04/06 contain no `depends_on` fields at all), and EXE-18 exists only as a table row — it has no STATUS.md step-table entry, no schema, no acceptance criteria.** All correctable without redesign.

## Blocking findings

### C1 — Dependency graph is now CYCLIC (FND-01 → NMT-01 → AUD-02 → FND-08 → FND-02b → FND-01)
Affected: `sections/01-foundation-module-orientation.md:177` (FND-01 `depends_on: [REN-07, NMT-01]`), `STATUS.md:130`; chain through `sections/14:122` (NMT-01 `[REN-04, AUD-01, AUD-02]`), `sections/12:163` (AUD-02 `[AUD-01, FND-08]`), `sections/01:~402` (FND-08 `[FND-02b, FND-04a, FND-07, REN-08]`), `sections/01:216` (FND-02b `[FND-02a, FND-01]`).
Evidence: FND-01 requires NMT-01; NMT-01 requires AUD-02; AUD-02 requires FND-08; FND-08 requires FND-02b; FND-02b requires FND-01. No topological order exists — a dependency-driven scheduler deadlocks. Additionally FND-01 is the ONLY FND-* step whose `depends_on` contains no REN-08 (directly or transitively without the cycle), violating the explicit gate at `sections/01:152` ("every FND-* step has `depends_on` including REN-08"). NMT-01 is a *command-naming* doc; there is no evident reason the role-interface catalog skeleton must wait for it.
Correction: remove `NMT-01` from FND-01's `depends_on` (replace with `REN-08`, keeping `REN-07` if the docs dir is needed) in both `sections/01` and `STATUS.md:130`. If the planner intended a real reason, document it and instead cut a different edge (e.g. AUD-02's FND-08 → FND-04b per C3). Re-verify acyclicity after the fix.

### C2 — Stale pre-split step ids remain inside `depends_on` (dangling ids — B1 defect class persists)
The splits were performed but dependent edges were not re-pointed. `FND-02`, `FND-06`, `FND-09` (bare) and `FND-04`-era references no longer exist as step ids (only `FND-02a/02b`, `FND-04a/04b`, `FND-06a/06b`, `FND-08/08b`, `FND-09a/09b`). Concrete locations:
- `sections/07-perf-module.md:157` PERF-01 `depends_on: [REN-01, REN-02, FND-09]` and `STATUS.md:89` — `FND-09` → must be `FND-09a` (builders/POJO orientation) or `FND-09b`.
- `sections/07-perf-module.md:189` PERF-03 `depends_on: [PERF-01, PERF-02, FND-02, FND-03]` and `STATUS.md:91` — `FND-02` → `FND-02b` (ModuleManagerModule facade is the 02b output).
- `sections/10-log-session-restructure.md:197` LOG-01 `depends_on: [REN-08, FND-06, FND-02]` and `STATUS.md:167` — `FND-06` → `FND-06a` (FileLoggingController lives in the debugging-core pipeline, not the audit engine), `FND-02` → `FND-02b`.
- `sections/11-task-logging.md:163` LOG-04 `depends_on: [LOG-02, REN-08, FND-06, FND-02]` and `STATUS.md:170` — same fix.
- `STATUS.md:164–165` EXE-15/EXE-16 notes `depends FND-02` → `FND-02b`; `sections/06-execution-config-modules.md:84` prose "(FND-02 ModuleManagerModule)" → FND-02b. (Deviation log at `STATUS.md:185` itself flags this as still outstanding.)
- `sections/03-network-adapter.md:106` prose "(FND-02)" and `sections/02:205` "pre-FND-02 location" are tolerable as prose, but any `depends_on` use must be exact.
Correction: sweep every `depends_on` list (sections + STATUS notes) and map each stale id to its split successor; where a step genuinely needs both halves, list both.

### C3 — Command-surface steps depend on the wrong FND step (FND-08 vs FND-04b)
Affected: `sections/12-audit-commands.md:163` AUD-02 `depends_on: [AUD-01, FND-08]`; `STATUS.md:155` EXE-06 "depends FND-08 (command modules)"; `STATUS.md:180`/`sections/14:137` NMT-02 transitively.
Evidence: FND-04b owns `terminal/available_commands/**` + `setters/**` (CommandSetter→CommandSetterModule, `sections/01:281`); FND-08 owns `processing/`, `lifecycle/`, and `setters/SslSetter` only (`sections/01:393`). `$ log-sessions`/`$ log-audit` registration (AUD-02) and `$ start`/`$ stop` rewiring (EXE-06) both edit the command/setter surface produced by **FND-04b**, which is not an ancestor of either step. As written, AUD-02 and EXE-06 can be scheduled against un-oriented `available_commands`/`CommandSetter`. Secondary: FND-04b and FND-08 both declare `touches: setters/**` (CommandSetter vs SslSetter — file-disjoint, verified both live in `core/src/main/java/io/github/dp3510/core/setters/`) with no ordering edge; if `touches` is directory-granular this is a parallel collision.
Correction: AUD-02 → `[AUD-01, FND-04b]` (keep FND-08 only if audit resolver classes actually need processing/lifecycle orientation — they don't); EXE-06 → `[FND-04b]` (+FND-08 only if it consumes ShutdownControllerModule — it doesn't; EXE-13 does); NMT-02 gains FND-04b transitively via AUD-02. Narrow one of the two `setters/**` touches entries to the specific files or add an ordering note; state the touches granularity assumption.

### C4 — B7 EXE dependency gaps were NOT propagated (sections 04/06 have no `depends_on` fields)
Affected: `sections/04-execution-contracts.md`, `sections/06-execution-config-modules.md`, `STATUS.md:150–166`.
Evidence: neither section 04 nor 06 defines per-step `depends_on` schemas (only content tables, e.g. `sections/05:215` step map, `sections/06:122–124`). The only EXE edges live as informal STATUS notes, and the B7-required ones are absent:
- EXE-03 (data strategies consume `LxExecutionContextInt`/`LxDataHandleInt` from EXE-01, `LxDataConfigurationInt` from EXE-02): no dep recorded → add `[EXE-01, EXE-02]`.
- EXE-04 (consumes EXE-03 contracts + `BatchConfiguration` from EXE-02): no dep → add `[EXE-02, EXE-03]`.
- EXE-12 (implements `LxExecutionMetricsInt` created in EXE-01): `STATUS.md:161` lists no deps → add `EXE-01`.
- EXE-06: see C3 (wrong target FND-08, missing FND-04b).
- EXE-01/EXE-02 themselves carry zero foundation deps although they create files under `interfaces/`/`execution/` in the post-rename tree and consume the FND-01 role-interface catalog conventions — at minimum `REN-08` (and arguably `FND-01`) should be encoded; currently only a prose "depends conceptually" (`sections/04:3`).
Correction: add explicit `depends_on` (or STATUS-note equivalents that the orchestrator treats as authoritative) for every EXE step; the graph stays acyclic since all new edges point backward.

### C5 — EXE-18 is not a scheduled step
Affected: `sections/05-execution-engine.md:223` (one-line row in §5.10 table only); `STATUS.md` step table has NO EXE-18 row.
Evidence: NMT-02 `depends_on: [AUD-02, NMT-01, EXE-18]` (`sections/14:137`, `STATUS.md:180`) references an id absent from the STATUS step table — the schedule contract cannot order it, and the step has no `touches`, `inputs/outputs`, `acceptance`, or `size`. It is small (two stats/status commands) but currently unschedulable and unverifiable.
Correction: add an EXE-18 row to `STATUS.md` and a full step schema (or fold it into EXE-12/EXE-13 explicitly and repoint NMT-02). Include depends_on `[EXE-11, EXE-12]` (it reads `ExecutionMetricsRegistryModule` + `fetchWorkloadStates()`) and a `mvn verify` acceptance.

### C6 — STATUS.md narrative still describes the pre-revision state
Affected: `STATUS.md:11` ("EXE-01..EXE-17 below carry `depends_on` placeholders `FND-01`/`FND-02` … exact ids TBD"), `STATUS.md:164` (EXE-15 still named "ExecutionConfigurations POJO … depends FND-02"), `STATUS.md:185` (deviation log admits EXE-15/16 not yet migrated to `ExecutionModule` + new FND ids).
Evidence: the binding naming decision is `ExecutionModule`/`ExecutionModuleBuilder` (`sections/02 §2a`, `sections/06:122–123` table) but the STATUS rows and step notes were not updated; combined with C2 this leaves dangling `FND-02` edges and stale class names in the contract-of-record.
Correction: update STATUS rows EXE-15/16/17 (names + `FND-02b`/`FND-03` deps) and refresh the §Current-stage summary paragraph; planner B's revision was only partially applied.

## Verified as RESOLVED (round-1 items)

- **(a) Wildcard placeholders**: all `[FND-*]`/`[EXE-*]`/`[RENAME-*]` range wildcards in `depends_on` are replaced by concrete ids (remaining issue is stale *split* ids, C2 — not wildcards).
- **(b) Disconnected graphs**: LOG-01/04 now chain to REN-08+FND; DOC-01→REN-07; CNV-02→NET-01 (post-move edit location, OQ-13.4 resolved in `sections/13:148`); NMT-01→REN-04+AUD chain; CNV-01→DOC-01; AUD-03→AUD-02. Real paths exist — but see C1 cycle.
- **(c) FND-08/09 overlap**: resolved via FND-08b (loaders + adapter-repoint ownership, depends FND-09a; `sections/01:414`); NET-01 correctly depends on FND-08b+FND-09a+FND-09b.
- **(d) REN-08 gate**: every FND-* step except FND-01 carries REN-08 directly or transitively (FND-02b via FND-02a; FND-03..11 explicitly). FND-01 violation folded into C1.
- **(e) Command-naming doc**: single owner = NMT-01 at `docs/<version>/conventions/command-naming.md`; REN-07 and FND-10 are explicitly link-only (`sections/01:286`, `sections/01:477`). Residual nit: DOC-03 `touches: docs/2.0.0/conventions/**` glob technically includes NMT-01's file — goal text says link-only; tighten to named files if touches is directory-granular.
- **(f) PERF-11 vs DOC-05**: disjoint at file level — PERF-11 owns named feature pages, explicitly excludes index/README/arguments (`sections/09:146`); DOC-05 owns scaffold/index/`usage/`+`arguments/performance/**` (`sections/16:201`).
- **(h) Splits**: PERF-04a/b, FND-02a/b, FND-04a/b, FND-06a/b, FND-08b, FND-09a/b, FND-11 all present with goal/touches/acceptance/size.
- **(j) Sizing of new/split steps**: all carry fresh-context-sized scopes with observable acceptance (`mvn -B -ntp -f core/pom.xml clean verify`, greps, named tests). FND-08b (4 loader classes), FND-02a (mechanical move), FND-11 (~3 files + pom) are appropriately small; PERF-04a/b each one concern.

## Non-blocking observations

- `sections/15-sdk-integration.md:158` uses range shorthand `depends_on: [SDK-02..SDK-06]` — concrete but not an explicit id list; expand for consistency with the B1 fix standard.
- AUD-01 depends on LOG-03 (a *docs* step) rather than LOG-02 (the tree it actually consumes); transitively correct but needlessly serializes audit impl behind logging docs. Consider `[LOG-02]` or accept the delay deliberately.
- `sections/08:142` PERF-04b depends on PERF-05 ("cleanup may invoke GCController verdict") while PERF-05 depends on PERF-04a — legal (no cycle) but inverts the intuitive capture→policy→GC ordering; the in-section justification is adequate.
- PLAN.md §wave descriptions (lines ~70–74) still say "FND-01..10" and omit FND-11/EXE-18/PERF-04a-b naming — cosmetic; update wave text when ids settle.

## Open questions / unverified assumptions

- Whether the orchestrator enforces `depends_on` mechanically or wave-gates independently — either way C1's cycle must be broken in the schemas.
- Whether `touches` granularity is file- or directory-level determines whether the FND-04b/FND-08 `setters/**` and DOC-03/NMT-01 `conventions/**` overlaps are real collisions; plan should state the assumption once.
