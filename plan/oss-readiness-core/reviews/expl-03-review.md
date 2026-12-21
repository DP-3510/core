# expl-03 independent review

- step: `expl-03` — Write EXPL operator guide
- stage: expl
- review round: 1
- date: 2026-12-11
- reviewer: devin-reviewer (independent)

## Verdict

APPROVED

`expl/README.md` satisfies the approved `expl-03` scope and acceptance criteria. It names and explains every canonical EXPL source artifact, gives concrete copy/adapt or correct documentation-only/negative-copy instructions, explicitly states the four non-relevant service-artifact categories, links all required documentation areas, preserves the previously approved expl-01/expl-02 artifacts byte-for-byte, and stays inside the approved output boundary.

The generated `consumer-maven/target/` accounting is accurate and appropriately classified. The guide names the exact twelve generated files present in the live tree, states that they are disposable build output rather than source examples, instructs operators not to copy, adapt, publish, or commit them, and gives rebuild/clean lifecycle treatment. It does not present generated output as canonical example source. The point-in-time list is explicitly protected by a future-drift caveat and by a blanket rule for every file below `consumer-maven/target/`.

This review made no implementation artifact edit, commit, staging, push, publication, or downstream edit. The only intentional persistent writes by this review are this verdict and the required `STATUS.md` review-state/log updates.

## Inputs and evidence inspected

### Approved requirements and repository conventions

- `plan/oss-readiness-core/PLAN.md` step `expl-03`: touches limited to `expl/README.md` plus local step evidence; output `expl/README.md`; acceptance criteria for complete file coverage, explicit service-artifact non-relevance, and required documentation links.
- `plan/oss-readiness-core/sections/docs-hygiene-style.md` `## 7. EXPL stage plan for a library`: relevance matrix, planned layout, required README content, and per-artifact intent.
- `plan/oss-readiness-core/STATUS.md`: dependency rows, deviation log, verification evidence log, prior approved `expl-01`/`expl-02` states, and implementer-reported expl-03 evidence.
- `plan/oss-readiness-core/reviews/expl-01-review.md` and `reviews/expl-02-review-round2.md`: both dependency steps are independently approved; the overlap deviation and additive evidence-boundary repair are understood and not re-opened here.
- Repository `README.md`, `RELEASING.md`, `STYLE_GUIDE.md`, `core/pom.xml`, `.gitignore`, and relevant platform/Docker documentation. No repository `AGENTS.md` exists.
- `core/pom.xml:8-10` confirms the live core identity `io.github.dp-3510:core:1.5.0-beta-01-SNAPSHOT`; `.gitignore:3` ignores `**/target/`.

### Live artifacts inspected

- `expl/README.md` — 318 lines, 19,001 bytes, SHA-256 `048c16bdcf0f8131de52374195950765430d93c7f95f132a0b395041130aa990`.
- All four environment examples under `expl/environment/`.
- Both Vault artifacts under `expl/vault/`.
- `expl/docker/java-21-template-expectations.md`.
- All three downstream artifacts under `expl/downstream/`.
- `expl/consumer-maven/pom.xml`, `consumer-maven/src/main/java/consumer_example/Main.java`, and `consumer-maven/src/test/java/consumer_example/CoreBootstrapConsumerTest.java`.
- The live generated-file inventory below `expl/consumer-maven/target/` was inspected by path/name and count-only safety classification, not treated as source.

### Step evidence inspected

- `plan/oss-readiness-core/step-evidence/expl-03/paths.txt`, `pre-start-verification.txt`, `before-manifest.txt`, `after-manifest.txt`, `before-absent-paths.txt`, `after-absent-paths.txt`, `before-untracked-files.txt`, `untracked-files.txt`, `before-git-status.txt`, `git-status.txt`, and `after-git-verification.txt`.
- `acceptance-mapping.md`, `commands.log`, `guide_validation.py`, `link_check.py`, `safe_scan.py`, `file_type_filtered_scan.py`, `evidence_consistency.py`, their logs/exit files, and the preserved initial validator-failure files.
- `step.diff`, `step-diff-summary.txt`, `step-diff.stderr.txt`, `step-diff-exit.txt`, `evidence-files.txt`, and `evidence-files-manifest.txt`.
- Prior artifact hash/evidence sources: `step-evidence/expl-01/after-live-artifacts.sha256` and `step-evidence/expl-02/after-manifest.txt` plus the expl-02 after-evidence artifact copies.

