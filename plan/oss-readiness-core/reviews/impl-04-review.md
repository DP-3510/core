# impl-04 independent review

- step id: `impl-04`
- stage: `implementation`
- review round: 1
- review date: 2026-12-10
- verdict: `APPROVED`

## Review basis

Reviewed the approved `PLAN.md` step `impl-04`, `sections/migration-architecture.md` sections 3, 4.1, 7, and Step MA-01, `sections/verification-publication-steps.md` sections 3.4 and 4.1, `STATUS.md`, and the complete local evidence tree under `plan/oss-readiness-core/step-evidence/impl-04/`.

The implementation was not accepted from the implementer report alone. I independently inspected the live worktree, compared it byte-for-byte and line-by-line with the immutable pre-step commit and evidence copies, reran the canonical Maven verification, checked the downstream repository metadata read-only, and inspected the commit/staging boundary.

## Evidence inspected

Primary implementer evidence inspected:

- `step-evidence/impl-04/paths.txt`, `before/`, `after/`, `before-manifest.txt`, `after-manifest.txt`, `before-absent-paths.txt`, and `after-absent-paths.txt`.
- `step-evidence/impl-04/transform_impl04.py`, `production-transformation.log`, `test-transformation.log`, `production-transformation-report.tsv`, and `test-transformation-report.tsv`.
- `step-evidence/impl-04/mvn-compile-production-only.log`, `mvn-clean-verify.log`, `build-output-summary.md`, and `jar-package-shape.txt`.
- `step-evidence/impl-04/static-package-verification.log`, `validate_impl04.py`, `validation-results.txt`, `preservation-and-generation-sweep.log`, `post-migration-nonimport-core-token-scan.txt`, and `pom-generation-comparison.txt`.
- `step-evidence/impl-04/pom.diff`, `callerutil.diff`, `non-mechanical-edits.md`, `implementation-corrections.md`, `whitespace-inheritance-proof.txt`, and `new-tree-whitespace-check.txt`.
- `step-evidence/impl-04/step.diff`, `step-diff-summary.txt`, `evidence-consistency.txt`, `evidence-files.txt`, `evidence-files-manifest.txt`, `git-change-summary.txt`, `git-status.txt`, `untracked-files.txt`, `downstream-metadata.txt`, `commands.log`, `acceptance-mapping.md`, and `redaction-notes.md`.

## Independent verification performed and results

