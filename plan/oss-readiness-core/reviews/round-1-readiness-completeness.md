# Critic verdict — round 1 readiness/completeness

- initiative: `oss-readiness-core`
- lens: readiness and completeness against the user's open-source goal; open-source hygiene; strict-main documentation correctness; platform claims; EXPL completeness; persistent style-guide correction; visibility of unresolved questions
- reviewed plan version: `PLAN.md` dated 2026-12-09, `STATUS: DRAFT`, with all three section files and all six research artifacts
- review date: 2026-12-09

## Verdict: CHANGES

The plan is substantially researched and is close in scope: it correctly uses strict `origin/main`, excludes the six feature-only file-logging correction commits, preserves the user's package-rename-only decision, separates the large package migration from Spring/Jackson migration, keeps downstream repositories read-only, chooses the two approved persistent style-guide files, and accurately refuses to claim verified Windows/macOS support. I independently confirmed the key strict-main counts claimed by the plan: 83 production files, 21 test files, 279 production `import core.*` statements, 86 test imports, 97 `@Test` annotations, exactly four core `// WRITE` section comments, and no strict-main `MODE_MIXED` or `FileLoggingRebuildIntegrationTest` markers.

However the plan is not approval-ready. Several verification commands contradict the secret-handling rules, one static migration check is impossible to pass after a correct migration, the EXPL location is internally inconsistent, and some unresolved user decisions are treated as decided in one place but open in another. These are correctness and safety defects, not rubber-stamp-level polish.

## Findings ordered by severity

### 1. BLOCKING — The public-path sweeps can print `.env`/`*.env` values, violating the plan's own no-value rule

Affected locations:

- `PLAN.md:309-313` — `impl-03` acceptance requires `grep -RInF '/srv/docker-fs' docker .github` to produce no output.
- `PLAN.md:572-579` — the final static hygiene sweep recursively scans `docker` for `/home/`, `/srv/docker-fs`, and `/Users/`.
- `sections/verification-publication-steps.md:557-578` — V-HYGIENE does the same recursive scan across `docker` and other public roots.
- `sections/verification-publication-steps.md:463-522` — V-ENV correctly says values must never be printed.

Evidence and reasoning:

Strict `origin/main` tracks nine `.env`/`*.env` template paths (`research/strict-main-baseline-delta.md:148-155`). A recursive `grep -R` over `docker` scans those files and prints entire matching lines, including their values. A read-only reproduction of the planned scan shape confirms this exposure mode; no value is reproduced here. This directly contradicts the controlled-audit rule that output must contain only paths, line numbers, keys, classifications, and value lengths (`sections/verification-publication-steps.md:465`, `:517-518`) and the repository-access prohibition in `PLAN.md:717`.

Required correction:

1. Remove all raw recursive greps over unfiltered `docker` content from `impl-03`, V-HYGIENE, and the final verification matrix.
2. Scan only explicitly enumerated non-env public files such as `docker/java-21/docker-compose.yml`, markdown documentation, `.github`, `docs`, `README.md`, and `expl`.
3. For every `.env`/`*.env`/`.env.example` path, use only the controlled key-only audit or a path/key/line classifier that never prints the value. If `.env.example` files are later proven placeholder-only, they may be scanned as public text, but real `.env`/`*.env` paths must always be excluded from value-printing sweeps.
4. Make this exclusion explicit in every copy of the hygiene command, not only in prose.

### 2. BLOCKING — The controlled env audit is key-blind and can classify real numeric or simple secret values as safe

Affected locations:

- `sections/verification-publication-steps.md:473-508` — V-ENV classifier.
- `sections/docs-hygiene-style.md:296-299` — the policy says secret-like keys such as passwords and tokens must never contain real values.
- `PLAN.md:310` — `impl-03` makes this audit a hard gate.

Evidence and reasoning:

The audit marks a value safe when it is empty, purely numeric, in a general safe-default list, or contains a placeholder marker (`sections/verification-publication-steps.md:499-504`). That decision does not depend on the key. Consequently a value such as a purely numeric password or token under `KEY_STORE_PWD`, `TRUST_STORE_PWD`, or `NTW_VAULT_SECRET_TOKEN` would be reported as `placeholder-or-safe-default`. This is not a theoretical edge: numeric passwords and numeric-looking tokens are realistic. The audit also treats generic safe defaults as safe even when they appear under a secret-value key.

Required correction:

1. Make the classifier key-aware before it is approved.
2. For password/password-file/token/credential/private-key material, only an empty value or an explicit placeholder form should pass autonomously; numeric values and ordinary non-secret defaults must become `REVIEW-REQUIRED`.
3. Do not use an overly broad `SECRET`/`KEY` substring rule that misclassifies non-secret coordinate/path keys such as a Vault secret path; maintain a deliberate secret-value-key predicate and explicit exceptions for path/config keys.
4. Keep the output key-only and length-only. Any uncertain value remains an escalation, not a silent pass.

