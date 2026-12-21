# Critic verdict — STEP SIZING + DEPENDENCY CORRECTNESS

- Lens: step sizing (fresh-context implementability in one focused session) + `depends_on`/`touches` correctness (acyclicity, real ordering constraints, parallel-wave overlap, placeholder resolution, observable acceptance).
- Reviewed: `plan/execution-management/PLAN.md`, `STATUS.md` step table (85 steps), `sections/01–17` step schemas. Date: 2026-12-15 plan version.
- Repo spot-checks: `core/src/main/java/io/github/dp3510/core/` — file counts per package (terminal 39, tools/debugging 20 incl. audit 6, tools/progress 15, builders 11, configs 7, loaders 4, setters 3); `loaders/remote/secrets/NetworkSecretsLoader.java` confirmed to consume `VaultServerAdapter`/`VaultServerAddapter`/`HttpRequestSender`; `terminal/tools/TerminalProgressCommandAdapter.java` confirmed inside `terminal/` (FND-04 territory, not FND-05).

## Verdict: CHANGES

The decomposition is fundamentally sound — waves are logically ordered, most step schemas carry concrete acceptance gates (`mvn` commands, greps, tests), and the EXE internal chain (05→10→11→13→14) is coherent. However the dependency graphs have systemic gaps that would let a scheduler start steps against pre-rename/pre-orientation code, several `depends_on` entries are still unresolved wildcard placeholders, two documentation deliverables are double-owned, and four steps are oversized for a fresh-context agent. All are correctable without redesign.

## Blocking findings

