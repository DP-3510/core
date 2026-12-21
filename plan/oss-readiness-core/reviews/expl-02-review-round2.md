# expl-02 independent review round 2

- step: `expl-02` — Create downstream integration examples and consumer skeleton
- stage: expl
- review round: 2
- date: 2026-12-10
- reviewer: devin-reviewer (independent)

## Verdict

APPROVED

The additive `fix-round-1` evidence-boundary repair satisfies the round-1 correction requirements. It explicitly refuses retrospective user approval for the same-worktree overlap, records the overlap as a real serialized-default violation, directs repair through orchestrator-approved additive evidence isolation rather than history rewriting, precisely classifies every entangled `STATUS.md` mutation line, constructs a clean artifact-only transition excluding `STATUS.md`, refreshes static validation and git evidence, and preserves the original evidence immutably.

This approval does not claim that the historical `expl-01`/`expl-02` overlap was serialized, isolated, or user-approved. That overlap remains a recorded process deviation. The approval is narrower: under the round-1 verdict and the orchestrator's focused correction assignment, the additive evidence is now sufficient to prove the seven step artifacts and their acceptance evidence without relying on the entangled STATUS portion of the original `step.diff`.

This review made no implementation artifact edit, commit, staging, push, publication, or downstream edit. The only files intentionally written by this review are this verdict and the required `STATUS.md` review-state/log updates.

## Inputs and evidence inspected

### Approved requirements and prior verdicts

- `plan/oss-readiness-core/PLAN.md` step `expl-02`: exact touches, outputs, and acceptance criteria.
- `plan/oss-readiness-core/sections/docs-hygiene-style.md` `## 7. EXPL stage plan for a library`.
- `plan/oss-readiness-core/sections/verification-publication-steps.md` `### 3.10 V-CONSUMER`, `### 4.1 Mandatory step-evidence mechanism with incremental local commits`, and the serialized-worktree rule around lines 1179-1191.
- `plan/oss-readiness-core/reviews/expl-02-review.md`: round-1 `CHANGES_REQUESTED` verdict and three required corrections.
- `plan/oss-readiness-core/reviews/expl-01-review.md`: approved boundary comparison for the overlapping but disjoint expl-01 artifact evidence.
- `plan/oss-readiness-core/reviews/ver-01-review-round2.md` and the expl-02 acceptance mapping: the coordinated `1.5.0-beta-01-SNAPSHOT` amendment supersedes the older unamended `1.5.0-SNAPSHOT` literal for these examples.
- Repository `README.md`, `core/pom.xml`, and `STYLE_GUIDE.md`; no repository `AGENTS.md` exists.

### Original immutable evidence inspected

- `plan/oss-readiness-core/step-evidence/expl-02/paths.txt`, `pre-start-verification.txt`, `before-manifest.txt`, `after-manifest.txt`, `before-absent-paths.txt`, and `after-absent-paths.txt`.
- `step.diff`, `step-diff-summary.txt`, `step-diff.stderr.txt`, and `step-diff-exit.txt`.
- `acceptance-mapping.md`, `commands.log`, `redaction-notes.md`, `final-validation.log`, `evidence-consistency.txt`, and `git-verification.txt`.
- `core-clean-install.log`, `consumer-clean-verify.log`, `consumer-maven-dependency-tree.txt`, `downstream-nonmodification.txt`, corresponding exit files, `static_validation.py`, and `static-validation.log`.

### Fix-round-1 additive evidence inspected

- `fix-round-1/acceptance-review-response.md`
- `concurrency-deviation-resolution.md`
- `evidence-boundary.md`
- `status-entanglement-classification.md` and `.tsv`
- `artifact-path-disjointness.md` and `.tsv`
- `artifact-only-before/`, `artifact-only-after/`, both artifact-only manifests, `artifact-only-step.diff`, and validation/exit/stderr/summary files
- `before/`, `after/`, `fix.diff`, manifests, and diff metadata
- `run_static_validation_readonly.py`, `static-validation-method.md`, rerun log/console/stderr/exit files
- `validate_fix_round.py`, `fix-validation.log`, console/stderr/exit files
- original-evidence and comparison-input hash inventories
- `evidence-files.txt` and `evidence-files-manifest.txt`
- `baseline-git-verification.txt` and `git-final-verification.txt`

