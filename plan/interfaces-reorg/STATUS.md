# STATUS — interfaces-reorg

- slug: interfaces-reorg
- title: Split flat `interfaces` package into role-based subpackages
- type: refactor (package restructure, public API break accepted — beta)
- purpose branch: dev (public repo rules apply)
- created: 2026-12-16

## Decisions locked

- Compat: BREAK packages (no stubs) — user, 2026-12-16.
- Grouping: BY ROLE per core convention — user, 2026-12-16.

## Steps

| id | stage | state | review | notes |
|----|-------|-------|--------|-------|
| r-01 | research | DONE | - | role-classification.md — 79 files, 11 subpackages proposed, 221 files/672 imports blast radius |
| plan | planning | DONE | user approved 2026-12-16 | grouping in sections/01-execution-plan.md |
| ir-01 | implementation | DONE+COMMITTED | APPROVED (review-ir-01.md r1; reviewer re-ran clean verify — 975/0/0; 78/78 mapping exact) | commit 384e1b9 on dev — 302 files, +785/−763; unpushed |
| ir-02 | docs | APPROVED r3 | APPROVED (review-ir-02.md r3) | 3 r2 residuals verified fixed; CHANGELOG sweep clean; diff docs-only, --check clean |
| ir-03 | verification | APPROVED r3 | APPROVED (review-ir-02.md r3) | reviewer re-ran clean verify: BUILD SUCCESS 975/0/0/0 |
| pub | publication | PENDING | - | commits on dev; push only on explicit request |

## Evidence log (append-only)

- 2026-12-16 intake: user requested interface subdirectories; clarified compat=break,
  grouping=by-role. Plan tree created. No code touched.
- 2026-12-16 research: role-classification.md complete — 79 files, 11 subpackages proposed.
- 2026-12-16 user gate: APPROVED 11-subpackage grouping; LxConfigurableInt → configuration.
- 2026-12-16 ir-01 IMPLEMENTED: 78 files `git mv`'d into 11 subpackages per research §3
  (actual file count is 78, not 79 — mapping table has 78 rows and matches the tree exactly;
  lifecycle=9, configuration=10). Package lines rewritten; 11 moved files gained cross-subpackage
  imports (commands→lifecycle, configuration↔execution, execution→progress, performance→
  lifecycle/terminal, terminal→commands). Scripted rewrite updated 222 importer files
  (217 java incl. src/test + expl/consumer-maven, 6 docs .md; 677 import references) — zero
  remaining `io.github.dp3510.core.interfaces.<Lx*Int|Processing>` old-package refs.
  `docs/2.0.0/migration.md` left untouched: its `interfaces.X` tokens are historical rename-table
  shorthand, not FQN imports (flagged for ir-02 docs audit). No module-info.java exists.
  PublicCoordinatesTest/BackwardCompatibilityTest needed no edits (prefix assertion still holds;
  imports rewritten by script). CHANGELOG.md Breaking entry added under 2.0.0-beta-01.
  Verification: `mvn -B -ntp -f core/pom.xml clean verify` → BUILD SUCCESS, Tests run: 975,
  Failures: 0, Errors: 0, Skipped: 0. `expl/consumer-maven` compiles clean after
  `mvn install -DskipTests` of core. `git diff --check` and `git diff --cached --check` clean.
  Note: `git mv` staged the 78 renames (index holds them); working tree holds content edits —
  publication step must `git add -A` the modified importers before committing.
- 2026-12-16 ir-01 REVIEW (round 1): APPROVED — reviews/review-ir-01.md. Reviewer
  independently verified: 78/78 files match research §3 mapping exactly (programmatic);
  zero top-level leftovers, zero flat package decls, zero stale old-package refs outside
  plan/ evidence snapshots; 20 moved files diffed vs HEAD = package line + imports only
  (11 files gained cross-subpackage imports, as claimed); all 222 importer diffs are
  import-only except 5 correct FQN updates; PublicCoordinatesTest/
  BackwardCompatibilityTest assertions intact; CHANGELOG accurate; reviewer re-ran
  `mvn -B -ntp -f core/pom.xml clean verify` → BUILD SUCCESS, Tests run: 975,
  Failures: 0, Errors: 0, Skipped: 0; both `git diff --check` variants clean.
  Non-blocking: execution-plan summary table counts (lifecycle 10/config 9) differ from
  authoritative §3/actual (9/10); untracked AGENTS.md + orch/ at repo root must NOT be
  swept into the publication commit; index (staged renames) + worktree (importer edits)
  must be committed together on dev.
