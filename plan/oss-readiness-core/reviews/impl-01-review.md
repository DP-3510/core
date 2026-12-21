# Review — impl-01

- step id: `impl-01`
- stage: implementation
- review round: 1
- review date: 2026-12-09
- verdict: APPROVED

## Verdict summary

`impl-01` is approved. The two approved persistent guidance pathnames now carry exactly the planned line-42 WRITE/IMPL replacement, the replacement is the exact approved line, all non-target lines in each file are unchanged, unrelated differences between the two guidance files remain unsynchronized, the generated plugin-cache copy is unchanged, and the repository still has no production-file or persistent git-object/ref change attributable to this step. The implementer left the step `not-reviewed` and did not self-approve.

## Evidence inspected

Plan and acceptance inputs:

- `plan/oss-readiness-core/PLAN.md` — step `impl-01` at lines 272-287.
- `plan/oss-readiness-core/sections/docs-hygiene-style.md` — exact persistent-guidance edit at lines 417-445.
- `plan/oss-readiness-core/research/style-impl-migration.md` — persistent-guidance and cache-drift research at lines 188-210.
- `plan/oss-readiness-core/sections/verification-publication-steps.md` — mandatory step-evidence mechanism at lines 1133-1151.
- `plan/oss-readiness-core/STATUS.md` and the implementer-captured before/after STATUS copies.

Implementation evidence under `plan/oss-readiness-core/step-evidence/impl-01/`:

- `README.md`
- `acceptance-mapping.md`
- `paths.txt`
- `before-manifest.txt` and `after-manifest.txt`
- `before/user-level/%2Fhome%2Fmain%2F.codex%2Fskills%2Fdp3510-java-style%2FSKILL.md`
- `after/user-level/%2Fhome%2Fmain%2F.codex%2Fskills%2Fdp3510-java-style%2FSKILL.md`
- `before/user-level/%2Fhome%2Fmain%2F.devin%2Frules%2Fdmitrij-java-style.md`
- `after/user-level/%2Fhome%2Fmain%2F.devin%2Frules%2Fdmitrij-java-style.md`
- `replacement-lines.txt`
- `verification.log`
- `commands.log`
- `step.diff` and `step-diff-status.txt`
- `source-before-metadata.txt`, `source-after-metadata.txt`, and `source-link-metadata.txt`
- `plugin-cache-before-metadata.txt`, `plugin-cache-after-metadata.txt`, and `plugin-cache-comparison.txt`
- `git-metadata-before.log`, `git-status.txt`, `untracked-files.txt`, and `untracked-classification.txt`
- `final-validation.log` and `final-validation-r2.log`
- `redaction-notes.md` and `evidence-files-manifest.txt`

Live paths independently inspected:

- `/home/main/.codex/skills/dp3510-java-style/SKILL.md`
- `/home/main/.devin/rules/dmitrij-java-style.md`
- targeted metadata/hash only for the generated cache copy matching `*/rules/dmitrij-java-style.md` under `/home/main/.local/share/devin/cli/plugins_cache/cache`

## Independent verification performed

I reran the exact plan verification command from `sections/docs-hygiene-style.md` lines 441-445. It exited 0.

I independently compared the live guidance files with the step before/after copies. Results:

| file | live hash equals after copy | old exact line count | approved replacement line count | approved line number | changed lines | line-count shape |
| --- | --- | ---: | ---: | --- | --- | --- |
| `/home/main/.codex/skills/dp3510-java-style/SKILL.md` | yes | 0 | 1 | 42 | `[42]` | 53 lines before and after |
| `/home/main/.devin/rules/dmitrij-java-style.md` | yes | 0 | 1 | 42 | `[42]` | 68 lines before and after |

The live hashes match the evidence after-copy hashes:

- codex skill: `d00f8a95cf89fac2af2439cec001c165c04fc314f216a7d9407b622ba1ede037`
- Devin rule through the approved symlink path: `027337de29b92b5f80b2c6cef7721191325a5d169d6c7934bf3ca424b33c9a86`

For both files, the before line 42 is exactly the documented old line and the after line 42 is exactly the documented replacement line. Both live files contain exactly one occurrence of ``Use `// WRITE` only for genuine CRUD write-operation sections`` and exactly one occurrence of the accompanying ``use `// IMPL` for general implementation or operational sections, including non-CRUD I/O`` semantics.

I also compared the two guidance files against each other outside line 42. The non-target cross-file diff contained 45 diff lines before implementation and the same 45 diff lines after implementation; the files still differ outside the target line. This confirms that unrelated guidance was not synchronized.

I reran the evidence no-index diff in memory with `git diff --no-index -- before after` from the evidence directory. It exited 1 as expected for present differences, produced no stderr, and exactly matched the recorded `step.diff` byte-for-byte. The recorded `step.diff` SHA-256 is `40ce6b3d83f3e2e6a490a478554dd9cc30e381c824bcea721f3867c1ec1a1fc4`. I also revalidated the before/after manifest entries against the corresponding evidence roots; all six entries in each manifest are present with matching types and hashes.

Targeted plugin-cache verification found exactly one matching generated cache file:

`/home/main/.local/share/devin/cli/plugins_cache/cache/account-upload_user_default-eccf859c/93f852a8bc33033ee1506e2927121c03a470b227da263775e9306ae36b2d400c/rules/dmitrij-java-style.md`

Its current metadata/hash remain the same as the implementer's before and after metadata records: SHA-256 `b8929af15202087cbc62406a149e9bcbdd2256a5e66639f01b11be66f4d44ae5`, size `9322`, mtime `1795802053`, ctime `1795802053`, inode `14157821`. No plugin-cache content was copied into evidence.

Repository/git verification independently performed:

- current branch: `impr`
- `HEAD`: `eed7931cc889afc706bab2466c0042e1226e16a6`
- `origin/main`: `eed7931cc889afc706bab2466c0042e1226e16a6`
- local commits in `origin/main..HEAD`: 0
- tracked worktree status: empty
- `git diff --name-only`: empty
- `git diff --cached --name-only`: empty
- `git diff --check`: exit 0 with no output
- untracked nonignored paths outside `plan/`: none
- `refs/remotes/origin/impr`: absent
- reflog entries in the recorded implementation window: none
- object-store files newer than the recorded implementation start: 0; object files in the implementation window: 0

## Acceptance-criterion findings

1. Both files contain exactly one occurrence of the approved sentence and define `// IMPL` for general implementation or operational sections — satisfied. The exact approved sentence and IMPL/non-CRUD-I/O clause occur once in each live file at line 42.
2. The exact replacement line and verification command in section 6.1 were used — satisfied. The before/after line transition exactly matches the approved line in `sections/docs-hygiene-style.md` line 429, and the exact plan verification command exits 0.
3. Exactly one narrow line in each persistent guidance file changed — satisfied. For each file, before/after line counts are unchanged and the only differing line number is 42.
4. No unrelated guidance text synchronized — satisfied. Per-file non-target lines are identical, and pre-existing cross-file non-target differences are preserved exactly.
5. No generated plugin-cache file edited — satisfied. The single targeted generated cache copy has unchanged hash, size, mtime, ctime, and inode.
6. Before/after evidence for the out-of-repository files is sufficient — satisfied. The evidence contains encoded before/after copies, valid manifests, exact replacement lines, a byte-identical reproducible no-index diff, targeted cache metadata, command logs, redaction notes, and acceptance mapping.
7. Symlink handling is honestly explained — satisfied. `/home/main/.devin/rules/dmitrij-java-style.md` is still a symlink to `/home/main/.config/devin/plugins/plan-first-pipeline/rules/dmitrij-java-style.md`; the symlink object still has inode `14291166`, and the resolved regular file has inode `14296217`. `acceptance-mapping.md` lines 14-16 and `commands.log` lines 18-19 transparently explain that the edit tool could not write through the symlink and that the replacement script opened only the approved symlink pathname, allowing the filesystem to resolve it. The evidence does not hide the resolved target.
8. No production file or persistent git object/ref changed — satisfied on the inspected evidence. Tracked diffs are empty, untracked nonignored output is plan-only, no local commit exists, no remote `impr` ref exists locally, the implementation-window reflog is empty, and no object-store file has a timestamp in or after the implementation window.
9. Implementer did not self-approve — satisfied. The implementer-captured after STATUS row is `implemented` with review state `not-reviewed`; no implementer-created `impl-01` review verdict file exists.
10. No commit, push, or publication — satisfied. There are zero local commits on `impr`, no `origin/impr` ref, and no evidence of a push or publication command.

## Findings ordered by severity

No blocking findings.

No non-blocking correctness findings.

## Non-blocking observations

1. The symlink nuance is real but transparently handled: the approved Devin-rule pathname is a symlink, so the content-bearing regular file modified by opening that pathname is the resolved plugin-source file. I do not treat this as a violation because the approved pathname itself was pre-existing symlinked guidance state, the plan required editing that pathname, replacing the symlink would have been a larger and unauthorized semantic change, and the evidence explains the behavior explicitly. Future assignments may avoid ambiguity by stating whether following pre-existing symlinks is authorized.
2. The generated plugin-cache copy remains intentionally stale because editing it is expressly forbidden. This is accepted plan behavior; implementation prompts should continue to state the approved WRITE/IMPL semantics until the tooling owner refreshes that cache.
3. The evidence mechanism is path-limited by design and does not inventory unrelated user-level directories. That is the approved mechanism rather than a defect; within the mandated path set, cache boundary, repository boundary, and git-object checks inspected here, the evidence is sufficient.

## Final validation-note assessment

`final-validation.log` is intentionally preserved with one failed aggregate assertion. I agree with the implementer's explanation that this was a validation-script defect, not an implementation failure: the aggregate count incorrectly included the mandatory STATUS prose reference to the approved sentence. The corrected `final-validation-r2.log` validates the count per user-level diff section and ends with `FINAL_VALIDATION_R2_OK` and `final_validation_r2_exit=0`. Preserving both logs is honest and sufficient.

## Required follow-up review

No further review pass is required for `impl-01` unless new evidence contradicts this review.

## Recommended next action

Mark `impl-01` review state `approved` in `STATUS.md` and proceed to `impl-02` under the approved serialized plan.