## Reviewer-produced verification

| Verification | Result |
| --- | --- |
| Original evidence immutability | PASS — `original-expl02-evidence-hashes-before.txt` and `-after.txt` are byte-identical; all 44/44 original expl-02 evidence rows still exist with matching size and SHA-256; the current original evidence tree excluding additive `fix-round-1/` has exactly those 44 files, with zero extras and zero missing. All 10/10 comparison-input rows also match. Original `step.diff` remains SHA-256 `7d34b86958a22ab76cc6ed2c3560d6d8009f3ca46bee6dec8a490421271de043`. |
| Artifact byte preservation | PASS — all 7/7 live expl-02 artifacts are byte-identical to the original `after/` evidence copies. Live hashes match `after-manifest.txt`. The in-scope live file inventory outside ignored `target/` output is exactly the seven approved files; `examples/basic-consumer` and `expl/README.md` remain absent. |
| STATUS entanglement classification | PASS — independent parsing found exactly 20 classification rows, zero exact-line hash/prefix errors, exact line set `389,390,391,392,400,401,409,410,411,412,413,414,415,416,417,418,419,420,421,422`, and exact coverage of every added/removed STATUS line in the original STATUS hunk. Owner counts are exactly `expl-01=3`, `expl-02=9`, and `formatting-neutral=8`. |
| Artifact-path disjointness | PASS within the honestly stated evidence limit — exact six-path expl-01 and seven-path expl-02 target sets have intersection count 0; live expl-01 hashes match approved records 6/6; live expl-02 hashes match original after evidence 7/7; original expl-02 diff headers contain no expl-01 artifact path and approved expl-01 diff headers contain no expl-02 artifact path. Exactly the two reviewer-noted expl-02 files (`integration-expectations.md`, `Main.java`) changed across expl-01 non-target hash records; the evidence correctly labels this temporal-overlap evidence only and does not establish writer causation. |
| Artifact-only controlled boundary | PASS — `artifact-only-before/` contains zero files and only the documented empty `plan/oss-readiness-core` skeleton; `artifact-only-after/` contains exactly the seven artifact files; all seven copies byte-match original after evidence; both artifact-only manifests exactly equal the original manifests with only the STATUS row excluded. |
| Artifact-only diff | PASS — independent `git diff --no-index -- artifact-only-before artifact-only-after` reproduction exits 1 as expected, has empty stderr, and is byte-identical to `artifact-only-step.diff` at SHA-256 `28de953d08fa2b49151ede941a005b5c7f0ef177433234bb8c76d1a94359c9d8`. It has exactly seven diff headers and seven `new file mode 100644` entries, with no `STATUS.md` and no expl-01-owned path. |
| Fix diff construction | PASS — independent `git diff --no-index -- before after` reproduction exits 1 as expected, has empty stderr, and is byte-identical to `fix.diff` at SHA-256 `694790d489d25893535f4936a5c311ebdac8f99b18674d5cf9ccd57dfb099e66`. It contains exactly the `STATUS.md` operational transition and zero removed content lines. |
| Overlap-resolution wording | PASS — `concurrency-deviation-resolution.md:5-10` and the appended STATUS deviation entry state that only the ordering deviation was user-approved, the overlap was not explicitly approved, no retrospective approval is claimed, the serialized default was violated, and the repair does not rewrite history or deny the overlap. |
| Static validation refresh | PASS — I executed the unmodified `static_validation.py` logic through an independent in-memory write-capture harness rather than overwriting either evidence log: exit 0, exactly one captured write, SHA-256 `a70656b4e0df4f98c6126536de95b43daba1bc156b1fa2eafbcb1d9e8a5a14cc`, byte-identical to both original `static-validation.log` and fix `static-validation-rerun.log`, ending `STATIC_VALIDATION_OK`, with zero stderr. The implementer's wrapper is soundly disclosed: it redirects only the hard-coded log self-write and does not alter validation logic or inputs. |
| Maven/build evidence reuse | PASS — because all seven artifacts and the tracked core tree are byte/hash unchanged, round-1's reuse permission applies. I did not rerun expensive Maven builds. Cheap evidence checks confirm zero exit files and markers: core install `Tests run: 115, Failures: 0, Errors: 0, Skipped: 0` plus `BUILD SUCCESS`; consumer verify one passing test plus `BUILD SUCCESS`; dependency tree has `io.github.dp-3510:core:jar:1.5.0-beta-01-SNAPSHOT:compile`, JUnit `6.1.3`, and no `DP-3510-frameworks:core`. Round-1 reviewer had independently rerun those Maven commands successfully. |
| Consumer/static acceptance regression | PASS — live artifacts still use the beta coordinate/package shape, prefer `@Import(SslSetter.class)`, use exactly `io.github.dp3510.core` in scan alternatives, use Java 21/JUnit `6.1.3`/Surefire `3.6.1`, inject `Environment.of(Collections.emptyMap())`, disable terminal startup, and assert `ProcessingResult.getSuccess()`. `Environment.of` is a genuine in-memory immutable map factory and `CoreBootstrap` passes it to `CoreStarter`. |
| Secret/public hygiene regression | PASS — independent scans of the seven artifacts found zero private-key markers, Vault-token shapes, `/home/`, `/Users/`, or `/srv/docker-fs` fragments. Consumer files contain no Spring, Vault, MongoDB, secret-variable marker, host-specific path, or `.startTerminal(true)`. Controlled fix diffs/trees contain no env-like file payload or checked secret/env payload markers. |
| Evidence inventory boundary | PASS — `evidence-files.txt` and `evidence-files-manifest.txt` have matching 52-row sets; all 52/52 manifest rows validate. The actual fix tree has 54 files: exactly those 52 plus the two inventory files. No other file is unlisted. The inventory self-exclusion is explicitly disclosed in `evidence-boundary.md:7-8` and is the correct practical recursion boundary. |
| Downstream nonmodification regression | PASS — using only the authorized read-only downstream roots, I recomputed the twelve targeted SDK/infra-plane source/document hashes from `downstream-nonmodification.txt`; all 12/12 still match. |
| Git boundary | PASS — branch `impr`, HEAD remains `9a065f10e0924ea13d75ef4ffbc3db409529f2ca`; tracked and cached diffs are empty; nonignored untracked files are exactly the six approved expl-01 artifacts plus seven expl-02 artifacts with zero unexpected/missing; `git diff --check` and cached diff check exit 0; no local `refs/remotes/origin/impr` exists; recent reflog shows no expl-02/fix-round commit. |
| Fix validation evidence | PASS as implementer evidence — `fix-validation.log` ends `FIX_ROUND_VALIDATION_OK`, exit file is 0, stderr is empty, and console/log bytes match. I did not rerun `validate_fix_round.py` in place because it rewrites `fix-validation.log` and because the mandatory review-start STATUS update intentionally makes its frozen after-STATUS/live-STATUS equality check stale; instead I independently reran the substantive read-only checks above. |

