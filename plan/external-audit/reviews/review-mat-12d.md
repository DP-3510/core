# Review — mat-12d (release-verification delta + P0–P5 exit-criteria evidence matrix)

- Reviewer: independent reviewer subagent
- Date: 2026-12-17
- Artifact under review: `plan/external-audit/research/mat-12-exit-evidence.md` (184 lines, new) + STATUS.md evidence-log append (line 207)
- Spec: `research/mat-12-decomposition.md` §mat-12d; `plan/execution-management/sections/17-verification-publication.md` (§17)

## Verdict: APPROVED

## 1. §17 mapping accuracy — VERIFIED

Spot-checked all four cited anchors against `sections/17-verification-publication.md`:

- §17.1 "Verification commands" exists (:7) with the exact commands quoted (core `clean verify`, `-Prelease -Dgpg.skip=true` dry run, SDK verify, Java 21/`-Xlint:all -Werror`, TestSupport conventions).
- §17.2 "Per-step verification gates" exists (:39) with all 7 gates the doc names — G-compile/G-test/G-verify/G-install/G-release-shape/G-docs/G-sdk-verify — and the STATUS.md evidence-log rule (:54).
- §17.3 "Step-level verification notes" exists (:59) covering the risk areas listed.
- §17.4 "Publication plan" exists (:68) with 4.1 branches `2.0.0-beta-01` from `dev` HEAD with HEAD re-resolution (:73), 4.4 single push point (:108), 4.5 prerequisites checklist including `clean install` + release-shape + SDK re-verify (:116-124). Every claim in evidence-doc §1.1/§1.3 checks out.

Gate-by-gate table (§1.2) is honest: G-release-shape correctly marked NOT RUN (it is a publication-time dry run per §17.2/§4.5); G-install/G-sdk-verify correctly flagged PARTIAL-with-mandatory-rerun, including the real SDK-01 provenance caveat (core jar built from `295d4cd` + uncommitted tree). The claim that a fresh full `clean verify` is REQUIRED before push is accurate — last recorded full verify is mat-08's 1176/0/0 and mat-09 test files have since landed.

Minor nit (non-blocking): §17's own file header still reads `Status: DRAFT (planning)` while the evidence doc calls it "APPROVED-EXECUTING" — that is the plan-tree status (PLAN.md:195), not the section header. Harmless.

## 2. Exit verdicts vs STATUS.md — VERIFIED

- **P0 MET** — maturity-baseline.md numbers reproduced exactly: 118 `*Test.java` / 975 `@Test` (:12-17), JaCoCo line 75.12 % / branch 67.33 % (:29-30), verify 50.132 s (:63), 311 files / 306 public types (:81). mat-01/mat-02 rows APPROVED.
- **P1 MET** — p1-exit-review.md exists; mat-03 row confirms 13/13 FIXED-BY + 8/8 Priority-A verdicted; R-1 residual closed by ki-16 APPROVED (STATUS:88, regression test named). Deferrals documented, none silent.
- **P2 — GAP-4 real.** D22 resolved "IMPLEMENT, sequenced AFTER all core fixes" (sections/02:198). Grep confirms zero `jcstress`/`jqwik` in `core/pom.xml` and zero scheduled step/deps anywhere in PLAN.md, sections/, or the mat-12 decomposition. mat-07/mat-08 STATUS rows explicitly record honoring the D22 scope boundary. Calling P2 "MET except GAP-4" is fair — the phase's own steps delivered; the resolved-but-unscheduled decision is correctly escalated, not absorbed.
- **P3 OPEN** — matrix totals independently confirmed at feature-test-matrix.md:463 (`229 = 220 covered / 7 partial / 2 deferred-none`), matching the doc's claim. mat-09d/e/f pending/in-flight per STATUS; EPIC exit requirements (clean verify + `-Pall-tests` + soak invariants) correctly stated as unmet.
- **P4 PARTIAL** — GAP-1 matches mat-12b's recorded escalation verbatim in reproducible-builds-evidence.md §5 (:176-184: no versions-maven-plugin, no enforcer convergence rule, snapshot is evidence-not-enforcement). GAP-2 confirmed: japicmp in `core/pom.xml`:287-291 has every `breakBuild*` flag false + `onlyModified` — genuinely advisory; flip unscheduled. GAP-3 confirmed: no `compat-matrix.md` anywhere in the repo.
- **P5 PARTIAL** — GAP-6 matches maturity-baseline.md:239 verbatim ("allocation/contention profiling reports (JFR/async-profiler) — not wired"). JMH delivery real (`core/src/jmh/`, pom jmh 1.37, mat-11 APPROVED). Threshold-policy PARTIAL is honest (D26 deferred CI gating; only smoke numbers).
- **Program exit NOT YET SATISFIED** — correct and appropriately conservative; 7 GAPs + 3 OPS items enumerated.

## 3. Delta items — spot-checked, all real

- D-4 japicmp: `core/pom.xml`:253-292 (`japicmp-maven-plugin` 0.28.0, `japicmp-baseline.sh` exists on disk, exec-maven-plugin worktree baseline, report-only flags) ✓
- D-1 CycloneDX: `core/pom.xml`:341-342 (`cyclonedx-maven-plugin` 2.9.3 `makeAggregateBom`) ✓
- D-5 doc-CI: `.github/workflows/ci.yml`:65 `docs:` job + :89 `bash tools/docs/check-docs.sh`; `tools/docs/` suite present ✓
- D-3 Trivy: ci.yml:108 `trivy-action@v0.36.0`, :131 NVD_API_KEY graceful-skip lane ✓
- D-9 guarantees registry + D-10 reproducible-builds evidence: both files exist as cited ✓

## 4. Honesty check — PASS

No exit criterion marked MET that isn't. Every PARTIAL/GAP carries a named residual and origin. The doc correctly refuses to mark the program exit satisfied. The one sequencing deviation — mat-12d spec lists `deps: mat-12a, mat-12b, mat-12c` and decomposition says "strictly last substantive step," yet mat-12c (`docs-consistency-report.md`) does not exist at authoring time — is disclosed openly as GAP-7/PENDING rather than hidden. Acceptable for a reporting step; orchestrator should confirm mat-12c actually lands before mat-12e close-out.

## 5. Scope check — PASS

Only new file is `plan/external-audit/research/mat-12-exit-evidence.md`; STATUS.md change is the single dated evidence-log entry (:207) plus the step's IMPLEMENTED note. No src/, pom, or ci.yml changes attributable to this step (the large dirty worktree is the whole uncommitted epic, not mat-12d). No commits made.

## Non-blocking notes for orchestrator

1. mat-12c was still in flight when mat-12d ran (spec ordering deviation, disclosed as GAP-7) — ensure it completes before mat-12e bookkeeping.
2. §17 section header still says DRAFT; consider updating to match plan-tree APPROVED-EXECUTING status at publication prep.
3. GAP-4 (D22 JCStress) is the most consequential open item: a RESOLVED-IMPLEMENT decision with zero scheduled work — needs an explicit schedule-or-defer decision.