- 2026-12-16 ir-02b scope DONE (docs actuality audit): 27 files audited under
  docs/2.0.0/{execution,performance,terminal,network,logging,architecture}/** +
  known-issues.md; findings+fixes in research/ir-02b-docs-audit.md. 8 issues fixed
  (subpackage references in contracts/batch-strategies/perf-module/architecture×2,
  missing HTTP_RESPONSE_MAX_BODY_BYTES row in network/README, incomplete seeded-module
  list in known-issues, stale "no Int suffix" SPI phrasing ×2). Interfaces-reorg
  fallout was already handled by the ir-01 scripted rewrite (all snippet imports use
  the new subpackages); fix-01..fix-13 behaviors re-verified as documented.
  Open questions logged (sec-stats/allsec-stats description mismatch; metrics
  interfaces catalog grouping). `git diff --check` clean. ir-02a scope untouched.
- 2026-12-16 ir-02a scope DONE (docs actuality audit): arguments/** (~117 files,
  env-var table cross-checked against all module/client builders), components/**
  (43 files), conventions/**, usage/**, integration/**, top-level docs
  (getting-started/migration/platform-support/docs-README), root docs
  (README/RELEASING/CONTRIBUTING/CODE_OF_CONDUCT/SECURITY/STYLE_GUIDE) and expl/**
  audited against source; findings+fixes in research/ir-02a-docs-audit.md. 12
  issue groups fixed (startWithResult→start ×4 arg pages, perf-module package
  correction, bootstrap progress 13→14 units ×2, CoreRuntimeStatus missing
  fields, LogOutputModule sink contract ×2, PerformanceMonitorModule missing
  fields/return type, migration.md role-subpackage targets ×3, root README
  Terminal*/TerminalModule names, expl vault class names ×2, expl downstream
  link/ShutdownController/nested-session claim). Open questions logged
  (arguments README "since 1.5.0" nuance; CHANGELOG.md stale names observed —
  outside both ir-02 scopes, flagged for follow-up). `git diff --check` clean.
  ir-02b scope untouched.
- 2026-12-16 ir-02+ir-03 REVIEW (round 1): CHANGES_REQUESTED —
  reviews/review-ir-02.md. Reviewer verified: diff is 24 docs/markdown files only
  (no code/interfaces), `git diff --check` clean; ~20 accuracy spot-checks all pass
  (TOTAL_STEPS=14/skipped=7, LxProgressControllerInt, all *Module classes,
  LxNonInteractiveCommandInt vs LxCommandInt command split, HTTP_RESPONSE_MAX_BODY_BYTES
  row, seeded-modules list vs ModuleManagerModule, 78/11/91 interface counts,
  subpackage FQNs resolve); residual greps clean for docs//expl//README; reviewer
  re-ran `mvn -B -ntp -f core/pom.xml clean verify` → BUILD SUCCESS, 975/0/0/0.
  BLOCKING: CHANGELOG.md edits fixed ~10 stale names but left ~13 residuals
  (`CoreStarter`, `CoreBootstrap`, `Terminal.stop()`, `TerminalInputStream`,
  `TerminalSessionCaptureController`, `ShutdownController.shutdown`,
  `TerminalProgressRunner.processing`, `PerformanceMonitor` ×3, `HttpRequestSender`)
  incl. line 24 in [2.0.0-beta-01] Breaking; [1.4.5] historical section correctly
  untouched. Non-blocking: CHANGELOG edits unattributed in audit logs (scope gap);
  root README rewrite larger than ir-02a's logged 2 edits (content verified accurate).
  One focused re-review of CHANGELOG residuals required after fix.
- 2026-12-16 ir-02 REVIEW round 2 (B1 re-check): CHANGES_REQUESTED —
  reviews/review-ir-02.md (round-2 section appended). All round-1 B1 items and the
  orchestrator's second-sweep fixes verified correct against source
  (PerformanceLineBuilderModule, PerformanceModule/Builder/PERFORMANCE_MODULE key,
  SslSetterModule ×2; PerformanceConfigurations*/PERFORMANCE_CONFIGURATIONS confirmed
  absent). `git diff --check` clean; edits confined to `- Unreleased` sections;
  [1.4.5] and the line-31 historical "moved from" record untouched; `:81`
  `CommandSetter`→`CommandSetterModule` rename statement correctly keeps old name.
  Reviewer ran exhaustive sweep: all 155 unique backticked identifiers in
  CHANGELOG lines 6–371 checked against src/main/java — 3 residual misses remain:
  `Environment` (:210 → EnvironmentModule/LxEnvironmentInt), `FileLogSink` (:225 →
  FileLogSinkModule, owns FLUSH_EVERY_LINES=10), `CLIENTS_CONFIGURATIONS` (:286 →
  CLIENTS_MODULE; zero src hits for the old key, real key at
  NetworkRequestSenderModule.java:155). Focused re-check of 3 lines suffices after fix.
- 2026-12-16 ir-02 REVIEW round 3: APPROVED — reviews/review-ir-02.md (round-3
  section). All 3 r2 residuals verified fixed (`EnvironmentModule` :210,
  `FileLogSinkModule` :225, `CLIENTS_MODULE` :286); `git diff --check` clean; last
  diff hunk ends before [1.4.5] (line 372), all edits in Unreleased sections.
  ir-02 and ir-03 both APPROVED. Publication step may proceed: commit the 24-file
  docs diff on dev; do NOT include untracked AGENTS.md/orch/.
