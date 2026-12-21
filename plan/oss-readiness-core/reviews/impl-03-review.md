# impl-03 independent review

- step id: `impl-03`
- stage: implementation
- review round: 1
- review date: 2026-12-10
- verdict: `APPROVED`

## Review boundary

I reviewed only; I did not implement, stage, commit, push, scan git history for secrets, print env values, or copy env values into artifacts. Env bytes were processed only in memory by controlled key-only/metadata checks. Downstream repositories were used only as authorized read-only metadata evidence.

## Evidence inspected

1. Approved plan and requirements: `plan/oss-readiness-core/PLAN.md` step `impl-03`; `sections/docs-hygiene-style.md` public-hygiene plan; `sections/verification-publication-steps.md` V-ENV, required no-value git-history decision evidence, V-HYGIENE, and step-evidence rules.
2. Current operational state: `plan/oss-readiness-core/STATUS.md` and `decisions/git-history-publication-privacy.md`.
3. Implementer evidence under `step-evidence/impl-03/`, especially `acceptance-mapping.md`, `implementation-corrections.md`, `redaction-notes.md`, `commands.log`, `v-env-audit.py`, before/final key-only audit outputs, rename/path inventories, structure/whitespace validations, compose checks, ignore checks, repository-scope checks, downstream metadata, `step.diff`, manifests, and final validation logs.
4. Live non-env artifacts: `.gitignore` and `docker/java-21/docker-compose.yml`; live env templates only through key-only/metadata scripts.
5. Git metadata and name-only diffs in the target repository; branch/head/status metadata only in the two authorized downstream repositories.

## Independent verification performed

### Required decisions and dependency state

- The git-history/publication-privacy decision file has exactly the required seven fields, uses the allowed `publish-existing-history-after-current-file-sanitization` strategy, has `current-file-sanitization-required: yes`, and has `secret-values-included: no`.
- The env-template layout decision was recorded before mutation as the `.env`/`*.env` to `.env.example`/`*.env.example` policy in `STATUS.md`; implementer pre-mutation validation records effective label `env-example-rename` in `decision-validation.txt`.
- `impl-02` was already approved before this step, and the branch/head context matches the implementer dependency evidence.

### Env-template rename, ignore rules, and final audit

- Independent filesystem/git inventory found exactly the nine expected original runtime-template paths as tracked deletions and exactly the nine expected `.example` counterparts as untracked nonignored files. No unexpected env-like path was present.
- Independent filesystem inventory found zero real runtime `.env`/`*.env` files anywhere in the repository outside `.git`, with exactly the nine expected `.example` files under `docker/java-21`.
- Independent conditional ignore verification printed `ENV_IGNORE_RULE_SHAPE_OK`: real runtime env paths are ignored, `.env.example` and `*.env.example` remain trackable, and `plan/` is ignored while the tracked legacy deletion remains visible.
- I reran `python3 plan/oss-readiness-core/step-evidence/impl-03/v-env-audit.py`. It exited 0 and its output was byte-identical to `v-env-final-key-only.txt` at SHA-256 `3742a8744a7a3c7aa5930ee1ad3e978a9c04fed1a25ffd178bcba837331e835f`: 70 classified assignments, 63 non-sensitive and 7 sensitive, all `placeholder-or-safe-default`, zero `REVIEW-REQUIRED`, zero forbidden host paths, and `ENV_AUDIT_ISSUES=0`. The nine `MISSING-IN-WORKTREE` original paths are expected pre-commit rename evidence and are explicitly correlated in the final summary.
- Independent format validation of before/final audit output found zero shape violations: emitted lines are limited to path/line/key-or-redacted-kind/sensitivity/classification/path-category/value-length or `MISSING-IN-WORKTREE` metadata.
- Independent metadata-only structural comparison against the nine pre-mutation files in `HEAD` showed every renamed template preserves line count, line-type sequence, key order, assignment/comment/blank counts, final newline, and has zero trailing whitespace/carriage-return issues.

### Sensitive/uncertain values and corrections

- The before audit contained the reported pre-remediation `REVIEW-REQUIRED` and forbidden-host-path findings without exposing values. The two sensitive `REVIEW-REQUIRED` keys were fail-closed replaced; the final audit has all seven sensitive assignments in placeholder/safe form and zero issues. The readiness gate was not bypassed: `REVIEW-REQUIRED` entries remained blocking until replacement, no opaque credential-shaped sensitive value was identified from the no-value shape metadata, and uncertain sensitive values were not preserved.
- The reported assignment-separator defect is honestly evidenced: the preserved first post-mutation audit had only the 22 already-safe assignments because 48 replaced lines had lost their separators; `env-assignment-correction.txt` records restoration of exactly those 48 separators by key only; the corrected/final audit has 70 assignments. My independent structural comparison confirms the corrected final shape.
- The reported trailing-whitespace correction is honestly evidenced: the initial metadata-only check found one trailing-whitespace line, the correction log records one correction, and my independent final check found zero trailing-whitespace, carriage-return, or missing-final-newline issues across all nine templates.
- The reported structural-validation parser error is preserved separately, and the corrected final structural validation passes. Invalid intermediate evidence was not hidden.