## Reviewer-produced verification

| Verification | Result |
| --- | --- |
| Rerun `python3 plan/oss-readiness-core/step-evidence/expl-03/guide_validation.py` | PASS — exit 0; `GUIDE_SOURCE_ARTIFACTS=14`, `GUIDE_EXPECTED_SOURCE_ARTIFACTS=14`, `GUIDE_ARTIFACT_NAMES_CHECKED=14`, `GUIDE_GENERATED_OUTPUT_NAMES_CHECKED=13`, `GUIDE_CURRENT_GENERATED_FILES_CHECKED=12`, `GUIDE_REQUIRED_PHRASES_CHECKED=17`, `GUIDE_INSTRUCTION_MARKERS_CHECKED=21`, `GUIDE_VALIDATION_FAILURES=0`, `GUIDE_VALIDATION_OK`. Fresh stdout is byte-identical to `guide-validation.log`; stderr is empty. |
| Rerun `python3 plan/oss-readiness-core/step-evidence/expl-03/link_check.py` | PASS — exit 0; `LINK_CHECK_TARGETS=37`, `LINK_CHECK_FAILURES=0`, `LINK_CHECK_OK`. Fresh stdout is byte-identical to `link-check.log`; stderr is empty. |
| Rerun `python3 plan/oss-readiness-core/step-evidence/expl-03/safe_scan.py` | PASS — exit 0; zero host-path, broad-local-path, secret-shape, non-placeholder-sensitive-assignment, and whitespace matches; `SAFE_SCAN_OK`. Fresh stdout is byte-identical to `safe-scan.log`; stderr is empty. |
| Rerun `python3 plan/oss-readiness-core/step-evidence/expl-03/file_type_filtered_scan.py` | PASS — exit 0; ten safe non-env files outside `target/` scanned; zero host-path and secret-shape matches overall and zero in the README; `FILE_TYPE_FILTERED_SCAN_OK`. Fresh stdout is byte-identical to `file-type-filtered-scan.log`; stderr is empty. |
| Independent source/generated inventory | PASS — exactly 14 files exist outside `target/` and exactly match the approved canonical source set; exactly 12 generated files exist below `consumer-maven/target/`; all 26 file paths are mentioned in the README; zero missing/unexpected source artifacts. |
| Independent generated-output list comparison | PASS — the README's generated-file fence contains exactly the live 12/12 generated files with zero unlisted and zero stale entries. `consumer-maven/target/` itself is also named. The guide contains all three required classification statements: disposable build output/not source examples, do not copy/adapt/publish/commit, and rebuild or clean through Maven. It also contains the Maven/Surefire future-drift caveat. |
| Independent link resolution | PASS — 37 relative Markdown targets, zero missing, zero repository escapes, 22 unique targets. Required arguments, integration, migration, platform-support, Docker Java 21, and release-runbook links are present and resolve. |
| Independent coordinate scan | PASS — `expl/README.md` contains three `io.github.dp-3510:core:1.5.0-beta-01-SNAPSHOT` coordinate occurrences, zero unamended `io.github.dp-3510:core:1.5.0-SNAPSHOT` occurrences, and zero full old `DP-3510-frameworks:core` coordinate occurrences. The single historical group mention is in a negative warning not to reintroduce it. |
| Prior expl artifact preservation | PASS — 13/13 previously approved expl-01/expl-02 source artifacts hash-match the approved evidence exactly: six expl-01 artifacts against `after-live-artifacts.sha256` and seven expl-02 artifacts against the original after-evidence copies/manifest. No prior expl artifact was modified. |
| README/evidence equality | PASS — live `expl/README.md` SHA-256 is `048c16bdcf0f8131de52374195950765430d93c7f95f132a0b395041130aa990`, byte-identical to `step-evidence/expl-03/after/expl/README.md`. |
| Evidence inventory validation | PASS — `evidence-files-manifest.txt` has 45 rows; all 45 exist with matching SHA-256; row order/set matches `evidence-files.txt`; the actual evidence tree has exactly those 45 files plus the two self-inventory files, with zero unexplained extras or missing files. |
| Reproduce `step.diff` | PASS — independent `git diff --no-index -- before after` reproduction exits 1 as expected for differences, has empty stderr, and is byte-identical to `step.diff` SHA-256 `91bf47e1e504b8aa58039a91b2e8c4c1dc39a7faf7ed6a71078d6c751f154a56`. It has exactly two diff headers: the new README and the STATUS operational transition. No env-like diff headers exist. |
| Evidence consistency validator | PASS WITH EXPECTED REVIEW-TIME STATUS DIVERGENCE — a fresh run printed all substantive evidence checks as OK, including exact path set, README absent-before/present-after transition, byte-exact diff reproduction, no env-like copies/headers, all required zero-exit evidence files, exact untracked set, absent `examples/basic-consumer`, unchanged git boundary, then exited 1 only for the two live-STATUS checks. The frozen after-evidence STATUS no longer equals live STATUS because this review first changed the row to `reviewing` and added the required review-start log entry. Independent diff inspection confirmed that the pre-verdict divergence was exactly that reviewer-owned row/log update. This is the same expected review-time mismatch pattern already documented in prior EXPL reviews, not implementation evidence drift. |
| Scope/untracked-file comparison | PASS — before untracked inventory had exactly the 13 prior expl-01/expl-02 artifacts; after inventory has exactly those 13 plus `expl/README.md`; added set is exactly `expl/README.md`, removed set is empty. |
| Public safety scans | PASS — independent count-only scans of `expl/README.md` found zero `/home/`, `/srv/docker-fs`, `/Users/`, private-key-marker, Vault-token-shape, and GitHub-token-shape matches. The ten safe non-env source files outside `target/` also had zero such matches. |
| Generated-target safety classification | PASS WITH CONTEXT — count-only inspection of the 12 ignored generated target files found machine-local `/home/` fragments inside Maven-generated text metadata (57 matches across five text files), but those files are pre-existing disposable `**/target/` output ignored by `.gitignore`, were not created by expl-03, are not canonical source, and are expressly marked by the guide as not to copy/adapt/publish/commit. No secret-shaped or private-key content was found in those generated files. This does not alter the clean public README/source-artifact scan result. |
| `git diff --check` boundary | PASS — `git diff --check` exits 0 with empty stdout/stderr; `git diff --cached --check` exits 0 with empty stdout/stderr. Because the README is still untracked, a supplementary `git diff --no-index --check /dev/null expl/README.md` probe exits 1 merely because the diff has differences; it emits zero whitespace-error output, and `safe_scan.py` independently finds zero README whitespace problems. |
| Git boundary | PASS — branch `impr`; HEAD remains `9a065f10e0924ea13d75ef4ffbc3db409529f2ca` (`Synchronized open-source documentation.`); `origin/main` remains `eed7931cc889afc706bab2466c0042e1226e16a6`; ahead/behind is `0 11`; cached and tracked diffs are empty; nonignored untracked files are exactly the 14 approved EXPL source artifacts including the new README; `examples/basic-consumer` is absent; no `refs/remotes/origin/impr` exists; the visible HEAD reflog still begins at the pre-existing documentation commit. No commit, staging, push, or publication occurred. |
| Maven build necessity | NOT RERUN, appropriately — expl-03 changed only operator-guide markdown plus local evidence/STATUS. It did not modify production source, test source, POM, consumer source, dependency inputs, or build configuration. Previously approved core/consumer Maven evidence remains valid for unchanged inputs. |