1. Evidence-chain integrity: a reviewer-written read-only Python audit compared the evidence with git object content and live files. Result: `BEFORE_EVIDENCE_EQUALS_HEAD files=106` (`core/pom.xml` plus all 105 old Java files), `LIVE_FILE_SET_EXACT main=83 test=22`, `NEW_ROOTS_JAVA_ONLY_OK`, and `AFTER_EVIDENCE_EQUALS_LIVE files=106` (`core/pom.xml` plus all 105 new Java files). Both before/after manifests also validated: before evidence had 107 files and 51 directories including the mandated `STATUS.md` copy; after evidence had 107 files and 57 directories. The separate evidence manifest validated 261 files and 110 directories with zero hash mismatches; the only unlisted file was the self-excluding `evidence-files-manifest.txt` itself.
2. Step-diff reproducibility: `step.diff` SHA-256 is `f9ed0c774633e6acdf550cc5ebb4560bce196803f1a87f1f3d1f7f50eb8abe1d`; regenerating `diff -ruN before after` produced the identical SHA-256. The diff exit condition was the expected differences-exist status, not a tool failure.
3. File-tree shape: live counts are exactly `main_new=83`, `test_new=22`, `main_total=83`, and `test_total=22`; both `core/src/main/java/core` and `core/src/test/java/core` are absent. The untracked-file set has exactly 105 entries and equals the expected new Java file set exactly. The tracked diff has exactly one modified path (`core/pom.xml`) and 105 deleted old-tree Java paths, with zero unexpected tracked or untracked paths.
4. Exact Java transformation: the reviewer-written line-by-line audit classified every changed line in all 105 Java files. Result: `main_packages=83`, `test_packages=22`, `main_imports=279`, `test_imports=93`, and `caller_literals=3`; there were zero unclassified line differences and zero line-count mismatches. This proves that, outside anchored package/import rewrites and the three approved `CallerUtil` literals, all Java lines — including comments, API identifiers, env-variable literals, terminal-command literals, module-key literals, whitespace, and final-newline shape — are unchanged.
5. Package/path alignment and anchored sweeps: the same audit produced `new_packages=105`, `new_imports=372`, `old_anchors=0`, `old_type_refs=0`, and `package_path_errors=0`. Independent grep verification found no `^package core...` or `^import core...` forms under `core/src`.
6. Negative-prefix sweep validity: the approved type-root negative-prefix sweep `(^|[^A-Za-z0-9_.])core\.(main|tools|configs|builders|terminal|secrets|loaders|interfaces|lifecycle|processing|setters)\.` produced zero live matches. As a sensitivity probe, the same sweep over the before evidence produced 430 matches, so the empty live result is not a vacuous false pass. A direct regex probe matched `import core.main.CoreStarter;` and `x=core.tools.debugging.ProcessingResult`, did not match correct `io.github.dp3510.core.main.CoreStarter`, and did match non-type preserved forms such as `"core.log"` when using the broader `core\.` form.
7. Broader negative-prefix `core.` inspection: remaining live matches are only approved non-type uses: `core.log`, `core.version`/`core-version.properties`, and the explicitly preserved prose `Exception while starting core.` occurrences. None is a Java type reference.
8. `CallerUtil`: exactly three new fully qualified literals exist, all in `core/src/main/java/io/github/dp3510/core/tools/debugging/CallerUtil.java` at lines 17, 19, and 21: `CallerUtil`, `ProcessingResult`, and `ExceptionDiagnostics`. No old quoted `core.tools.debugging.*` literal remains. A reviewer string-literal multiset comparison over all 105 Java files found exactly three removed literals and exactly three added literals — precisely those three old-to-new `CallerUtil` replacements — and no other string-literal changes.
9. Preserved names and API surface: independent before/after occurrence counts were unchanged for `core.version` (`1/1` in Java), `core.log` (`9/9`), `CORE_AUTO_START` (`24/24`), `CORE_VERSION` (`8/8`), `$ runtime-stats` (`3/3`), `setBuildInCommands` (`5/5`), `builBasicConfigModules` (`4/4`), `VaultServerAddapter` (`6/6`), `Command_Setter` (`6/6`), `configurations_secrets_managment` (`8/8`), and `starting core.` (`2/2`). Wildcard imports were preserved rather than cleaned up: eight new wildcard core imports and zero static core imports. The prior style state was preserved: zero `// WRITE` section comments and exactly four `// IMPL` section comments.
10. Maven coordinate and build generation: `core/pom.xml` differs from the before-evidence/HEAD POM by exactly one line: `<groupId>DP-3510-frameworks</groupId>` to `<groupId>io.github.dp-3510</groupId>`. Live coordinates are exactly `io.github.dp-3510:core:1.5.0-SNAPSHOT` with packaging `jar`. The old groupId is absent from `core/pom.xml` and `core/src`. `<artifactId>core</artifactId>`, `<version>1.5.0-SNAPSHOT</version>`, `<spring-boot.version>3.5.11</spring-boot.version>`, and `<junit.version>5.12.2</junit.version>` each occur exactly as before. No dependency or plugin version drift exists; the byte-level POM comparison leaves no room for hidden XML edits. `Automatic-Module-Name` is absent from the POM.
11. Resource preservation: `core/src/main/resources` has no git diff. The reviewer-built jar contains `core-version.properties` with filtered content `core.version=1.5.0-SNAPSHOT`, zero old `core/**.class` entries, 100 new `io/github/dp3510/core/**.class` entries (class count exceeds source count because nested classes are included), and zero `Automatic-Module-Name` manifest lines.
12. Production-only intermediate proof: `mvn-compile-production-only.log` records the new Maven coordinate, `Compiling 83 source files`, and `BUILD SUCCESS` at 2026-12-10T03:15:36+01:00. Evidence file timestamps corroborate the required ordering: production transformation/report at 03:14:57, production compile log at 03:15:36, and test transformation/report at 03:15:40.
13. Full verification rerun by reviewer: I independently ran the exact canonical command `mvn -B -ntp -f core/pom.xml clean verify`. It exited 0, compiled 83 production sources and 22 test sources, ran `Tests run: 109, Failures: 0, Errors: 0, Skipped: 0`, and ended in `BUILD SUCCESS` at 2026-12-10T03:43:55+01:00. This used the still-old dependency/plugin generation, including enforcer `3.4.1`, resources `3.3.1`, compiler `3.11.0`, surefire `3.2.5`, and JaCoCo `0.8.12` as shown in the build output.
14. Implementer validator rerun: `python3 plan/oss-readiness-core/step-evidence/impl-04/validate_impl04.py` exited 0 and ended with `IMPL04_STATIC_VALIDATION_OK`; `git diff --check` also exited 0.
15. Downstream boundary: current read-only metadata matches the evidence exactly. `/home/main/Projects/Repositories/own/sdks/infra-plane-integration-sdk` remains on branch `feature/sdk-1.5.0-runtime-output-integration` at `ab48d25bbe64c131a1b856cbbf6d96c9e4748024` with empty porcelain output. `/home/main/Projects/Repositories/own/apps/infra-plane` remains on branch `feature/core-1.5.0` at `5f88d44b29dbe0a0f82a7259f77eca752fa08f8c` with empty porcelain output. No downstream build or write was performed.
16. Commit/staging/publication boundary: current branch is `impr`, HEAD is still the pre-step approved hygiene commit `3f932a20520058a28096cafbb1cea9fcd155c970`, and the branch is only ahead of `origin/main` by the two pre-existing approved commits. The staged entry count is zero, tracked diff classes are only `M=1` and `D=105`, and untracked count is exactly 105. The latest reflog entry is the 02:58:43 `impl-03` commit; zero `.git/objects` files were created in the 03:11-03:35 implementation-evidence window; `.git/index` and `.git/refs/heads/impr` retain pre-step timestamps; and `origin/impr` is absent locally. The pre-review `STATUS.md` row was `implemented`/`not-reviewed`, so there was no implementer self-approval. I found no evidence of a step commit, staging, push, branch mutation, tag, merge, or publication action.
17. Secret/evidence hygiene: there are zero env-like files in the `impl-04` evidence tree. I did not read or copy secret values, env-file contents, foreign mailboxes, controller state, or downstream file contents.