### Docker Compose and host-path hygiene

- Independent safe docker-scope scan excluding every env-like path found zero forbidden host-path or local home/user-path matches.
- `docker/java-21/docker-compose.yml` parses as YAML. Its active env-file list remains exactly the six operator-created runtime files under `core-env/`; optional `add-env` entries are commented; the former active host-specific shared-env entry is replaced by a commented relative optional example; variable-driven volume paths remain operator-configured.
- The compose template is labeled as a consuming-application JAR template, states the copy-from-example/edit-local-copy model in comments, and documents the external Docker network expectation. Runtime env filenames remain referenced while only `.example` counterparts exist in the repository, which is the approved copy-from-example model.

### Legacy plan, production/downstream scope, and git state

- Independent git checks showed exactly one tracked plan path in `HEAD`, exactly one deleted plan path in the worktree, and exactly one `D plan/2026-12-08-file-logging-post-usage-corrections.md` entry in the tracked plan diff. No other tracked plan deletion exists.
- Target-repository tracked changes are limited to `.gitignore`, the nine original env-template deletions, `docker/java-21/docker-compose.yml`, and the exact legacy-plan deletion; untracked nonignored files are exactly the nine `.example` templates. `core/pom.xml` and `core/src` have zero tracked or staged diffs.
- Maven/project-source grep found no reference to the Docker template paths, supporting the implementer's documented rationale for using compose YAML validation rather than rerunning the unrelated full Maven build in this hygiene-only step.
- Both authorized downstream repositories still have the same branch/head metadata recorded in implementer evidence and zero tracked porcelain changes.
- `HEAD`/`impr` remain `af8eb247a1149c9257f0ce267c2c759fa7184202`, the cached diff is empty, the branch is one ahead of `origin/main` only through the previously approved `impl-02` commit, there is no `origin/impr`, and recent HEAD/branch reflogs show no implementation commit after that approved commit. The implementer did not commit, stage, push, or self-approve.
- Independent `git diff --check` exited 0.

### Evidence mechanism and redaction

- The evidence manifest has 104 file entries with zero missing files and zero hash mismatches; `evidence-files.txt` matches the 105 files actually present, with the manifest file itself listed but necessarily not self-hashed.
- No env-like file copies exist under evidence `before/` or `after/`.
- Independent `step.diff` inspection found four non-env file headers only and zero env-like file headers. Before non-env copies match `HEAD`; after `.gitignore` and compose copies match live state. The after STATUS copy differs only because this review subsequently updated operational STATUS state/review evidence.
- Independent metadata-only evidence scans found zero exact full raw env lines, zero exact sensitive-key `KEY=` serializations, zero pre-mutation sensitive uncertain exact values, and zero exact final semantic angle-bracket placeholder values duplicated in evidence.

## Findings ordered by severity

### Blocking findings

None.

### Non-blocking observations

1. `docs/1.5.0/integration/docker-java-21.md` still reflects the pre-rename operator file tree and does not yet provide the exact copy-from-example instructions. This does not block `impl-03` because the step's touch domain did not include that docs file, the compose template itself now states the copy/edit model, and `PLAN.md` step `docs-05` explicitly owns Docker integration documentation copy/edit instructions. The orchestrator must preserve that requirement for `docs-05`.
2. A deliberately conservative independent exact-value evidence scan found two occurrences of one safe allowlisted placeholder token of length 7 inside `v-env-audit.py`; those occurrences are part of the prescribed classifier allowlist, not copied env content. It also found incidental exact overlaps of three non-sensitive pre-mutation values in legitimate non-env public artifacts that the evidence mechanism intentionally copies or scans (`docker-compose` before/diff material, the copied legacy plan, or prescribed public-scan output). The implementer had already classified the file-logging legacy-plan overlaps; two similar non-sensitive overlaps were not explicitly itemized. I classify all of these as contextual non-env overlaps, not env-file contents/diffs and not improper secret/placeholder exposure.
3. `commands.log` line 49 says no further evidence content mutation, while lines 50-53 record later supplemental redaction scans and manifest regeneration; the final manifest is valid, so this is a wording inconsistency rather than lost evidence. `commands.log` also records a build-relevance scan refinement that is not listed in `implementation-corrections.md`; that was a verification-command refinement, not a hidden env/template mutation. The three substantive implementation corrections are preserved honestly with invalid intermediate artifacts.

## Conclusion and next review requirement

All `impl-03` acceptance criteria and the review-assignment constraints are satisfied. No corrective implementation pass is required, so no further review pass is required for this step. Recommended next action: orchestrator may proceed with the approved incremental local-commit/publication-evidence process for `impl-03`, using explicit pathspecs and preserving the exact approved legacy-plan deletion boundary; no push is authorized by this review.
