# mat-12d — Release-verification delta + P0–P5 exit-criteria evidence matrix

- Step: `mat-12d` (maturity program P6 — EPIC mat-12, decision D28 "guarantees-registry approach")
- Date: 2026-12-17
- Tree: `dev` branch of `DP-3510/core` (public GPLv2)
- Scope per `research/mat-12-decomposition.md` §mat-12d and §4: **reference, do not
  duplicate** — exec-mgmt `plan/execution-management/sections/17-verification-publication.md`
  (hereafter "§17", APPROVED-EXECUTING) owns release mechanics. This document produces
  only (1) the delta between §17's gate table and what THIS initiative's verification
  evidence log already contains / adds, and (2) the P0–P5 exit-criteria evidence matrix
  that is the mat-12 EPIC's program-level exit criterion.
- Inputs: `STATUS.md` (step table + dated evidence log), `sections/04-maturity-program.md`,
  §17, `research/{maturity-baseline,feature-inventory,feature-test-matrix,p1-exit-review,
  mat-07-gap-closure,guarantees-registry,reproducible-builds-evidence,mat-09-decomposition,
  mat-12-decomposition}.md`, `reviews/review-*.md`, exec-mgmt `STATUS.md` (SDK steps).

---

## Part 1 — Release-verification delta vs §17

### 1.1 What §17 already owns (referenced, not re-specified)

| §17 anchor | Owns |
|---|---|
| §17.1 "Verification commands" | The canonical gate commands: core `mvn -B -ntp -f core/pom.xml clean verify`, release-shape dry run `-Prelease -Dgpg.skip=true`, SDK `mvn -B -ntp -f infra-plane-integration-sdk/pom.xml clean verify` after core snapshot install; Java 21 / Maven ≥3.8 / `-Xlint:all -Werror` constraints; `TestSupport`/`ModuleManager` test-hygiene conventions. |
| §17.2 "Per-step verification gates" | Gate table G-compile / G-test / G-verify / G-install / G-release-shape / G-docs / G-sdk-verify with when-to-run rules; rule that every step records its gate command + result in this plan tree's STATUS.md evidence log; determinism + progress-bar verification rules. |
| §17.3 "Step-level verification notes" | Initiative-specific risk notes (rename greps, registry reconstruction tests, execution-framework cancellation/progress/log-tree tests, perf config enumeration, logging regression gate, network typed-exception matrix). |
| §17.4 "Publication plan" | Version-named branches `2.0.0-beta-01` cut from **`dev` HEAD** in both repos (critic B1: `main` is stale); ordered per-commit build policy (every commit compiles; tests ride their feature commit); core 10-commit split (§4.2) and SDK 7-commit split (§4.3, core-dep bump inside SDK-01/SDK-02 carrier); single push point after all gates green (§4.4); publication prerequisites checklist (§4.5); no Maven Central publish. |

### 1.2 Gate-by-gate status in THIS initiative's evidence log