## Round-1 required-change mapping

| Round-1 requirement | Round-2 result |
| --- | --- |
| Resolve the concurrency deviation explicitly through exact user approval or orchestrator/user-directed redo/repair | PASS — the correction chooses orchestrator-directed additive evidence-boundary repair, not false retrospective approval. `concurrency-deviation-resolution.md:5-10` is exact, and the STATUS deviation log now records the non-approved overlap and repair meaning. The repair itself occurred after expl-01 closeout rather than being hidden as serialized original execution. |
| Classify the `STATUS.md` entanglement and prove exact file-level disjointness without overwriting existing evidence | PASS — exact line-level STATUS classification is machine-checkable and independently verified. File-level proof is as strong as the surviving evidence permits: zero target-path intersection, live hash preservation, non-crossing diff headers, and exact overlap-window hash classification. The evidence correctly avoids claiming a complete causal account of historical writes. Original evidence is unchanged. |
| Do not rewrite the seven substantive artifacts; refresh validation/git evidence | PASS — all seven artifacts are byte-unchanged; static validation was refreshed through a disclosed read-only wrapper; git evidence was refreshed; Maven evidence is legitimately reused under round-1's explicit reuse condition. |

## Acceptance regression mapping

| Acceptance criterion | Result |
| --- | --- |
| Examples use the approved beta core coordinate and `io.github.dp3510.core.*` | PASS — `integration-expectations.md`, `maven-dependency.example.xml`, consumer POM, and Java examples use `io.github.dp-3510:core:1.5.0-beta-01-SNAPSHOT` and the new package root. |
| `@Import(SslSetter.class)` preferred; scan alternative exact | PASS — `spring-import.example.java` and integration documentation prefer `@Import(SslSetter.class)`; both scan alternatives use exactly `io.github.dp3510.core`. |
| `examples/basic-consumer` not created; `expl/consumer-maven` canonical | PASS — both facts remain true in the live tree. |
| Consumer skeleton has no secrets/Vault/MongoDB/Spring requirement/host path/terminal startup | PASS — independent scans and file inspection pass; the consumer POM has no Spring dependency and both Java entry points use `.startTerminal(false)`. |
| Zero-environment in-memory bootstrap test asserts success | PASS — `CoreBootstrapConsumerTest` uses `Environment.of(Collections.emptyMap())` and asserts `bootstrapResult.getSuccess()`; source inspection confirms real in-memory injection. |
| Core install and consumer verify end in `BUILD SUCCESS` | PASS by unchanged-artifact evidence reuse — round-1 reviewer-rerun evidence and immutable logs satisfy this; no artifact/evidence drift exists. |
| Consumer dependency inspection shows new coordinate and no old coordinate | PASS — immutable tree and cheap marker re-check pass. |

