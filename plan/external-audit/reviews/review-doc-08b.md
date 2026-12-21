# Review — doc-08b (migrate feature deep-dives → docs/core/{execution,performance,network,logging,terminal}/)

- Reviewer: independent reviewer subagent
- Date: 2026-12-16
- Artifact under review: `docs/core/{execution,performance,network,logging,terminal}/` (27 new files), `docs/core/README.md`, `docs/MIGRATION_MAP.md` rows, inbound-link updates in core pages + `docs/architecture/README.md`
- Spec: `plan/external-audit/research/doc-07-decomposition.md` §doc-08b

## Verdict: CHANGES-NEEDED

The migration itself is complete, accurate, and verified — but two already-final
evergreen pages still carry stale pointers/claims that this step made false, and
the implementer did not flag either. Both fixes are small.

## 1. Migration completeness — VERIFIED

`find` comparison of `docs/2.0.0/{execution,performance,network,logging,terminal}/`
vs `docs/core/` counterparts: identical file lists, 10 + 10 + 2 + 4 + 1 = 27 pages,
zero missed, zero wrongly duplicated (no `docs/core/` copies of files that stayed
behind, no leftover originals deleted — copy semantics confirmed: all `docs/2.0.0/`
files still present).

`docs/MIGRATION_MAP.md:30,32,33,34,35` — all five rows marked `migrated (doc-08b)`
and the described targets/counts match reality exactly (execution "README + 9
pages + examples/" = 10 files; performance same; network 2; logging 4; terminal 1).

Full-diff audit of all 27 file pairs: every hunk is either (a) a link repoint
(`../usage/` → `../../guides/`, `../components/X.md` → `../../2.0.0/components/X.md`
or an evergreen `docs/core/` owner, `../arguments/` → `../../2.0.0/arguments/`,
`../known-issues.md`/`../platform-support.md` → `../../operations/`), (b) the
added `**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16` footer, or (c) the
two disclosed stale-content fixes. No silent content drift anywhere.

## 2. Spot-checks vs current source — VERIFIED

- **execution/configuration.md** — "All thirteen variables" claim confirmed:
  `builders/env/modules/ExecutionModuleBuilder.java` parses exactly 13 unique
  `EXECUTION_MODULE_*` vars (grep of quoted literals), including
  `EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS` at builder :110 (long ≥ 0,
  default 0 — matches the added table row at doc :145). `twelve`→`thirteen` fix is
  correct and necessary.
- **performance pages** — 35 `PERF_*` env vars confirmed: 36 quoted `"PERF_*"`
  literals in source minus the `"PERF_METRICS"` prefix constant = 35, matching the
  35 `docs/2.0.0/arguments/perf-module/PERF_*.md` pages the docs cite. The two
  `PERFORMANCE_MODULE_STATS_LOG_*` vars also confirmed in source.
- **logging** — 14 `FILE_LOGGING_*` env vars confirmed (15th quoted literal is the
  `FILE_LOGGING_MODULE` module key, not a var), matching the 14 argument pages.
- **Anchors** — `multi-task-and-cancellation.md` heading `## Abandon watchdog
  (opt-in)` (:120) produces the `#abandon-watchdog-opt-in` anchor that
  `operations/known-issues.md:181` and the new configuration row link to.
- **Class names** — `ExecutionModuleBuilder`, `PerformanceTuningModule`,
  `PerformanceModule`, `NetworkRequestSenderModule`, `HttpResponseBodyBudgetModule`
  (new ur-15 row correctly added to `core/network/README.md` component table) all
  exist in source.
- Borderline repoint targets all resolve: `core/module-registry.md`,
  `core/output-and-progress-conventions.md`, `guides/`, `operations/`,
  `2.0.0/arguments/`, `2.0.0/components/`, `2.0.0/conventions/`.

## 3. Link integrity — VERIFIED (check-docs.sh GREEN)

`bash tools/docs/check-docs.sh` → `docs checks: OK`: markdownlint 0 issues in 304
files, internal link check OK (0 violations), mermaid OK (20 blocks), freshness OK.
The 18 freshness WARNs are all `2026-12-17` footer dates in doc-08a's
`guides/`+`operations/` pages — **not** doc-08b's pages (which uniformly use
2026-12-16). Worth a program-level note: doc-08a future-dated its footers by one
day; harmless warning, not this step's defect.

