# Critic verdict — completeness against the user's task

- Lens: COMPLETENESS AGAINST THE USER'S TASK (all 24 confirmed requirements in STATUS.md "Requirement sources" vs plan coverage)
- Reviewed: `plan/execution-management/PLAN.md`, `STATUS.md` (step table REN/FND/NET/EXE/PERF/LOG/AUD/CNV/NMT/DOC/SDK/PUB), `sections/01–17`, spot-checks against `/home/main/Projects/Repositories/own/sdks/core` (read-only)
- Date: 2026-12-15 plan revision (STATUS state PLANNING / PLAN STATUS IN_REVIEW)

## Verdict: CHANGES

Coverage is broad and genuinely deep — 24/24 requirement areas map to named steps — but two defects require planner correction before approval: one committed deliverable has no implementing step, and one documented artifact has two contradictory locations.

## Requirement-by-requirement coverage check

| # | Requirement (STATUS.md source) | Covered by | Verdict |
|---|---|---|---|
| Spec §2–§8 execution contracts/lifecycle/cycles/batch/multi-task/data-strategies/cancellation | sections/04 (LxWorkloadInt/LxTaskInt/LxSubtaskInt/LxCycleProcessorInt/LxExecutionContextInt/LxExecutionProfileInt, 8 config contracts, 4 data strategies, batch distribution vs partitioning, sequential+parallel schedulers), sections/05 (LifecycleControllerModule incl. STOP_REQUESTED/STOPPING/STOPPED, CycleControllerModule, ExecutionWorkerPoolModule, ExecutionCancellationTokenModule, AppActivityControllerModule for IS_APP_ACTIVE, ExecutionManagerModule), EXE-01..EXE-17 | COVERED |
| Spec §7 resource/memory/GC + adaptive | LxResourceConfigurationInt (04 §4.4, advisory, clamped); PERF-04 MemoryManagerModule (MXBeans incl. BufferPoolMXBean, pressure states, temp resources, cleanup points), PERF-05 GcControllerModule, PERF-06 AdaptivePolicyEngineModule (bounded directives, hysteresis, cooldown) | COVERED |
| Spec §9 monitoring | PERF-07 PerfMetricsRegistryModule (headless collector), PERF-08 persistence, PERF-09 display integration, PERF-10 engine-facing facade + no-op | COVERED |
| Spec §10 perf-module architecture | section/07: PerfModuleConfigurations (~30 PERF_* env vars enumerated §3.1–3.6), same-layer module placement (§1, ModuleBuilderController group), umbrella LxPerfModuleInt, per-workload WorkloadPerformanceProfile (§4), PERF-01..03 | COVERED |
| Addendum 1.1 progress bars per task | section/04 §4.7 explicit-parent `startStepProgress` per task; section/11 §5 contract; LOG-06 engine emission; global rule in PLAN §4 | COVERED |
| Addendum 1.2 per-task log + perf files | LOG-04 TaskLogSessionController (`<slug>.log` + `<slug>.perf.log`), LOG-05 lifecycle wiring, LOG-06 engine emission | COVERED |
| Addendum 1.3 + clarif. 1–2 global log tree `root/run-app-session/date-session` for ALL apps, `tasks/` inside | section/10 §2–3 (two-level tree, `yyyy.MM.dd-NN` level-2, `tasks/` dir), LOG-01 shared naming helper, LOG-02 FileLoggingController restructure (global entry point), LOG-03 docs | COVERED |
| Addendum 1.4 + clarif. 3 two audit commands, list roots only | AUD-01 `listAuditableSessions`/`resolveDateSessionDirectory`/recursive `selectLogFiles`, AUD-02 `$ log-sessions` + interactive `$ log-audit` picker | COVERED |
| Addendum 2 + clarif. round-2.5 docs detailed with examples | DOC-01..10, PERF-11, LOG-03/07, AUD-03, NET-03 doc, section/16 content requirements incl. examples + full env enumeration | COVERED |
| Addendum 3.1–3.2 perf-module = app-wide ceilings, same layer as main modules | section/07 §1, §3 (PERF_MAX_REAL_CORES etc.), PERF-01/03 ModuleBuilderController wiring | COVERED |
| Addendum 3.3–3.5 + clarif. 6 VERY DEEP rename configs→modules incl. class names, dirs, commands, env vars; "module" abstraction | REN-01..08 + section/02 full mapping tables (classes §1, env vars §2, commands §3); FND-* orientation consumes final names; sequencing §7 | COVERED (env-var depth gated on OQ-R5 — flagged for user, both options planned) |
| Addendum 3.4 + clarif. round-2.8 + addendum 8.24 no backward compat | Explicit non-goal PLAN §2; "no deprecation shims" throughout sections 01/02/12/15/16 | COVERED |
| Addendum 4.10–12 network adapter own dir + typed exceptions + detailed errors | NET-01 tools/network move + fixed root, NET-02 exception taxonomy table (§1.2), NET-03 stage/attempt/target-rich ProcessingResult errors, NET-04 failure-matrix tests | COVERED |
| Addendum 5 MESSAGE→progress preference + docs | CNV-01 convention doc, CNV-02 audit of all 25 MESSAGE sites (24 keep + HttpRequestSender retry → WARNING), section/13 decision table | COVERED |
| Addendum 6.16 perf-module ALL performance aspects configurable | section/07 §3 ~30 PERF_* vars across CPU/memory/GC/adaptive/monitoring; PERF-01 env docs per var | COVERED |
| Addendum 6.18 command-naming convention TABLE in repo | NMT-01 `docs/<version>/terminal/command-naming.md` rules R1–R10 + registry table, NMT-02 alignment; section/14 | COVERED (location contradiction — see F2) |
| Addendum 6.19 perf config model app-level + per-workload runtime | section/07 §4 two-level model, PERF-02 WorkloadPerformanceProfile | COVERED |
| Addendum 6.15 + spec version 2.0.0-beta-01-SNAPSHOT (pom + CORE_VERSION + docs dir) | REN-05 pom bump; section/02 §4 correctly verifies `CORE_VERSION` flows via filtered `core-version.properties` (verified: `configs/MainConfigurations.java:9` = `CoreVersion.get()`); docs/2.0.0 via REN-07/DOC-01 | COVERED |
| Addendum 7.20–21 + clarif. module-orientation: every class interface, role contracts, `Module` suffix, `core/` root dir, builder/module registers, fixed root (terminal/progress/network) | section/01 §1.1–1.4 catalog + boundary table, FND-01..10 incl. FND-10 "every public class" audit; EXE/PERF/NET contracts all `Lx...Int`/`...Module` | COVERED |
| Clarif. round-2.9 + addendum scope SDK repo | SDK-01..09 + section/15 (API ledger gate on built core artifact, migration, SDK-internal rename Option A flagged OQ-SDK-1, pom bump, version-named branch) | COVERED |
| Addendum 8.22–23 requirement list final + version-named branch | STATUS records FINAL; PUB-01/02 + section/17 §4.1 branches `2.0.0-beta-01` in both repos, never main/dev | COVERED |