## Findings

No blocking findings.

## Non-blocking observations

1. The historical overlap remains a real process deviation. This approval accepts the additive evidence repair; it does not retroactively authorize same-worktree concurrency.
2. The disjointness evidence cannot prove which historical process wrote the two expl-02 files that changed during the overlap window. The fix evidence is explicit about that limitation, so this is not causal overclaiming. Phrases such as "write domains" must be read as the approved artifact target domains plus non-crossing artifact evidence, not as a complete behavioral audit of every write in the shared worktree.
3. `artifact-only-step-diff-summary.txt` reports `artifact_only_step_diff_removed_lines=7` because raw lines beginning with `-` include the seven `--- /dev/null` new-file headers. The diff body itself is seven additions-only new-file diffs; this is a wording/counting limitation, not hidden removed content.
4. The original static validator's messages of the form `contains forbidden integration/secret marker` are inverse-worded success messages for absence checks. The underlying checks and independent scans are correct; no correction is required in this immutable evidence.
5. The fix-round frozen `after/STATUS.md` copy no longer equals live `STATUS.md` after this review's mandatory review-start/final STATUS updates. I verified the pre-review fix copy and `fix.diff`; the later difference is review-owned operational state, not implementer evidence drift.

## Next review pass

Not required. `expl-02` is approved as implemented with the additive fix-round-1 evidence-boundary correction.

Recommended next action: the orchestrator may mark `expl-02` approved in `STATUS.md` and proceed to serialized `expl-03` planning/implementation. Any incremental commit remains outside this review and must follow the separately approved publication/commit controls.
