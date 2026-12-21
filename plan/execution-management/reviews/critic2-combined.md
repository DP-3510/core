# Critic verdict — round 2, COMBINED lens (verification/publication + ecosystem + completeness)

- Lens: COMBINED RE-CHECK post round-1 revisions
- Reviewed: plan/execution-management as of 2026-12-15 (PLAN.md, STATUS.md, sections 01–03, 14–17 spot-checked; sections 04–09 grepped for naming)
- Prior verdicts: reviews/critic-verification.md, critic-ecosystem.md, critic-completeness.md
- Repo evidence: core `dev` HEAD = `295d4cd` (main `40ebac2`, 8 behind — verified `git log`); SDK `dev` HEAD = `eeacbaa` (main `021621a`); SDK pom `infra-plane-integration-sdk/pom.xml:74` hardcodes core `1.5.1-beta-01-SNAPSHOT` (no property — verified); `core/src/main/resources/core-version.properties` = `core.version=${project.version}` filtered (verified); `expl/consumer-maven/pom.xml:27` pins `1.5.1-beta-01-SNAPSHOT` (verified); `docker/java-21/core-env/` (6 .env.example) and `expl/environment/` (4 .env.example) exist (verified); SDK core imports = 22 distinct main / 13 test (verified by grep — matches plan claim).

## Verdict: CHANGES

All round-1 blocking items in the three lenses are substantively resolved (details below), but the revision introduced/left three coordination defects in the durable step table plus stale PLAN.md wording. None require redesign — all are table/text corrections.

## Round-1 resolution verification

VERIFICATION lens — all five items RESOLVED:
- (a) Both branches from `dev` HEAD: sections/17 §4.1 lines 72–74 + STATUS publication record line 194. Verified against actual git HEADs.
- (b) SDK core-dep bump in FIRST commit: sections/17 §4.3 commit 1 + SDK-02 step (15 §SDK-02, STATUS line 102). Build constraint correctly identified (hardcoded dep, pom.xml:71–75 verified).
- (c) Execution commits before logging: sections/17 §4.2 ordering constraint (line 81) + commit list (execution = commit 4, perf = 5, logging = 6).
- (d) Per-commit build policy explicit: §4.2 line 79 — every commit compile-green, tests ride feature commits.
- (e) CORE_VERSION wording fixed: §4.2 commit-1 note (line 83) correctly states filtered `core-version.properties`, no source edit — verified the properties file is `${project.version}`.

ECOSYSTEM lens — all six items RESOLVED:
- (f) `docker/java-21/core-env/**` + `expl/environment/**` in REN-03 touches (02 §REN-03) and REN-07 touches/acceptance with dedicated greps (02 §REN-07 lines 291–292, 305–306).
- (g) `expl/consumer-maven` covered by FND-11 (01 §FND-11) with own verify command; pom path/version verified.
- (h) No `*Configurations` for new modules: binding NAMING DECISION at 02 §2a (lines 117–138) mandates `ExecutionModule`/`PerformanceTuningModule`; sections 06/07/08 updated accordingly (06:11,16,18; 07:8,38; 08:3). Residual STATUS-table staleness = Finding 3.
- (i) ModuleManagerModule self-hosting bootstrap order specified: 01 §1.3 lines 80–91 (volatile REGISTRY, ensureInitialized, self-registration, DCL).
- (j) SDK import counts 22/13 verified independently — exact match.

COMPLETENESS lens — mostly resolved:
- (l) Command-naming doc single path consistent: section 14 canonical = `docs/<version>/conventions/command-naming.md`, NMT-01 sole owner; section 16 lines 53–56 + §4.5 agree; REN-07/FND-10 link-only; STATUS NMT-01 row consistent.
- (m) 24 requirements still traced (spot-checked reqs 3,6,8,10–19,23,24 against step rows — all mapped).
- (k) EXE-18 PARTIALLY resolved — see Finding 1.

## Findings (severity-ordered)

### F1 — MAJOR: EXE-18 has no STATUS step-table row and no full step definition
- Location: STATUS.md step table (lines 150–166 cover EXE-01..EXE-17 only; grep confirms 17 `| EXE` rows, zero EXE-18); sections/05-execution-engine.md:223 gives only a one-line map entry in §5.10; sections/14-command-naming-table.md:77–78,137,149–150 reference "EXE-18" as a dependency and owner.
- Evidence: `grep -n "EXE-18" STATUS.md` returns only lines 6 and 180 (NMT-02 depends_on). No `### Step EXE-18` block exists in any section file. NMT-02's `depends_on: [AUD-02, NMT-01, EXE-18]` (14:137) points at a step with no defined scope, touches, or acceptance — an implementer cannot pick it up.
- Correction: add a `| EXE-18 |` row to the STATUS step table and a full step block (suggest sections/05 §5.10 area or sections/06): scope = register `$ exe-stats`/`$ exe-status` (names finalized per NMT-01 table) reading `ExecutionMetricsRegistryModule` + workload-state snapshots; depends_on [EXE-12, EXE-13] (metrics registry + manager state); touches [setters/CommandSetter-equivalent post-FND name, terminal/available_commands/, HelpCommand]; acceptance = commands registered + non-interactive stats output + `clean verify` green.