## Acceptance mapping

| Acceptance criterion | Result |
| --- | --- |
| Every file under `expl/` is named and explained, with concrete copy/adapt instructions | PASS — the 14 canonical source artifacts are individually named and explained in `expl/README.md`: the README itself at lines 8-11, environment files at lines 76-137, Vault artifacts at lines 139-161, Docker at lines 163-178, downstream artifacts at lines 180-212, and consumer source files at lines 214-262. The generated target files are individually listed at lines 263-281 and explained at lines 283-287. Copy/adapt guidance is concrete for copyable artifacts, correctly documentation-only for expectation notes, correctly negative for this README when treated as configuration/source, and correctly negative plus rebuild/clean-oriented for generated output. |
| Remote-config, remote-report, database/collection, and infra-plane-access-policy non-relevance is explicit | PASS — `expl/README.md:32-46` explicitly states all four categories, explains why core does not own them, says no fake remote-config/remote-report JSON is provided, and directs operators not to invent service artifacts. This exactly matches the section-7 relevance matrix. |
| Links to arguments, integration, migration, platform, Docker, and release documentation are present | PASS — `expl/README.md` links `../docs/1.5.0/arguments/README.md`, `../docs/1.5.0/integration/README.md`, `../docs/1.5.0/migration.md`, `../docs/1.5.0/platform-support.md`, `../docs/1.5.0/integration/docker-java-21.md`, and `../RELEASING.md`; all resolve. The related-documentation section is at lines 310-318, with additional workflow links at lines 289-308. |
| Output stays within `expl/README.md` plus local evidence/STATUS | PASS — evidence and independent inventory show the only product-tree addition is `expl/README.md`. The path-limited evidence set is exactly `expl/README.md` and `plan/oss-readiness-core/STATUS.md`. No existing expl artifact, production source, documentation file, test, POM, downstream repository file, or publication file was modified. |
| No `examples/basic-consumer`; no modification to prior expl artifacts | PASS — `examples/basic-consumer` remains absent, and all 13 previously approved expl-01/expl-02 artifacts byte/hash-match their approved evidence. |
| No real secret/host/local path content | PASS for the step's public output — the README and safe non-env source artifacts have zero forbidden host-path or secret-shaped matches. The only machine-local path fragments observed are inside pre-existing ignored Maven `target/` metadata, which is disposable non-publication output explicitly excluded from copy/adapt/publish/commit treatment by the guide. |
| Safe scans pass | PASS — implementer validators rerun independently with exit 0 and byte-identical output; independent scans also pass as described above. |
| Git diff check passes | PASS — tracked and cached `git diff --check` forms exit 0 with empty output; untracked README whitespace is independently clean. |