Spot-verified repo claims: `core/pom.xml:10` = `1.5.1-beta-01-SNAPSHOT`; `docs/1.5.0/` exists; `tools/other/{HttpRequestSender,BufferedHttpResponse,HttpResponseBodyReader}.java` present with blanket `catch (Exception)` at lines 157/205/249 exactly as section/03 cites; `docs/` contains only `1.5.0`.

## Findings

### F1 (blocking) — Committed execution stats/status commands have no implementing step

- Location: `PLAN.md` §9 "New/changed `$` commands" lists "execution stats/status commands (names per naming table, `exe` scope reserved)"; `sections/14-command-naming-table.md` §3 proposes `$ exe-stats` / `$ exe-status` "for EXE planner"; `sections/05-execution-engine.md` §5.5 exposes `fetchWorkloadStates()` "for the stats command (section owned elsewhere)".
- Evidence: the STATUS.md step table contains NO step that implements an execution stats/status command. EXE-01..17 cover contracts, engine, config plumbing, and EXE-14 integration validation only. NMT-02 aligns only `$ log-sessions`/`$ log-audit`. Section/14 marks the `exe-*` names PROPOSAL and reserves the `exe` scope code, but no EXE-* step's goal/acceptance mentions a command, and DOC-04 examples cover contracts/cancellation, not a stats surface.
- Correction required: either (a) add an explicit step (e.g. `EXE-18 ExecutionStatsCommand`/`ExecutionStatusCommand` + `CommandSetter` registration + `$ help` row + naming-table status flip) with proper depends_on on EXE-11/EXE-12, or (b) record an explicit descope/deviation stating execution observability ships via metrics registry + existing stats commands only, and remove/adjust the PLAN §9 commitment. Silent omission is not acceptable — the plan text commits to the commands.

### F2 (minor, must reconcile) — Command-naming convention doc has two contradictory locations

- Location: `sections/02-rename-versioning.md` §5 + REN-07 and `sections/01-foundation-module-orientation.md` FND-10 and `sections/14-command-naming-table.md` §4 place the table at `docs/2.0.0/terminal/command-naming.md`; `sections/16-docs.md` §3 tree and DOC-03 place it at `docs/2.0.0/conventions/command-naming.md`.
- Evidence: NMT-01 `touches` says `docs/<version>/terminal/command-naming.md` while DOC-03 `touches` says `docs/2.0.0/conventions/**` including `command-naming.md`.
- Correction required: pick ONE canonical path (recommend `docs/2.0.0/conventions/command-naming.md` per section/16's conventions grouping, or `terminal/` per section/14's domain argument — planner decides), then align REN-07, FND-10, NMT-01, DOC-03, and all cross-references.

### F3 (minor) — Vague placeholder dependencies

- `PERF-01..03` depend on literal `FND-*` wildcards; `SDK-01` depends on `RENAME-*`/`MOD-*`/`NTW-*` placeholder families rather than concrete step ids. Acceptable as cross-planner seams but the step table should resolve them to concrete ids (FND-02/FND-03/FND-09, REN-08, NET-04) at assembly so executors don't guess. Not blocking completeness, but cheap to fix.

## Justification notes

- Nothing confirmed was dropped: every STATUS.md requirement bullet 1–24 traces to at least one step; the two-audit-command clarification (roots only) is honored in AUD-01/§3.1; the ALL-apps log-tree clarification is honored because LOG-02 changes the single global `FileLoggingController.startWithResult()` entry point.
- No contradictions found between sections on substance (e.g. PERF-10 vs EXE-12 registry/facade split is explicitly reconciled in STATUS notes; CNV-02 vs NET move of HttpRequestSender is explicitly coordinated in section/13 §4/OQ-13.4).
- Open questions (OQ-R5 env minimalism, OQ-SDK-1, OQ-VER-*) are appropriately deferred to the user gate and both branches are planned — not completeness defects.

## Open questions / unverified assumptions

- The exact content of the master spec's §1–§13 could not be re-verified verbatim (user message not in repo); coverage was checked against the requirement enumeration in STATUS.md plus the lens checklist. If the spec contains an explicit "execution statistics command" requirement, F1 becomes unambiguously blocking; if monitoring is metrics-only, F1 downgrades to a plan-consistency fix.
- FND-01's `depends_on: [REN-07]` vs section/01's own note to soften to REN-05 is a minor internal inconsistency the planner may want to normalize (not counted as a finding — sequencing lens territory).