| §17 gate | Ran during external-audit? | Evidence (STATUS.md) | Remaining action at publication |
|---|---|---|---|
| G-compile | YES — every implementation step compiled; `-Werror` enforced throughout | Per-step evidence entries, e.g. fix-13 sweep, mat-08 `clean verify` | Re-run on release-branch HEAD per §17.2 (branch cut from current `dev` HEAD — see §1.3). |
| G-test | YES — targeted `-Dtest=` runs per step plus full suites | fix-01..13, ki-01..16, mat-01..12a/b, doc-* entries; latest recorded full suite `Tests run: 1277, Failures: 0, Errors: 0` (mat-09a `mvn test`, 2026-12-16, shared tree incl. 09b/09c) | Final `clean verify` on branch HEAD is a §17.4.5 prerequisite — last recorded full `clean verify` is mat-08's 1176/0/0; the tree has since gained mat-09 test files, so a fresh full verify is REQUIRED before push (also required by the mat-09 EPIC exit criteria, §Part 2 P3). |
| G-verify | YES — `clean verify` green at every wave boundary | mat-07 1160/0/0, mat-08 1176/0/0, ki wave 1033/0/0, fix-13 975/0/0 | Same as G-test — one fresh `clean verify` on final HEAD closes both. |
| G-install | PARTIAL — core snapshot was installed for SDK-side verifies during exec-mgmt SDK steps (SDK-02..09 each reproduced `mvn clean verify` green, 64 tests, per exec-mgmt STATUS.md) | exec-mgmt STATUS SDK-01..09 rows | §17.4.5 explicitly requires `mvn -B -ntp -f core/pom.xml clean install` immediately before SDK verification at publication; re-run then (snapshot must reflect final core HEAD). |
| G-release-shape | **NOT RUN** — correctly deferred: it is a publication-time dry run | n/a | Run once before the publication commit per §17.2/§4.5: `mvn -B -ntp -f core/pom.xml -Prelease -Dgpg.skip=true clean verify` + artifact existence checks per RELEASING.md. Produces `core-<version>.jar`, `-sources.jar`, `-javadoc.jar` under `core/target/`. No signing, no deploy. |
| G-docs | PARTIAL — two different doc gates exist; see §1.4 | doc-05 `docs` CI job + `tools/docs/check-docs.sh`; exec-mgmt DOC-10 owns §17's G-docs row | §17's G-docs = exec-mgmt DOC-10 link/grep sweeps — owned there. This initiative's blocking doc-CI gate (`check-docs.sh`) already runs on every CI push and was green at mat-12a (258 files, 0 lint issues, links OK, mermaid 20 blocks). |
| G-sdk-verify | YES (during exec-mgmt SDK wave) — SDK `clean verify` green ×8 steps against installed core snapshot | exec-mgmt STATUS SDK-02..09 APPROVED rows; SDK API ledger `sdk-api-ledger.md` | Re-verify at publication per §17.4.5 against the FINAL installed core snapshot — SDK-01 review flagged that the core jar was built from `295d4cd` + uncommitted working tree, so ledger/compat evidence MUST be re-verified after core commits land (recorded in SDK-01/SDK-09 notes). |

### 1.3 §17 §4 publication plan vs current reality

- §17.4.1 branches `2.0.0-beta-01` from `dev` HEAD "re-resolve HEAD at execution" —
  still correct. `dev` HEAD has advanced well past planning-time `295d4cd`: it now
  carries the full execution-management implementation, the ki-* wave (5 local commits
  `5cfce1b..db112g`, approved, unpushed per STATUS 2026-12-16 ki-wave note), pub-01/ci-01
  (pushed `84e9dd0..c15fb6a`, dev CI run 49742159742 green), and the external-audit
  mat-*/doc-* working tree. **HEAD must be re-resolved at publication; the §17 plan
  needs no amendment.**
- §17.4.2's ordered commit split describes the *execution-management* commits. The
  external-audit work is additional commits on the same `dev` line (ki wave already
  committed by concern; mat-*/doc-* publication commit split is a pipeline/orchestrator
  decision — not specified here, not duplicated). §17's per-commit build policy
  (compile-green at every commit, tests inside their feature commit) applies to those
  splits unchanged.
- §17.4.4 single-push rule and §17.4.5 prerequisites checklist remain the release gate;
  this initiative adds evidence rows to the same STATUS.md log that §17.2 requires.
- Out of scope here (owned by §17/RELEASING.md): branch creation, commit splitting,
  tag/release cut, GPG signing, Maven Central publish, SDK-repo publication mechanics.

### 1.4 Delta — what THIS initiative adds that §17 does not cover

§17's gate table predates the external-audit/docs-ecosystem scope merge. The following
verification assets exist NOW and are not represented in §17's gates; they are listed
so the release record can cite them — none re-specifies §17 mechanics:

| # | Added asset | Delivered by | Evidence pointer | Gate character |
|---|---|---|---|---|
| D-1 | CycloneDX SBOM always-on (`cyclonedx-maven-plugin:2.9.3` `makeAggregateBom` → `target/bom.{json,xml}` at `package`) | mat-10 (D27) | `core/pom.xml`; `research/reproducible-builds-evidence.md` §4; `core/target/bom.json` (CycloneDX 1.6, 2026-12-16T18:40:55Z) | report-only provenance artifact |
| D-2 | OWASP `dependency-check-maven:13.0.0` `check`, CVSS≥7, opt-in `security-scan` profile (needs `NVD_API_KEY`; fails `NvdApiException` without it — verified) | mat-10 | `core/pom.xml` security-scan profile; `maturity-baseline.md` §9 | opt-in gate; schedule/dispatch lane only |
| D-3 | Trivy `vulnerability-scan` CI job (`trivy-action@v0.36.0`, HIGH/CRITICAL, ignore-unfixed; exit-code 1 on push/schedule/dispatch, report-only on PR) + weekly cron; dep-check Maven lane on schedule when `NVD_API_KEY` secret exists | mat-10b | `.github/workflows/ci.yml` :91-119 | blocking-ish CI lane (non-PR events); **NVD_API_KEY repo secret still must be added by repo admin to activate the dep-check lane — open operational item** |
| D-4 | Advisory API-compat check: `japicmp-maven-plugin:0.28.0` `cmp` at `verify`, all break flags false + `onlyModified`, baseline via `core/japicmp-baseline.sh` (exec-maven-plugin worktree build of `HEAD~1`, never fails build); report → `core/target/japicmp/japicmp-compat-report.*` | ki-06 (D17 option a) | `core/pom.xml`; `core/japicmp-baseline.sh`; reproducible-builds-evidence §4 | **advisory only — never fails build**; flip-to-required-after-baseline has NO scheduled step (GAP G-2, §Part 3) |
| D-5 | Blocking documentation CI gate: `tools/docs/check-docs.sh` = markdownlint-cli2 + check-links.py + check-mermaid.mjs in a dedicated `docs` job in `ci.yml` (doc-05, D25 option b) | doc-05 | `tools/docs/`; `.github/workflows/ci.yml` docs job; last green run at mat-12a: 258 files, 0 issues, 20 mermaid blocks | blocking on every CI run (stronger than §17's G-docs, which is exec-mgmt DOC-10's concern) |
| D-6 | Maven test-profile tiers (D21): `test.excluded.groups=slow,concurrency,integration` default-excluded; opt-in `slow-tests`/`concurrency-tests`/`integration-tests`/`all-tests` profiles | mat-06 | `core/pom.xml`; `maturity-baseline.md` §8 | default `verify` unchanged; mat-09 EPIC exit requires one `-Pall-tests` green run (pending, P3) |
| D-7 | PIT mutation testing opt-in `mutation` profile (D23): `pitest-maven:1.30.2` + `pitest-junit5-plugin:1.2.3`, `mutationCoverage@verify`, default `targetClasses=io.github.dp3510.core.builders.env.modules.*`, report-only no thresholds | mat-08 | `core/pom.xml`; smoke run 9 mutations/8 killed | opt-in, report-only |
| D-8 | JMH benchmark suite opt-in `benchmarks` profile (D26): `src/jmh/java`, 6 classes/12 @Benchmark, jmh 1.37 test-scope, `exec:exec` at `verify`; baseline smoke numbers in `maturity-baseline.md` §10 | mat-11 | `core/src/jmh/java`; `maturity-baseline.md` §10 | opt-in measurement; no CI gating/thresholds per D26 (thresholds = GAP G-6) |
| D-9 | Engineering Guarantees Registry — guarantee → enforcing code → proving test map (61 entries, 48 covered / 5 partial / 8 documented-limitation) | mat-12a | `research/guarantees-registry.md`; published `docs/testing/guarantees-registry.md` | release-evidence index; doc-07 will consume it |
| D-10 | Reproducible-builds evidence artifact: pinned-input inventory (zero version ranges, zero external SNAPSHOTs), dated `dependency:tree` convergence snapshot (single-version resolution), SBOM provenance pointers, honest non-bit-reproducibility caveat (`project.build.outputTimestamp` deferred as gated follow-up) | mat-12b | `research/reproducible-builds-evidence.md` | evidence doc, not machinery |
| D-11 | P0–P5 exit-criteria evidence matrix (this document) | mat-12d | `research/mat-12-exit-evidence.md` | program-level exit audit |

Explicitly NOT duplicated here: §17 gate commands, branch/commit/publication plan,
RELEASING.md mechanics, SDK publication steps — all remain §17-owned.

---

## Part 2 — P0–P5 exit-criteria evidence matrix