## Findings ordered by severity

Blocking findings: none.

Non-blocking observations:

1. The supplemental `post-migration-nonimport-core-token-scan.txt` is narrower than the broadest possible negative-prefix `core.` probe: it does not list the resource-file `core.version` line or the two approved prose `starting core.` matches, even though those appear in a broad scan. All such matches are explicitly preserved non-type uses, the authoritative type-root sweep is clean, and the exact line-level transformation proof independently covers them. This is only an evidence-classification imprecision, not an implementation defect.
2. `implementation-corrections.md` transparently records evidence-tool corrections to the validator and diff-summary generation. No product file was changed for those corrections; the corrected validator is independently reproducible, before/after evidence is complete, and the diff/manifests validate. No corrective action is needed.

## Acceptance conclusion

All `impl-04` acceptance criteria are satisfied:

- exact Maven coordinate `io.github.dp-3510:core:1.5.0-SNAPSHOT` with no dependency/plugin/version drift;
- exactly 83 production and 22 test Java files in the new `io/github/dp3510/core` trees, with old source directories absent;
- all package declarations, imports, and type references correctly migrated, with negative-prefix-aware sweeps independently validated against false-pass risk;
- exactly three `CallerUtil` literals updated;
- preserved literals, resource keys, env names, terminal/module names, public API typos, wildcard imports, product prose, and prior WRITE/IMPL corrections unchanged;
- production-only compile proof present and correctly ordered; full canonical `clean verify` independently rerun successfully;
- only the pure package/coordinate migration occurred, with no hidden dependency, style, or API cleanup;
- downstream repositories unchanged;
- step evidence is sufficient and internally consistent despite the large move;
- no implementation commit, staging, push, or implementer self-approval occurred.

## Required changes

None.

## Re-review requirement

No fix round or additional review pass is required for `impl-04`. The orchestrator may proceed to the next pipeline-controlled action for this approved step; any incremental commit remains subject to separate applicable approval and the normal pathspec controls. This review itself does not perform or authorize any commit, push, or other publication action.