Repointed links spot-verified to resolve: `core/network/README.md` →
`../network-request-sender.md`, `../output-and-progress-conventions.md`;
`core/execution/contracts.md` → `../module-registry.md`;
`core/terminal/README.md` MD036 fix (`**Main**` → `### Main` etc.) confirmed in
diff and lint-clean.

## 4. Borderline `docs/architecture/README.md` edit — APPROPRIATE

`docs/architecture/README.md:307` links `[../core/execution/]` and `:389`
`[../core/performance/]` — both resolve to the new canonical locations. Correct
repoint for an inbound-link update; within reasonable borderline scope.

## 5. Zero `docs/2.0.0/` modifications attributable to doc-08b — VERIFIED

`git diff docs/2.0.0/` shows 9 modified files, but every hunk is a **content**
update from other waves, not migration edits: ur-11 log-event pipeline sections
(`components/LogOutputModule.md`, `components/ProcessingResult.md`,
`logging/README.md`), ur-13 `RegistryOperationEvent` note (`ProcessingResult.md`),
ur-15 aggregate body budget (`components/NetworkRequestSenderModule.md`,
`network/README.md`, `network/error-model.md`), `registry-manager` fixed-root row
(`architecture/module-orientation.md`), `HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES`
arg page + index row (`arguments/README.md` + new untracked page),
`SecretManagerModule.md` empty-key note. None touch link targets or the migrated
areas' frozen content. Consistent with the "copy semantics, zero 2.0.0 edits"
claim.

## 6. Footers — VERIFIED

All 27 migrated pages carry `**Last verified:** 2.0.0-beta-01-SNAPSHOT —
2026-12-16` (grep count: 27/27 in the five subtrees; 37/37 across all of
`docs/core/` including the 10 earlier gap-fill pages).

## Required changes (CHANGES-NEEDED)

1. **`docs/README.md` IA table is now false.** The `core/` row (~line 20) still
   says feature deep-dives "still pending migration from `docs/2.0.0/`" —
   directly contradicted by this step. Flip to populated/migrated status like
   `docs/core/README.md` was. Relatedly, reading-order items 1 and 3 (~lines 44,
   48) still route new users through `2.0.0/execution/` and `2.0.0/terminal/`;
   at minimum the execution/terminal pointers should target `core/` (the
   `2.0.0/usage/` staleness there is doc-08a's residue, but items naming the
   just-migrated areas are this step's).
2. **`docs/guides/migration.md:332,338,343,348`** — four "Docs:
   `docs/2.0.0/{execution,performance,network,logging}/`" pointers in §9 now
   direct readers to the frozen snapshot instead of the canonical
   `docs/core/*` trees. Repoint to `docs/core/{execution,performance,network,
   logging}/`. (guides/ is doc-08a's file, but its targets moved under it in
   this step; the implementer flagged `reference/configuration/README.md:189`
   for the same class of issue but missed these four plus the index above.)

## Non-blocking notes

- `docs/reference/configuration/README.md:189` confirmed still linking
  `../../2.0.0/execution/` — implementer's flag accepted; correctly deferred to
  doc-08c/d per scope.
- `docs/2.0.0/` modified files in the working tree are all attributable to other
  in-flight steps (ur-11/13/15 content, ki closure); none to doc-08b.
- All 27 diffs are purely mechanical link/footer/stale-fix edits — copy
  semantics held with zero content drift, exactly as specified.