Phase exit criteria are taken from `sections/04-maturity-program.md` step goals +
acceptance and the roadmap phase goals recorded there (the roadmap's own "exit
criteria" are operationalized per-step; P6's program-level criterion is "all P0–P5
exit criteria evidenced in this plan tree's verification log"). Evidence binds each
criterion to STATUS.md step ids, review files, test counts, and artifact paths.
Verdicts: **MET** / **PARTIAL** (delivered core + named residual) / **GAP** (not
delivered, no scheduled step).

### P0 — Baseline & inventory (mat-01, mat-02)

| Exit criterion | Evidence | Verdict |
|---|---|---|
| Baseline record: test counts, JaCoCo line/branch, build time, flaky list, API surface | `research/maturity-baseline.md` (118 test classes / 975 tests at capture, JaCoCo line 75.12 % / branch 67.33 %, verify 50.1 s, 2 flaky tests named, 311 main files / 306 public types); STATUS mat-01 APPROVED (review-mat-doc-baseline.md) | MET |
| Feature/component inventory anchoring traceability | `research/feature-inventory.md` — 78 interfaces + 11 SPI + 86 modules + 28 commands + 13 builders + 44 models, rename cross-references; STATUS mat-02 APPROVED | MET |

### P1 — Correctness (fix-01..fix-13 + ci-01 + mat-03 + ki-* closure)

| Exit criterion | Evidence | Verdict |
|---|---|---|
| All confirmed defects fixed with regression tests | fix-01..fix-13 all APPROVED with per-step review files (`reviews/review-fix-*.md`) and dated verification entries; `research/p1-exit-review.md`: all 13 confirmed defects verified FIXED-BY | MET |
| Every Priority-A backlog item resolved / deferred-with-rationale / converted-to-decision | p1-exit-review.md: 8/8 verdicted (FIXED-BY / DECISION→ki-02 / DEFERRED-with-rationale / PARTIAL→R-1); residual R-1 (Error escaping `acquirePermit` slot leak) escalated → **ki-16 APPROVED** closes it (`permitGateErrorStillRunsTaskAndConsumesSlot` regression test); remaining deferrals (B-UNREGISTER-TOCTOU, B-DIRECT-POOL-SHUTDOWN, B-PERMIT-FREE-ON-CANCEL, B-TERMINAL-VISIBILITY) recorded with rationale/escalation notes — the criterion explicitly allows deferred-with-rationale | MET (deferrals documented, none silent) |
| `clean verify` green on dev at phase exit | fix-13 sweep 975/0/0; ki wave 1033/0/0; ci-01 GH run 49742159742 SUCCESS on pushed dev | MET (point-in-time; final re-verify still required at publication per §1.2) |

### P2 — Testing infrastructure (mat-04..mat-08)

| Exit criterion | Evidence | Verdict |
|---|---|---|
| Feature→test traceability matrix, 100% of inventoried contracts mapped, gaps explicit | `research/feature-test-matrix.md` — 229 rows; current totals **229 = 220 covered / 7 partial / 2 deferred-none** (mat-09b/c flips landed); STATUS mat-04 APPROVED | MET |
| Coverage report wired into build, baseline recorded, no thresholds (D21) | mat-05: jacoco report formats pinned HTML+XML+CSV, extraction documented in baseline §7; review-mat-05 APPROVED | MET |
| Opt-in Maven test profiles for slow/concurrency/integration tiers | mat-06: `test.excluded.groups` + 4 profiles, default set byte-identical (probe-verified); review-mat-06 APPROVED; baseline §8 | MET |
| Concurrency/state-machine/lifecycle test expansion closing highest-value gaps | mat-07: 25 deterministic tests across 9 files, deferred verdicts explicit; review-mat-07 APPROVED; full verify 1160/0/0 | MET |
| Negative/config coverage sweep — every env builder has a parse-failure test | mat-08: `ModulesNegativePathsTest` 13 tests, inventory 9/9 verified; `HttpClientBuildersTest` +3; review-mat-08 APPROVED; full verify 1176/0/0 | MET |
| D22 JCStress/property-based testing (resolved IMPLEMENT, sequenced after core fixes) | D22 RESOLVED 2026-12-16 "IMPLEMENT, sequenced AFTER all core fixes"; mat-08 honored "no jqwik per D22(a)"; **CLOSED by mat-13 (2026-12-16)** — opt-in `jcstress` Maven profile + `org.openjdk.jcstress:jcstress-core:0.16` (test scope) + 7 `@JCStressTest` classes under `core/src/test/java/io/github/dp3510/core/jcstress/`; full suite green (612/612 acceptable verdicts, 0 interesting/failed/error), profile inactive by default so `mvn clean verify` stays byte-identical; jqwik/property-based leg remains a possible later step per D22 option space | **CLOSED (was GAP-4)** — scheduled sub-step delivered; see STATUS.md mat-13 row + evidence log |

### P3 — Reliability program (mat-09 EPIC → mat-09a..f)

| Exit criterion | Evidence | Verdict |
|---|---|---|
| Phase gate produced detailed sub-steps | `research/mat-09-decomposition.md` — 6 sub-steps (09a harness, 09b/c mat-08 partial closure, 09d module-boundary fault injection, 09e memory-pressure/OOM, 09f network loopback + shutdown-load + soak) | MET |
| Fault-injection harness (kill/throw at module boundaries) | mat-09a `core/src/test/.../fault/` package + `FaultHarnessSmokeTest` 25 tests; review-mat-09a APPROVED; full `mvn test` 1277/0/0 | PARTIAL — harness + smoke landed; the actual kill/throw boundary tests are mat-09d (**in flight**, sibling agent) |
| mat-08 deferred partials closed | mat-09b (4 loader/adapter test files, 46 tests) + mat-09c (7 command/setter/sink test files, 30 tests); reviews APPROVED; matrix now 220/7/2 — all actionable partials closed, only IFC-* transitive markers remain | MET for 09b/c scope |
| Memory-pressure tests | ki-10 degraded-mode seams exist; mat-09e module-level pressure-drive + injected-OOM legs **in flight** (sibling agent) | PARTIAL — pending mat-09e |
| Network-failure matrix (connect/timeout/TLS/DNS), shutdown-under-load, bounded soak | mat-09f (9f-1 loopback matrix, 9f-2 shutdown-load, 9f-3 tagged soak) **not started** | GAP (scheduled, not delivered) |
| EPIC exit: all six sub-steps APPROVED + `clean verify` AND `-Pall-tests` green + soak invariants recorded | mat-09d/e/f pending; no `-Pall-tests` run on record; last full clean verify predates mat-09 test files | **NOT MET — P3 open** |

### P4 — Compatibility & security program (mat-10, mat-10b)

| Exit criterion | Evidence | Verdict |
|---|---|---|
| Vulnerability scanning + SBOM (D27) | mat-10: CycloneDX SBOM always-on + dep-check `security-scan` profile; mat-10b: Trivy CI lane + weekly schedule + dep-check schedule lane; both APPROVED (review-mat-10, review-mat-10b) | MET (with operational note: NVD_API_KEY secret activation pending repo admin) |
| API-compat gate (D17) | ki-06: japicmp advisory check live at `verify`, report generated; review-ki-06 APPROVED | PARTIAL — delivered **advisory-only** per D17(a); the "becomes required after baseline" flip has no scheduled step (**GAP-2**) |
| SDK compat matrix | Delegated per spec to exec-mgmt §15: SDK-01 API ledger + SDK-02..09 migration all IMPLEMENTED+APPROVED (exec-mgmt STATUS); core-side API surface inventoried in `concurrency-contracts-time.md` claim V | MET via §15 (re-verification against final core snapshot required at publication — §1.2 G-sdk-verify) |
| Dependency convergence (Maven versions alignment) | mat-12b verified: **NOT DELIVERED** — no versions-maven-plugin, no enforcer requireUpperBoundDeps/dependencyConvergence, no convergence audit doc; dated `dependency:tree` snapshot in reproducible-builds-evidence §3 is first evidence only | **GAP-1** — escalated by mat-12b (evidence doc §5, STATUS 2026-12-16); needs its own gated sub-step or explicit deferral |
| `research/compat-matrix.md` (mat-10 touches artifact) | Never produced; de-facto substitute = API surface inventory (claim V) + japicmp report | **GAP-3** — absent artifact |

### P5 — Performance program (mat-11 EPIC)

| Exit criterion | Evidence | Verdict |
|---|---|---|
| JMH micro-benchmarks for named hot paths | mat-11: `src/jmh/java`, 6 classes / 12 @Benchmark covering checkpoint(), permit acquisition, progress render, log print + D26 additions (metrics recording, loopback HTTP send); probe run green 12 methods × 5 forks; baseline numbers → `maturity-baseline.md` §10; review-mat-11 APPROVED | MET |
| Allocation profiling (JFR/async-profiler) + contention profiling on named locks | `maturity-baseline.md` §10 explicitly records: "allocation/contention profiling reports (JFR/async-profiler) — not wired; recorded for the mat-12 EPIC decomposition" | **GAP-6** — not delivered; was "where feasible" scope, never scheduled as a sub-step |
| Regression thresholds wired into CI or documented manual gates | §10: "regression thresholds: none yet (D26 — documented manual gate). Suggested follow-up at the mat-12 close-out: capture one full-param run as reference baseline and decide whether thresholds become a nightly/manual gate" | PARTIAL — D26 deferred CI gating by decision; threshold *policy* not yet documented (only smoke numbers exist). Candidate mat-12 follow-up, not silently absorbed |

### P6 / program-level — mat-12 EPIC (this step's own criterion)

| Exit criterion | Evidence | Verdict |
|---|---|---|
| Guarantees Registry: guarantee → enforcing code → proving test | mat-12a: `research/guarantees-registry.md` 61 entries + published `docs/testing/guarantees-registry.md`; check-docs.sh green | MET (5 partial + 8 documented-limitation honestly marked) |
| Docs consistency pass consuming doc-01..06 | mat-12c **in flight** — `research/docs-consistency-report.md` not yet present at mat-12d authoring time | PENDING (sibling) |
| Reproducible-builds evidence | mat-12b: `research/reproducible-builds-evidence.md` | MET |
| Release-verification delta | this document, Part 1 | MET |
| **Program exit: all P0–P5 exit criteria evidenced in this plan tree's verification log** | see residual GAP list below | **NOT YET SATISFIED** |

---

## Residual GAPs for the orchestrator/user (honest enumeration — nothing fabricated)

| ID | Gap | Origin | Suggested disposition |
|---|---|---|---|
| GAP-1 | **Dependency convergence not delivered** — no versions-maven-plugin / enforcer `requireUpperBoundDeps` / convergence audit; only a dated `dependency:tree` snapshot exists | mat-10 spec sub-item; mat-12b escalation (STATUS 2026-12-16, evidence doc §5) | New gated sub-step (build change) or explicit user deferral |
| GAP-2 | **japicmp "becomes required" flip unscheduled** — advisory report exists; D17's post-baseline required-flip has no step; baseline artifact `core/japicmp-baseline.sh` defaults to `HEAD~1` (no release tags yet) | ki-06 / D17; mat-12b escalation | Schedule flip step after first tagged baseline, or record deferral |
| GAP-3 | **`research/compat-matrix.md` absent** — mat-10 touches artifact never produced; claim-V inventory + japicmp report are de-facto substitutes | mat-10 spec | Produce doc or amend spec record |
| GAP-4 | **D22 JCStress/property-based testing** — resolved IMPLEMENT-after-fixes, zero scheduled steps, zero deps in pom | D22 resolution 2026-12-16; mat-07/mat-08 notes | **CLOSED 2026-12-16 by mat-13** — `jcstress` profile + jcstress-core 0.16 + 7 stress classes; suite green; no deferral needed |
| GAP-5 | **P3 incomplete** — mat-09d (module-boundary fault injection), mat-09e (memory-pressure/OOM), mat-09f (loopback network matrix + shutdown-load + bounded soak) pending/in-flight; EPIC exit also requires one `clean verify` + `-Pall-tests` green run and recorded soak invariants | mat-09 decomposition §EPIC exit criteria | Complete mat-09 wave, then run gate-exit verification |
| GAP-6 | **P5 profiling + thresholds** — JFR/async-profiler allocation & contention profiling not wired (self-recorded in baseline §10); regression-threshold policy undocumented (D26 deferred CI gating; only smoke baseline numbers exist) | mat-11 / maturity-baseline §10 | mat-12 follow-up sub-steps or explicit deferral; optionally capture full-param `-Pbenchmarks verify` reference run |
| GAP-7 | **mat-12c docs-consistency report pending** — sibling in flight at authoring time | mat-12 decomposition wave B | Await sibling output; mat-12e bookkeeping |
| OPS-1 | **NVD_API_KEY repo secret** must be added by repo admin to activate the dep-check schedule lane (graceful skip otherwise) | mat-10b | Repo admin action, outside plan tree |
| OPS-2 | Deferred-none API surface: `LxSubtaskInt` + `LxBatchGeneratorInt` — consumer contracts with zero core call sites; reserved/dead-API decision flagged (mat-07 deviation log, matrix gap backlog) | mat-07 escalation | doc-07 or API-decision step |
| OPS-3 | Publication-time re-verification: fresh `clean verify` + `clean install` + release-shape dry run + SDK re-verify against final snapshot (§17.4.5) — all pending by design | §17 | Publication stage |

## Verdict

- **P0: MET. P1: MET. P2: MET (GAP-4 closed by mat-13 on 2026-12-16). P3: OPEN (09d/e/f pending). P4: PARTIAL (GAP-1/2/3). P5: PARTIAL (GAP-6).**
- The mat-12 program-level exit criterion ("all P0–P5 exit criteria evidenced in this
  plan tree's verification log") is **NOT YET SATISFIED** — residuals are enumerated
  above for the orchestrator; this step reports, it does not fix.
