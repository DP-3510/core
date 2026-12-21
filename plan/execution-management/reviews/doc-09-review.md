# DOC-09 review — docs/1.5.0 residue sweep + repo-wide reference check

- Step: DOC-09 (stage: docs, round 1)
- Date: 2026-12-15
- Reviewer: independent reviewer subagent
- Verdict: **APPROVED**

## Evidence inspected (all produced independently by this reviewer)

1. `git status --porcelain` + `git log --oneline -5` — HEAD unchanged at `295d4cd`, zero commits. The large staged/modified set is the accumulated uncommitted work of prior approved steps (REN-07 docs git-mv renames `R`/`RM`/`RD`, FND/EXE/PERF/NET/LOG/AUD/DOC step files). `plan/` is gitignored (`.gitignore:37`), so STATUS.md edits never appear in git status — the "STATUS.md only" claim is consistent. No unexpected deletions attributable to DOC-09; the `RD` entries under `docs/1.5.0/components/*` are REN-07 staged renames whose old-name destinations were superseded by DOC-08's `*Module.md` component renames (new files present as `?? docs/2.0.0/components/*Module.md`).
2. `find docs -maxdepth 1 -type d` → only `docs` and `docs/2.0.0`. `find . -type d -name "1.5.0" -not -path "./.git/*"` → hits only inside `plan/oss-readiness-core/step-evidence/**` frozen before/after evidence snapshots (historical captures, incl. old `core-1.5.0-SNAPSHOT.jar` artifacts) — not live docs; deleting them would destroy prior-initiative review evidence. Live `docs/1.5.0/` tree is physically absent; git index holds REN-07's staged `docs/1.5.0/**`→`docs/2.0.0/**` renames.
3. `grep -rn "docs/1\.5\.0" . --exclude-dir=.git --exclude-dir=plan` → exactly 3 hits, all legitimate:
   - `CHANGELOG.md:131` — 1.5.x release-history entry (documented exception since ren-07 round-1 / ren-08-gate "release history" row).
   - `docs/2.0.0/README.md:17` — intentional provenance note "renamed from the former `docs/1.5.0` tree" (verified legitimate by ren-08-gate).
   - `orch/outbox/R-0001.md:41` — builder→controller mailbox report. `orch/README.md` confirms `orch/` (README + inbox/ + outbox/ + archive/) is the live builder mailbox: operational state, "never commit it", and the mailbox contract forbids the builder from editing controller-side files. Correctly left untouched.
   - `plan/**` hits (~8300, dominated by oss-readiness-core step-evidence snapshot copies) are frozen point-in-time records across `plan/execution-management`, `plan/ecosystem-01-beta-alignment`, `plan/nested-progress-bars`, `plan/oss-readiness-core` — explicitly accepted as exceptions by ren-07-review ("plan/ dirs") and ren-08-gate; rewriting them would falsify historical evidence. The `sections/16-docs.md` DOC-09 spec text itself legitimately names `docs/1.5.0` as the migration source.
4. `grep -rn "1\.5\.0" core/src core/pom.xml expl docker .github` → **zero hits**. Confirms no Java comments, CI workflows, env examples, or consumer-maven references to the old tree (the former `expl/consumer-maven/pom.xml` exception noted in ren-07-review is now clean). `grep -rn "docs/" core/src` → no doc-path references outside `docs/2.0.0`; no `.sh`/`.py` script references `docs/1*`.
5. Other doc-version sweep: `docs/1.4.x`/`docs/1.3`/`docs/0.` → zero live hits. `1.4.x` literals exist only in `README.md:38,305-306` and `CHANGELOG.md:249-265` as historical design/release notes — legitimate, not doc-path references. `README.md`, `RELEASING.md`, `STYLE_GUIDE.md` contain zero `docs/1.5.0` references (RELEASING.md was the ren-07 round-1 blocking miss; verified fixed).
6. Precedent check: `reviews/ren-07-review.md` (round-1 CHANGES_REQUESTED for missed RELEASING.md → round-2 APPROVED) and `reviews/ren-08-gate.md` (exception table: CHANGELOG history, docs/2.0.0/README provenance, `since 1.5.x` tags, plan/ dirs, mailbox) establish exactly this exception policy.

## Deviation adjudication

The literal acceptance criterion — "repo-wide grep for `docs/1.5.0` outside git history returns zero" — is not achievable without falsifying frozen `plan/**` evidence records and editing a forbidden mailbox file. The implementer's documented deviation (exempt plan/** frozen records, orch/ mailbox, CHANGELOG release history, docs/2.0.0/README provenance note) matches the reviewer-verified exception set from ren-07/ren-08 verbatim. **Deviation ACCEPTABLE** — consistent with precedent, no live consumer-facing reference remains.

## Findings

None blocking. No missed references found.

## Non-blocking observations

- `orch/outbox/R-0001.md:41` cites the now-moved path `docs/1.5.0/components/TerminalProgress.md`; the report is historical mailbox state and the file it describes now lives at `docs/2.0.0/components/TerminalProgressModule.md`. For the orchestrator's awareness only — mailbox files are outside builder write scope and outside this step's touches.
- `plan/oss-readiness-core/step-evidence/**` retains full copies of the old docs tree; intentional frozen evidence, correctly untouched.

## Conclusion

Acceptance criteria satisfied in substance: `find docs -maxdepth 1 -type d` shows only `2.0.0`; every live `docs/1.5.0` reference is either corrected or a documented legitimate exception identical to the ren-07/ren-08 policy. Verification-only claim confirmed — DOC-09 produced no deletions/edits beyond STATUS.md. No further review pass required; unblocks DOC-10.