### 3. BLOCKING — The old-core static verification regex matches the correct new package root, so a correct migration cannot pass inspection cleanly

Affected locations:

- `sections/verification-publication-steps.md:379-389` — V-STATIC-PKG `OLD_CORE_TYPE_REFERENCES` hard check.
- `sections/verification-publication-steps.md:404-410` — the same section requires new `io.github.dp3510.core.tools.debugging.*` literals in `CallerUtil`.
- `sections/verification-publication-steps.md:572-578` — the same wrong boundary logic is repeated for active documentation.
- `sections/migration-architecture.md:683-685` — MA-09 uses the same overly broad documentation sweep.
- `PLAN.md:591` — the master plan adopts these inspections as exact final verification.

Evidence and reasoning:

The pattern `\bcore\.(main|tools|...)` has a word boundary before `core` even when `core` is preceded by a dot. Therefore it matches the correct new fully qualified name `io.github.dp3510.core.tools.debugging.ProcessingResult` just as it matches the old `core.tools.debugging.ProcessingResult`. The correct migration requires exactly those new literals in `CallerUtil`, so the hard acceptance “no output” is impossible or forces reviewers to ignore a check that the plan says is hard. The documentation sweep has the same false-positive problem for correct imports such as `import io.github.dp3510.core.main.CoreBootstrap;`.

Required correction:

1. Replace the boundary logic in source and documentation checks with a form that rejects a preceding dot or Java identifier character, for example a leading-context pattern such as `(^|[^A-Za-z0-9_.])core\.(main|tools|...)` or an explicitly approved equivalent.
2. Keep the anchored `^package core...` and `^import core...` checks; those are correct.
3. Re-run the corrected regex against examples of both old `core.tools...` and new `io.github.dp3510.core.tools...` strings and record that the former matches while the latter does not.
4. Propagate the same correction to MA-09/V-HYGIENE rather than leaving reviewers to classify every correct new reference manually.

### 4. BLOCKING — The canonical compilable-consumer location is confirmed in the master plan but contradicted by executable verification and publication details

Affected locations:

- `PLAN.md:31` and `PLAN.md:684` — canonical location is explicitly `expl/consumer-maven`; `examples/basic-consumer` must not also be created.
- `PLAN.md:490-500` — `expl-02` correctly uses `expl/consumer-maven` and its test file.
- `sections/verification-publication-steps.md:639-650` — V-CONSUMER still names and executes `examples/basic-consumer`.
- `sections/verification-publication-steps.md:1260-1262` — publication staging still says `examples/` and `expl/`.
- `sections/docs-hygiene-style.md:500-503` — the detailed EXPL layout omits the consumer test file that the master plan requires at `PLAN.md:196-199` and `PLAN.md:494`.

Evidence and reasoning:

The master plan resolved the earlier `[EXAMPLES-STRUCTURE-PLACEHOLDER]` in favor of `expl/consumer-maven`, but the verification section still contains the pre-integration default. Because `PLAN.md` instructs agents to use the section's exact inspections, a fresh implementer or verifier can build the wrong path, stage the wrong path, or create both prohibited example trees. The consumer example is a central EXPL artifact for a Java library; ambiguity here is executable, not merely editorial.

Required correction:

1. Update V-CONSUMER commands, output-file names, step inputs, and publication staging paths to `expl/consumer-maven` everywhere.
2. Remove `examples/` from the default publication path list unless the user explicitly reverses the canonical-location decision.
3. Align the detailed EXPL layout with the master plan by including `consumer-maven/src/test/java/consumer_example/CoreBootstrapConsumerTest.java`.
4. Fix stale line-range references in `PLAN.md`/`expl-02` so they point at the corrected consumer verification block rather than the obsolete `examples/basic-consumer` block.

### 5. BLOCKING — User-visible unresolved decisions are inconsistently surfaced and in two cases silently decided

Affected locations:

- `PLAN.md:683` says plan files are local operational artifacts by default under “Confirmed decisions, not to be reopened,” while `PLAN.md:697` says the public plan-tree decision still requires confirmation.
- `PLAN.md:308` already makes `.gitignore` protection including `plan/` an output of `impl-03`.
- `PLAN.md:429` mandates CI push coverage for at least `impr` plus PRs to `main`.
- `sections/verification-publication-steps.md:1471-1476` explicitly leaves the public/private plan decision, CI purpose-branch trigger decision, and consumer location open for master-plan integration.
- The master unresolved list at `PLAN.md:688-698` does not include the CI purpose-branch exposure decision at all.

Evidence and reasoning:

The user specifically needs unresolved questions surfaced rather than silently decided. The plan currently does both for `plan/`: it is simultaneously confirmed and unresolved. The CI branch-trigger policy is worse: the detailed verification planner explicitly identified it as an open question, but the master plan turns it into a hard acceptance criterion without listing it as a user-visible decision. Publishing internal branch names in public CI may be acceptable, but it is a maintainer choice, not a fact established by the evidence.

Required correction:

1. Remove the plan-file privacy item from “Confirmed decisions” or rephrase it as a provisional default explicitly subject to the execution gate.
2. Make the `plan/` `.gitignore` edit conditional on that confirmation, just as the env-template rename is conditional.
3. Add CI purpose-branch exposure to the unresolved-questions list and make `docs-02` acceptance conditional: either the user confirms `impr`/purpose-branch triggers, or CI remains limited to the existing public trigger model with local verification documented.
4. Do not implement either default silently at `impl-03`/`docs-02`.

### 6. MAJOR — Strict-main file-logging documentation requirements are directionally correct but still under-specified for the exact rebuild/collision behavior a fresh docs implementer must write

Affected locations:

- `sections/docs-hygiene-style.md:85` — inventory row 17 correctly warns about strict-main rebuild behavior but does not state the exact behavior.
- `sections/docs-hygiene-style.md:388-393` — run-folder lifecycle documentation requirement.
- `PLAN.md:444-465` — acceptance prohibits feature-only `MIXED`, literal `<run>` correction, and partial-rebuild-fix documentation.

Evidence and reasoning:

The plan correctly excludes feature-only corrections and correctly states that strict-main has no literal `<run>` directory. That part is sound. But for a fresh implementation agent, “document only behavior verified in strict-main implementation/tests” is not enough for the sharpest edge. Strict-main source shows that `BuildConfigurationsModulesCommand` invokes both basic and additional builders before checking either result, and skips file-logging restart if either result fails (`BuildConfigurationsModulesCommand.java:24-35` in strict `origin/main`). When both succeed, it updates the existing sink without changing the run folder only when lifecycle settings are unchanged; otherwise it stops and creates a replacement controller (`BuildConfigurationsModulesCommand.java:52-77`). Separately, strict-main `FileLoggingController.fetchUniquePath` appends `-2`, `-3`, and so on when a run/recovered/finished directory name collides (`FileLoggingController.java:130-142` in strict `origin/main`). The planned “exact” lifecycle list at `sections/docs-hygiene-style.md:388-393` omits that collision behavior.

Required correction:

1. Add a compact strict-main behavior matrix to the docs plan before execution: both builders invoked, restart only when both succeed, in-place update versus stop/restart branches, failed-restart behavior, and partial module replacement risk if only some builder modules succeed.
2. Include the strict-main unique-path numeric suffix behavior in the exact run-folder naming contract.
3. State explicitly that no strict-main rebuild integration test exists because `FileLoggingRebuildIntegrationTest` is feature-only; documentation must therefore be source-verified and must not claim test-verified rebuild correction behavior.
4. Keep the existing prohibition on `MIXED`, literal `<run>`, and partial-rebuild-fix documentation unchanged.

### 7. MAJOR — LICENSE and NOTICE are inventoried but not assigned to any executable verification step or acceptance criterion

Affected locations:

- `sections/docs-hygiene-style.md:248-249` — says LICENSE should remain exact and NOTICE should be kept unless display-name changes require otherwise.
- `PLAN.md:423-430` — `docs-02` touches security/community/CI files but not `LICENSE` or `NOTICE`.
- `PLAN.md:458-466` — `docs-04` touches README/CHANGELOG/release/migration/platform docs but not `LICENSE` or `NOTICE`.
- `sections/verification-publication-steps.md:561-578` — V-HYGIENE scans those files only for local paths; it does not verify license/notice correctness.

Evidence and reasoning:

The user's readiness lens explicitly includes LICENSE and NOTICE. The current repository has Apache-2.0 text and a notice file, and the section planner correctly says no broad rewrite is expected. But “no rewrite expected” is not the same as verified. No master step owns the simple confirmation that the license remains Apache-2.0, the copyright appendix remains correct, and NOTICE still names the project/holder after coordinate/name changes.

Required correction:

1. Assign LICENSE/NOTICE verification explicitly to `docs-02` or `docs-04`.
2. Add acceptance checks that `LICENSE` remains Apache License 2.0 text, the appendix/copyright holder is correct, and `NOTICE` remains accurate for the public project display name.
3. If either file needs a correction, require a small focused edit rather than silently sweeping it into unrelated documentation work.

### 8. MAJOR — `Automatic-Module-Name` is adopted but final artifact verification still treats it as optional and allows it to be absent

Affected locations:

- `PLAN.md:110-113` — architecture decision adopts `Automatic-Module-Name: io.github.dp3510.core`.
- `PLAN.md:321-325` — `impl-04` output requires jar manifest configuration.
- `sections/verification-publication-steps.md:810-815` — artifact inspection reports duplicate/wrong entries but does not fail when the entry count is zero.
- `sections/verification-publication-steps.md:918` — acceptance remains conditional (“If ... is adopted”) even though the master plan adopted it.

Evidence and reasoning:

This is another master-plan integration inconsistency. The detailed release verification was written when the manifest entry was optional; the master plan later made it a target architecture decision. Under the current script, the dry run can pass with no `Automatic-Module-Name` at all, while `impl-04` claims the configuration is an output. That makes the final evidence weaker than the approved target.

Required correction:

1. Make the release artifact inspection fail unless exactly one `Automatic-Module-Name: io.github.dp3510.core` line is present.
2. Update the acceptance wording to remove the stale conditional.
3. Ideally add an earlier jar-manifest check to `impl-04` or the final non-release verification matrix rather than discovering a missing manifest only in `tests-03`.

### 9. MEDIUM — The privacy gate covers current files but does not explicitly surface the existing Git-history publication decision

Affected locations:

- `PLAN.md:152-155` — current env-template hygiene and controlled audit scope.
- `sections/verification-publication-steps.md:521-522` — real secrets in tracked history trigger escalation, but only real secrets are discussed.
- `PLAN.md:688-698` — unresolved user/external dependencies.

Evidence and reasoning:

Working-tree remediation does not remove host-specific paths, operational metadata, or placeholder-looking values from already-tracked Git history. The plan correctly escalates if plausible real secrets are found in history, but it never asks the user whether the existing history as a whole is acceptable to publish once non-secret private paths or host operational details are confirmed. For a first public portfolio repository, that is a user-visible publication decision. It may be acceptable to publish history as-is, especially if the repository was already public, but the plan should not leave the question implicit.

Required correction:

1. Add an explicit unresolved gate question: may existing Git history be published as-is after current-file sanitization, or does the maintainer require a fresh public repository/history sanitization strategy?
2. Do not prescribe history rewriting in this initiative; merely surface the decision and block final publication approval until it is answered.
3. Keep the stronger real-secret rotation/history-remediation escalation unchanged.

### 10. MEDIUM — The live status file does not yet contain the required step table for the assembled 18-step plan

Affected locations:

- `STATUS.md:30-33` — the step table header exists but contains no rows.
- `PLAN.md:239-550` — the master plan now defines 18 steps.
- `plan-format.md:73-76` — the pipeline format requires one row per step with state and review state.

Evidence and reasoning:

This is outside the assigned readiness lens but is a pipeline-blocking operational defect. A fresh orchestrator cannot track implementation/review state from `STATUS.md` as required. The plan index also still labels the initiative `INTAKE` while the initiative status is `DRAFT`, which is less important but should be corrected in the same operational cleanup.

Required correction:

1. Populate `STATUS.md` with rows for `impl-00` through `tests-03` exactly as defined in `PLAN.md`, all initially pending unless the orchestrator records otherwise.
2. Keep the table synchronized as review and execution states change.
3. Update the plan index status consistently.

## Open questions and unverified assumptions from this critique

1. I did not run Maven builds or tests because this critique was read-only and builds write `core/target`; baseline build health remains correctly gated on `impl-00`.
2. I verified external documentation for the Central Publishing plugin `skipUpload` feature at a high level, but I did not execute the release dry run; its correctness remains an implementation-time verification gate.
3. I did not recheck every external dependency version or CVE state beyond the plan's cited research; the plan correctly requires a Jackson security-patch recheck immediately before implementation.
4. I did not inspect secret values or use them in this verdict. The finding about raw grep exposure is based on the scan shape and tracked env-file presence, not on reproducing any secret material.
5. The downstream evidence spot-check matched the plan's key claims: both downstream POMs depend on `DP-3510-frameworks:core`, the import counts are 101 for the SDK and 164 for infra-plane, and infra-plane uses the scan string `{"infra_plane", "core"}`.
6. The style-guide correction itself is one of the plan's strong points: the two write targets are exactly `/home/main/.codex/skills/dp3510-java-style/SKILL.md` and `/home/main/.devin/rules/dmitrij-java-style.md`, the replacement sentence accurately restricts `// WRITE` to genuine CRUD sections and defines `// IMPL` for non-CRUD implementation/operational sections, and plugin-cache copies are explicitly excluded. I found no blocking defect in that part of the plan.

## Required outcome before approval

The planner should revise the plan for findings 1-10 and route the revised plan through another critique round. The most important corrections are the secret-safe hygiene redesign (findings 1-2), the static regex repair (finding 3), the EXPL path reconciliation (finding 4), and the restoration of unresolved decisions to user-visible gates (finding 5).
