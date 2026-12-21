# Review — ur-16 (DEV-004 no-BC policy + break/migration inventory)

**Verdict: CHANGES-NEEDED** (r1)

Scope reviewed: `plan/universal-registry/research/break-inventory.md` (new),
`CHANGELOG.md` diff, `docs/2.0.0/` diffs (5 files, not 4 as reported),
`core/target/japicmp/default-cli.xml`, spec `sections/01-architecture-plan.md`
ur-16 (~:472-495), and cross-checks against `reviews/review-ur-*.md`,
`STATUS.md`, `docs/MIGRATION_MAP.md`, `docs/DOCUMENTATION_STANDARDS.md`,
`plan/external-audit/reviews/review-doc-02.md` / `review-doc-04a.md`.

## Verified claims

1. **japicmp claim — VERIFIED.** `core/target/japicmp/default-cli.xml` exists
   (regenerated 2026-12-16 18:29). `changeStatus` counts: 8 MODIFIED / 1944 NEW /
   449 UNCHANGED / **0 REMOVED**; `binaryCompatible="false"` count = 0. The 22
   `REMOVED` grep hits are `javaObjectSerializationCompatibleAsString="field
   removed"` attributes on UNCHANGED enum classes plus the NEW `REMOVED` enum
   constant in `RegistryEntryState` — serialization noise as claimed (the
   inventory's "$VALUES-style" phrasing is loose but the substance — no API
   removals — is correct).
2. **No-pom-change claim — plausible.** ki-06 japicmp wiring is report-only;
   `core/pom.xml` shows only unrelated in-flight modifications. Not re-verified
   line-by-line; low risk.
3. **CHANGELOG header — correct.** `[2.0.0-beta-01] - Unreleased` matches the
   file's Keep-a-Changelog convention; bullets sit under `### Added`/`### Changed`.
   **Count inaccuracy (trivial):** the diff adds **5** `### Changed` bullets
   (ProcessingResult rewire, getRegistryStore accessors, empty-key rejection,
   fixed-root pair validation+atomic batch, registry-op event payload), not 4
   as the implementer report/STATUS claim.
4. **§C non-changes — consistent** with review files: ur-12 comment-only
   dispositions, ur-08b/08c NOT-A-REGISTRY, ur-09 comment-only, ur-10
   contracts-only, ur-11 private-method removals only.

## Findings — why CHANGES-NEEDED

### F1 (blocking): §B divergence list is incomplete — at least 3 consumer-observable changes from ur-05/07/08a are missing

The DEV-004 policy requires *every* consumer-observable behavior change be
documented; break-inventory §F claims full coverage. Missing:

- **~30 extra INFO log lines at terminal construction** (ur-07, review-ur-07.md:41:
  "one `register()` result per `placeCommand`, on top of the existing 'was
  placed' line ... noted for the record"). This is new log *volume* on a hot
  consumer-visible path — the same class of change B5 carefully documents for
  registry-op lines, but it appears nowhere in §B/§C/§D. Not a "house-rules
  non-regression" excuse: the inventory's own standard is consumer-observable
  change, and downstream log parsers/sinks see ~30 new lines per startup.
- **Duplicate workload registration now emits TWO log lines** (ur-08a O1,
  review-ur-08a.md:137-139): the store's WARNING "keyed entry already
  registered" plus the module's ERROR "already registered", vs one line on the
  CHM path. B6 says the rejection "keeps the same error shape" — true for the
  returned `ProcessingResult`, false for emitted log volume/content. Same for
  ur-05 O6 (review-ur-05.md:48): the exists/register race now surfaces a store
  WARNING where `putIfAbsent` was silent.
- **`exists()`→`replace()` upsert semantics change** (ur-05 O1,
  review-ur-05.md:43): universal `replace` is upsert — a concurrent
  remove+replace can resurrect a removed entry where CHM `replace` returned
  false on absent. Documented in code comments and deferred to ur-09's
  concurrency doc, but it is a genuine behavioral divergence (check-then-act
  contract weakened) and belongs in §B or §D — reviewers of ur-05/ur-06
  explicitly asked for these items to land in the ur-16 inventory.

### F2 (blocking, minor): two reviewer-requested hardening notes absent from §D

- ur-06 O1 (review-ur-06.md:46): the keyed-only 2-arg `storeFixedRootModule`
  still accepts the three PAIRED fixed-root keys — a keyed-only write can
  diverge the keyed entry from its typed pair. Pre-existing, but the reviewer
  recommended recording the residual surface in ur-16. §D covers
  `getRegistryStore()` bypass but not this.
- ur-06 O2 (review-ur-06.md:47): typed `addModule(Class,T)` has no
  fixed-root-type guard (pre-existing). Same recommendation; not in §D.

### F3 (flag, not necessarily blocking): docs/2.0.0 frozen-snapshot question — EXPLICIT FLAG

`docs/DOCUMENTATION_STANDARDS.md` Versioning: "`docs/<version>/` trees are
frozen snapshots ... **not edited after freeze except for link fixes**" and
the `docs/2.0.0/` original "stays frozen and unedited until the migration
completes"; `docs/MIGRATION_MAP.md` repeats "the top-level copy is the one
that evolves; the `docs/2.0.0/` original is not edited." ur-16 edited **5**
files under `docs/2.0.0/` (ProcessingResult.md, LogOutputModule.md,
SecretManagerModule.md, logging/README.md, **plus**
architecture/module-orientation.md — the report's "4 files" undercounts; the
module-orientation edit is the ur-03 fixed-root-keys fix riding in the same
diff).

Mitigating precedent: this is NOT a new violation — ur-03 already edited
`module-orientation.md` (doc-04a review explicitly noted it as "unrelated
step", not rejected), and approved ki-09/ki-14 steps edited
`known-issues.md`, `components/LogOutputModule.md`, `components/FileLogging.md`
in the same tree. The components pages edited here have **no top-level copy
yet** (doc-03 components migration pending), so there was no evolving copy to
target. Practically the edits are accurate, well-placed behavior notes that
the DEV-004 policy requires ("documented in CHANGELOG + migration notes"), and
they will propagate correctly when doc-03 copies the pages. **However**, the
written convention says frozen-except-link-fixes; either (a) orchestrator/user
confirms the de-facto interpretation (docs/2.0.0 remains live until doc-06
reconciliation — which the precedent supports), or (b) the notes move to the
top-level tree / are deferred to ur-19/doc-04. This needs an explicit ruling,
not an implementer assumption. The break-inventory itself cites "fix-12
convention", but fix-12 predates the doc-02 IA freeze decision — the citation
is to a superseded convention.

### F4 (minor): B4 coverage of `useAndClear` action-skip is implicit

ur-07-r2 made rejected `useAndClear` skip the action entirely (all-or-nothing).
B4 covers result propagation and "keeps the secret ACTIVE (not zeroed)" but
does not state the action is not executed — a caller-visible semantic worth
one clause. Also: no CHANGELOG bullet mentions the LOCKED-store honest-
failure propagation (B4); arguably unreachable per the inventory's own note,
but the policy says document every consumer-observable change.

### F5 (trivial): ur-10 LogEvent divergence unlisted

review-ur-10.md:36-37 notes `LogEvent` defaults `logStatus null → INFO on
success / ERROR otherwise`, a minor divergence from `ProcessingResult`'s
default. Reviewer called it "acceptable"; a one-line §C note would close it.

## What is good

- Methodology is sound and reproducible (japicmp regen + filtered git diff +
  review cross-check); §A added-surface inventory is thorough and accurate.
- B1–B7 that ARE listed are precisely described with old/new/migration-note
  columns; B5's byte-identical-line claim is backed by
  `ProcessingResultEventPipelineTest`.
- §F re-check of every ur-* backward-compat field is present and honest.
- No production code touched; scope discipline good.

## Required fixes (r2)

1. Add the missing divergences: terminal-construction register() log volume
   (ur-07), duplicate-registration double-log (ur-08a O1 / ur-05 O6), and the
   replace-upsert check-then-act weakening (ur-05 O1) — as new §B rows or §D
   entries with migration notes.
2. Add ur-06 O1/O2 residual-surface notes to §D (or §B if judged behavioral).
3. Explicitly state the `useAndClear` action-skip under LOCKED in B4; consider
   a CHANGELOG line for B4 honest-propagation.
4. Correct "4 Changed bullets" → 5 in STATUS/report wording (cosmetic).
5. Obtain an explicit ruling on the docs/2.0.0 frozen-snapshot edits (F3) —
   either record the de-facto convention decision in STATUS/PLAN or relocate.