## Generated `consumer-maven/target` assessment

The implementer's choice to mention generated files is correct in this specific review context. The acceptance criterion says every file under `expl/` must be named and explained, and generated files currently exist under `expl/consumer-maven/target/` because the approved consumer verification was run in-place. Omitting them would leave literal files unaccounted for. The guide avoids the opposite error of canonizing them:

1. The canonical layout at `expl/README.md:48-74` lists only source artifacts and does not include `target/`.
2. The generated-output section at `expl/README.md:263-287` uses a separate heading and exact relative paths.
3. It calls the files disposable build output, not source examples.
4. It forbids copying, adapting, publishing, or committing them.
5. It directs operators to rebuild them with the consumer verification command or remove them through Maven clean behavior.
6. It covers future generated-name drift rather than making the point-in-time list a contract.

The exact list is current at review time: 12/12 live generated files are listed, with zero missing and zero stale entries. Because `.gitignore` ignores `**/target/`, these files are not publication source. Their internally generated machine-local path fragments therefore do not contradict the clean public-output hygiene result; they reinforce why the guide's negative-copy classification is necessary.

## Findings

No blocking findings.

## Non-blocking observations

1. The exact generated-file list is inherently point-in-time because Maven/Surefire output can change after plugin or command changes. The guide already discloses this and supplies a blanket disposable-output rule, so no correction is required.
2. `evidence_consistency.py` has a hard-coded expectation that the live STATUS row remains `implemented`/`not-reviewed`. After the mandatory review-start transition it necessarily exits nonzero even though the underlying implementation evidence is consistent. The two failures were independently traced to only the reviewer-owned STATUS update; no correction to immutable implementation evidence is required.
3. `guide_validation.py` reports `GUIDE_GENERATED_OUTPUT_NAMES_CHECKED=13` because it checks the `consumer-maven/target/` directory name plus the twelve generated file paths. This count is internally consistent and does not imply thirteen generated files.

## Next review pass

No further review pass is required for `expl-03` as implemented.

Recommended next action: the orchestrator may mark `expl-03` approved in `STATUS.md` and proceed to `tests-02`. Any incremental commit remains outside this review and must follow the separately approved publication/commit controls.