### B1 — Wildcard `depends_on` placeholders never resolved to concrete ids
Affected: `sections/07` PERF-01 (`[FND-* module-orientation rename output]`), PERF-02 (`[FND-* interface conventions]`), PERF-10 (`[EXE-* engine lifecycle hooks]`); `sections/15` SDK-01 (`[RENAME-*, MOD-*, NTW-*]`), SDK-09 (`core PUB-*`); `sections/16` DOC-02 (`[RENAME-*, MOD-*]`), DOC-03 (`[MOD-*, NTW/LOG]`), DOC-04 (`[EXE-*]`), DOC-05 (`[PERF-*]`), DOC-06 (`[LOG-*]`), DOC-07 (`[NTW-*]`), DOC-08 (`[RENAME-*/MOD-*]`).
Evidence: the concrete ids now exist (REN-01..08, FND-01..10, NET-01..04, EXE-01..17, PERF-01..11, LOG-01..07, AUD-01..03, DOC-01..10, PUB-01..02) but section schemas still carry range wildcards. A fresh agent cannot determine exact prerequisites; STATUS.md's step table has no `depends_on` column, so the section files are the only contract.
Correction: replace every wildcard with an explicit id list, e.g. PERF-01 → `[REN-08, FND-03, FND-09]` (or the planner's chosen concrete set), DOC-04 → `[EXE-14]` (+ LOG-06/PERF-10 if observability examples are included), SDK-01 → `[REN-08, FND-10, NET-04]`, DOC-05 → `[PERF-11]` or `[PERF-10]` per the PERF-11/DOC-05 dedupe in B6.

### B2 — LOG/AUD/CNV/NMT/DOC-01 dependency graphs are disconnected from the REN/FND waves
Affected: `sections/10` LOG-01 (`depends_on: []`), LOG-02 (`[LOG-01]`); `sections/11` LOG-06 is correct (concrete EXE-11/12 + PERF-10) but inherits the gap via LOG-05; `sections/12` AUD-01 (`[LOG-01, LOG-02]`); `sections/13` CNV-02 (`[CNV-01]`); `sections/14` NMT-01 (`[]`); `sections/16` DOC-01 (`[]`).
Evidence: these steps touch files that only exist in final form after rename+orientation — `FileLoggingController.java`, `LogAuditTargetResolver.java` (renamed/oriented by FND-06), `tools/other/HttpRequestSender.java` (moved by NET-01), and `docs/2.0.0/` (created by REN-07's `git mv docs/1.5.0 docs/2.0.0`). DOC-01 scaffolds `docs/2.0.0/` while REN-07 moves `docs/1.5.0` onto the same path — a direct filesystem collision if scheduled early. CNV-02 edits `HttpRequestSender.java:172` which NET-01 relocates; section 13 OQ-13.4 acknowledges the race but `depends_on` does not encode it. None of these steps has any dependency path to REN-08/FND-10/NET-04.
Correction: LOG-01 → add `FND-06` (and transitively REN via FND-01→REN-07); CNV-02 → add `NET-04` (or `NET-01` minimum); DOC-01 → add `REN-07`; NMT-01, CNV-01, LOG-03, AUD-03 → add `REN-07` (docs tree must exist); PERF-08 → add `LOG-02` for the session-layout hooks it declares (`[depends on FND-* log-session restructure]` — the restructure is LOG-02, not an FND step).

### B3 — FND-08 ↔ FND-09 ordering/overlap on loaders and adapters
Affected: `sections/01` FND-08 (`depends_on: [FND-01, FND-02, FND-04, FND-07]`, touches `loaders/**`), FND-09 (`depends_on: [FND-01, FND-02, FND-03, FND-07]`, orients `VaultServerAdapter`/`VaultServerAddapter`, touches `tools/adapters/**` but NOT `loaders/**`).
Evidence: `loaders/remote/secrets/NetworkSecretsLoader.java` imports both `VaultServerAdapter`/`VaultServerAddapter` and `HttpRequestSender` (grep-verified). FND-08 renames that loader to `*LoaderModule` and updates its imports against the still-concrete adapter names; FND-09 then renames the adapters to `*Module`, breaking the loader's imports — but FND-09's `touches` does not include `loaders/**`, so the required follow-up edit has no owning step. PLAN §10 and section 02 §7 claim FND-04..09 are parallel-safe; this pair is not.
Correction: either add `FND-09` to FND-08's `depends_on` (sequential), or move adapter orientation into FND-08's scope, or add `loaders/**` to FND-09's `touches` with an explicit note that it repoints loader imports. Pick one and encode it.

### B4 — FND wave is not gated on completion of the whole REN wave
Affected: `sections/01` FND-01 (`depends_on: [REN-07]`), FND-02 (`[FND-01, REN-01, REN-02]`), FND-03..10 (transitively only REN-01/02/07).
Evidence: REN-03 (env literals in `builders/env/modules/**`, `loaders/env/**`), REN-04 (`terminal/available_commands/**`, `setters/CommandSetter.java`), REN-06 (`core/src/test/**` sweep) are not ancestors of any FND step. FND-04 touches `terminal/**`+`setters/**` and FND-09 touches `builders/**` — the exact files REN-03/04/06 are still editing. Section 02 §7 says "recommended: start FND wave only after REN-08 green" but that recommendation is not encoded in any `depends_on`, so a dependency-driven scheduler can legally start FND-04 while REN-04 is mid-flight.
Correction: add `REN-08` (covers REN-06+REN-07) to FND-01's or FND-02's `depends_on` so the entire FND wave is transitively gated on a green post-rename tree.

### B5 — Command-naming doc is triple-owned at two different paths
Affected: REN-07 (creates `docs/2.0.0/terminal/command-naming.md`), FND-10 (same path `docs/2.0.0/terminal/command-naming.md`), NMT-01 (`docs/<version>/terminal/command-naming.md`), DOC-03 (`docs/2.0.0/conventions/command-naming.md`).
Evidence: req 18 produces one artifact but four steps claim pieces of it at two locations (`terminal/` vs `conventions/`). REN-07 and FND-10 both write the identical file path; NMT-01 writes it again with the full R1–R10 rules; DOC-03 writes a second command-naming page under `conventions/`. Two steps owning the same file in different waves guarantees overwrite/conflict; two paths for one convention guarantees divergence.
Correction: single owner = NMT-01 (section 14 defines the format and rules). REN-07 drops its creation clause (may still stub the rename-log table columns), FND-10 drops the doc deliverable (keeps only the orientation audit + architecture docs), DOC-03 either drops `conventions/command-naming.md` or explicitly scopes it to a pointer page linking `terminal/command-naming.md`. Record the decision in STATUS.md.

### B6 — PERF-11 vs DOC-05 double-own perf documentation
Affected: STATUS.md rows PERF-11 and DOC-05; `sections/07` PERF-11 and `sections/16` DOC-05.
Evidence: both steps target `docs/2.0.0/performance/**` + env-var argument pages; STATUS itself notes "overlaps DOC-05 — reconcile at execution". Two docs steps writing the same tree in the same wave family is an unresolved `touches` overlap.
Correction: assign ownership now — e.g. PERF-11 owns `docs/2.0.0/performance/**` content depth and DOC-05 owns only placement/index/`usage/performance-tuning.md` + `arguments/performance/**` env pages — or merge into one step. Encode the split in both `touches` lists so they are disjoint.

### B7 — EXE `depends_on` gaps (missing contract/producer edges)
Affected: `STATUS.md`/`sections/04–06` step rows.
- EXE-03 (data strategies) consumes `LxExecutionContextInt`/`LxDataHandleInt` (EXE-01 outputs) and `LxDataConfigurationInt` (EXE-02 output) but has empty `depends_on` → add `[EXE-01, EXE-02]`.
- EXE-04 (execution strategy + schedulers) consumes batch-generator/distributor contracts (EXE-03) and `BatchConfiguration` (EXE-02) → add `[EXE-02, EXE-03]`.
- EXE-12 implements `LxExecutionMetricsInt`, an interface created in EXE-01 → add `EXE-01`.
- EXE-06 rewires `$ start`/`$ stop` command modules, which are oriented by FND-04 (`terminal/**`); it lists only `FND-08` → add `FND-04`.
- DOC-08 sweeps `usage/**`, `arguments/**`, `components/**` which DOC-04 (`usage/execution-quickstart.md`), DOC-05 (`usage/performance-tuning.md`, `arguments/performance/**`), DOC-06 (`usage/logging-and-diagnostics.md`), DOC-07 (`arguments/network/**`, `components/**`) also touch; its `depends_on` lists only DOC-02/DOC-03 + wildcards → add `DOC-04, DOC-05, DOC-06, DOC-07` (or fold the sweep into DOC-10).
Correction: update the `depends_on` lists as above. Graph remains acyclic after these additions (all point backward to earlier-numbered/lower-wave steps).

## Sizing findings (require split or explicit split-decision before approval)

### S1 — PERF-04 oversized (pre-flagged, confirmed)
`sections/08` PERF-04 = MemoryManagerModule with four MXBean families (Memory/BufferPool/MemoryPool/ThreadMXBean allocation counters), allocation-rate engine, per-scope attribution registry, WARNING/CRITICAL pressure state machine, TempResourceRegistry, gated cleanup-point evaluation, and DisableExplicitGC detection — ~6 distinct sub-concerns, 5 acceptance criteria, plus an unresolved testability open question (MXBean injection seam). A fresh-context agent cannot reliably land all of this plus tests in one session.
Correction: split into PERF-04a (MXBean sampling surface + allocation rate + pressure state machine) and PERF-04b (scope registry + temp-resource registry + cleanup points + DisableExplicitGC gate); update PERF-05's `depends_on` (currently `[PERF-02, PERF-03, PERF-04]` → `[PERF-04a]` or both) and PERF-06 (`[PERF-04, PERF-05, PERF-02]` → PERF-04a).

### S2 — FND-04 oversized (pre-flagged, confirmed)
`terminal/` alone contains 39 main files (commands, Terminal, TerminalCommandController, console/input/footer tools) plus `setters/**`, new/redesigned command interfaces, and mirroring tests — each class needs an individual role-interface decision. The plan's own note allows splitting "terminal/ vs terminal/tools/".
Correction: split into FND-04a (`terminal/` core: Terminal, TerminalCommandController, `terminal/tools/` incl. TerminalProgressCommandAdapter which lives there — verified) and FND-04b (`terminal/available_commands/**` + `setters/**`); FND-10 and EXE-06 deps reference the split ids.

### S3 — FND-02 borderline-oversized (plan offers fallback, make it mandatory)
Move of 5 root classes to new `core/` package with repo-wide import updates AND design of `ModuleManagerModule` (both registries, static facade delegation, reserved fixed-root keys, deprecated-API removal). Two concerns: mechanical move vs registry design.
Correction: split FND-02a (package move + facade skeleton) / FND-02b (`ModuleManagerModule` + reserved-key enforcement + deprecated removal); downstream deps (FND-03..10, EXE-15/16, PERF-03) point at FND-02b.

### S4 — FND-06 and FND-09 borderline — recommend explicit splits
- FND-06: `tools/debugging/**` = 20 files incl. the 6-class audit engine; section itself suggests "split audit/ into FND-06b if needed". Given AUD-01/02 later rework the audit resolver/commands, orienting audit classes twice is waste — split FND-06a (logging pipeline: LogOutput/sinks/FileLoggingController/capture) / FND-06b (audit engine orientation) and let AUD steps depend on FND-06b.
- FND-09: builders (11) + config POJOs (7) + adapters (2) + tools leftovers (~5) ≈ 25 files across three concerns. Split FND-09a (builders + `LxBuildableInt`) / FND-09b (modules POJOs + adapters + leftovers), or accept as one "orientation sweep" only if review judges the per-class decisions trivial (most are `implements LxConfigurableInt`/`LxBuildableInt` markers — arguably mechanical).

### S5 — EXE-11 borderline (non-blocking, noted)
ExecutionManagerModule carries registration, 6-phase run orchestration, three failure policies, state tracking, safe termination, and metrics+progress wiring. It is the design centerpiece and §5.7 specifies the algorithm in detail, so a strong implementer can land it — but it is the largest single implementation step in the plan. Optional split EXE-11a (registration + run orchestration) / EXE-11b (recovery policies + termination + metrics wiring) if the implementer reports it cannot finish in one session; LOG-06/EXE-13/EXE-14 deps would then point at EXE-11b.

## Non-blocking observations

- **PERF-04 vs PERF-07 sampling overlap**: both steps sample MXBeans incl. BufferPool/per-pool/allocation-rate (sections 08 §1.1 vs 09 §2.1). Clarify ownership — PERF-04 owns memory-domain sampling, PERF-07 owns metrics history/`PerfSample` — to avoid two parallel MXBean pollers. Not a hard dep error since PERF-07 only lists PERF-02/03, but worth a sentence in section 09.
- **`touches` granularity**: every FND-04..09 step touches `interfaces/` (different files). Assumed file-level granularity; if the factory treats `touches` as directory-level, the entire FND wave "overlaps". State the granularity assumption in PLAN §10.
- **Acyclicity**: as written (plus B7 additions) the graph is acyclic; REN→FND→{NET,EXE}→{PERF,LOG}→{AUD,CNV,NMT}→DOC→SDK→PUB ordering is consistent.
- **Acceptance criteria**: implementation steps uniformly carry observable gates (`mvn clean verify`/`test`, greps, named-test runs). Docs steps rely on "review confirms" — acceptable for prose artifacts; DOC-10's scripted link check is appropriately concrete.
- **EXE-01/EXE-03 contract batches**: large file counts (~15 interfaces; 4 contracts + 4 strategy modules) but signatures are fully specified in section 04 §4.2–4.6, so they are transcription-plus-tests rather than design invention — acceptable for fresh-context execution.

## Open questions / unverified assumptions

- Whether wave-level gating (PLAN §10 "Wave R → FND → N → E → P → L → D → S → V") is enforced by the orchestrator independently of `depends_on`. If yes, B2/B4 are partially mitigated operationally but still must be fixed in the schemas for correctness and reviewability.
- OQ-4.x/5.x/6.x/10.4/11.2/12.4/13.4/14.4 remain open by design; they are flagged in-section and do not block this lens, but several (OQ-13.4 CNV-02 vs NET-01 race, OQ-10.4 post-rename name mapping) are exactly the class of issue B2/B7 encode — resolving the depends_on edges now reduces rework when those OQs close.