### F2 — MAJOR: STATUS step table contains dangling `depends_on` ids after the round-1 splits
- Location: STATUS.md step table rows.
- Evidence (grep-verified): `FND-02`, `FND-06`, `FND-09` no longer exist as step ids (split into FND-02a/02b, FND-06a/06b, FND-09a/09b per sections/01), yet rows still reference them:
  - PERF-01 (line 89): `depends REN-01, REN-02, FND-09` → should be FND-09a/09b (whichever owns builders/POJOs the perf builder plugs into — likely FND-09a).
  - PERF-03 (line 91): `depends PERF-01/02, FND-02, FND-03` → FND-02 should be FND-02a/02b (registry core = 02b).
  - EXE-15 (line 164): `depends FND-02` → FND-02b (or 02a+02b as needed).
  - EXE-16 (line 165): `depends EXE-15, FND-02` → same.
  - LOG-01 (line 167): `depends REN-08+FND-06+FND-02` → FND-06a/06b + FND-02a/02b.
  - LOG-04 (line 170): `depends LOG-02+REN-08+FND-06+FND-02` → same.
- Correction: rewrite each row's depends_on to concrete split ids. STATUS.md is the durable operational state; dangling ids break dependency resolution for fresh-context implementers.

### F3 — MINOR: STATUS rows EXE-15/16/17 still use pre-decision `ExecutionConfigurations` names
- Location: STATUS.md lines 164–166.
- Evidence: rows say `ExecutionConfigurations POJO`, `ExecutionConfigurationsBuilder`, `ModuleManager ExecutionConfigurations slot`; binding decision (02 §2a line 132) and section 06 (lines 11,16,18,50,88,122–124) mandate `ExecutionModule`/`ExecutionModuleBuilder`/`getExecutionModule()`. The deviation log (line 185) itself flags this as an outstanding NOTE — it was never applied to the table.
- Correction: update the three rows' notes to `ExecutionModule`/`ExecutionModuleBuilder`/`getExecutionModule` (env vars already correctly `EXECUTION_MODULE_*` in section 06 — note STATUS EXE-16 says `EXECUTION_*` which is consistent enough but align wording).

### F4 — MINOR: PLAN.md not synced with resolved OQ-VER-1
- Location: PLAN.md §12 line 85 ("SDK branch base TBD (OQ-VER-1: main vs dev — dev is ahead)") and §13 line 91 (OQ-VER-1 listed as open).
- Evidence: sections/17 §4.1/§5 and STATUS publication record mark OQ-VER-1 RESOLVED = `dev` HEAD for both repos. PLAN.md is the top-level artifact reviewers/gate-readers see first; it contradicts the resolved state.
- Correction: update §12 to "both branches from `dev` HEAD" and remove/mark-resolved OQ-VER-1 in §13.

### F5 — MINOR: step-count drift ("85 steps" vs 92 table rows)
- Location: PLAN.md §10 line 67 and STATUS.md line 6 say "85 steps"; STATUS table now has 92 `| X-N |` rows after the FND/PERF splits and EXE-18's pending addition.
- Correction: recount after F1 lands and update both documents (or state "~90 steps" / drop the count).

### F6 — COSMETIC: residual `*Configurations` phrasing in normative-adjacent text
- Location: sections/04-execution-contracts.md:140 ("implemented by consumer `...Module`/`...Configurations` classes" — permits the banned suffix); sections/08-memory-gc-adaptive.md:117 (`ModuleManager.getMainConfigurations()` — post-rename accessor is `getMainModule()`); sections/05-execution-engine.md:27,42,49 use `MainConfigurations`/`getMainConfigurations()` as current-state names (acceptable as pre-rename description but §49 says "post-rename" context — tighten).
- Correction: align wording to post-rename names where the sentence is normative; historical "was X" mentions are fine.

## Open questions / unverified assumptions
- Whether `mvn -B -ntp -f core/pom.xml clean verify` is currently green on `dev` HEAD was not re-run (read-only review; baseline "540 tests" taken from plan/RELEASING evidence). Acceptable — G-verify will catch drift at execution.
- OQ-VER-2 (merge rename+orientation commits if non-compiling) remains a legitimate flagged risk, not a defect.

## Round-3 critique needed?
Yes — after planner/orchestrator applies F1–F3 (table corrections) and F4–F6 (text sync). These are small; a single focused revision pass suffices, then a light re-check of STATUS.md + PLAN.md only (no full re-critique of sections needed unless F1's new step block introduces new design surface).
