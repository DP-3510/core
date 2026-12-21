# Critic verdict — round 1, steps / verification / publication

- initiative: `oss-readiness-core`
- lens: step decomposition, verification realism, review-loop operability, publication plan, cost honesty, risk/rollback/escalation gates
- reviewed plan version: `PLAN.md` dated/last-updated 2026-12-09, STATUS `DRAFT`
- verdict: `CHANGES_REQUESTED`

## Evidence reviewed

Read `PLAN.md`, `STATUS.md`, all three section files, all six research artifacts, the plan-format contract, and the critic/reviewer/implementer role contracts. I also performed read-only repository spot checks. The strict-main counts claimed by the plan were confirmed against `origin/main`: 83 production Java files, 21 test Java files, 279 production `import core.*` statements, 86 test `import core.*` statements, 97 `@Test` annotations, four exact `// WRITE` section comments, nine tracked env-template paths, and zero tracked `plan/` paths. The repository-evidenced CI command is present at `.github/workflows/ci.yml:26-27`.

## Findings ordered by severity

### 1. BLOCKING — independent step review is not operable under the no-early-commit constraint as written

Affected locations: `PLAN.md:84`, `sections/verification-publication-steps.md:1412-1416`, `STATUS.md:32-33`.

Evidence and reasoning: the plan correctly recognizes that step-scoped review evidence is mandatory, but it does not define the mechanism. It only says the orchestrator “must preserve reproducible step-scoped diffs/patches/worktree evidence” and otherwise stop. That is not executable enough for fresh agents. In one cumulative uncommitted worktree, `git diff` after later steps is cumulative rather than step-scoped, and ordinary `git diff` does not include newly created untracked files such as renamed sources, `STYLE_GUIDE.md`, `RELEASING.md`, `expl/**`, or the two new test classes. The user-level style-guide edits in `impl-01` are outside the repository and also have no defined before/after evidence format. `STATUS.md` additionally has an empty step table even though the master plan now contains 18 steps, so the required durable state machine cannot yet track implementation/review states.

Precise correction required: before approval, define the exact evidence mechanism and paths. For example, require the orchestrator to capture immediately after every step a numbered evidence directory such as `plan/oss-readiness-core/step-evidence/<step-id>/` containing the tracked diff, explicit untracked-file patches or hashes/content copies, exact command outputs, file list, base commit, and timestamp; or use another concrete isolated-worktree mechanism. Specify who captures it, when it is captured, how reviewers receive it, and how fix rounds are diffed. Populate `STATUS.md` with all 18 step rows before execution. If the chosen mechanism is incremental local commits, that must be explicitly approved by the user rather than assumed.

### 2. BLOCKING — two “old core reference” static sweeps cannot pass after a correct migration

Affected locations: `sections/verification-publication-steps.md:383-389` and `sections/verification-publication-steps.md:574-583`.

Evidence and reasoning: the hard checks use `grep -RInE '\bcore\.(main|tools|...)\.'`. A correct new import such as `import io.github.dp3510.core.main.CoreStarter;` also contains `core.main.` with a word boundary before `core` because the preceding character is a dot. I verified this behavior with GNU grep 3.12. Therefore `OLD_CORE_TYPE_REFERENCES` and the equivalent active-docs sweep will match correct migrated imports and can never be empty as required. This makes V-STATIC-PKG and part of V-HYGIENE objectively impossible.

Precise correction required: replace the regex with a form that excludes the `io.github.dp3510.` suffix context, or use a small Python scanner. A grep-only shape such as `(^|[^A-Za-z0-9_.])core\.(main|tools|configs|builders|terminal|secrets|loaders|interfaces|lifecycle|processing|setters)\.` is closer because it rejects `io.github.dp3510.core.main` while still catching imports, quoted old literals, and old fully qualified references. Keep the existing anchored `^package core`/`^import core` checks and update both the production-source and documentation acceptance text.

### 3. BLOCKING — the canonical consumer-example location and verification commands remain internally inconsistent

Affected locations: `PLAN.md:31`, `PLAN.md:179-200`, `PLAN.md:531`, `PLAN.md:591`, `sections/verification-publication-steps.md:639-650`, `sections/verification-publication-steps.md:1084-1097`, `sections/verification-publication-steps.md:1476`, `sections/verification-publication-steps.md:1486`.

Evidence and reasoning: the master plan chooses `expl/consumer-maven` as the only canonical consumer and explicitly says not to create `examples/basic-consumer`. The verification section still contains `[EXAMPLES-STRUCTURE-PLACEHOLDER]`, uses `examples/basic-consumer` in the executable commands, and repeats the unresolved choice in its open questions/assumptions. This is not merely stale prose because `tests-02` is told to execute the exact V-CONSUMER inspections. The master also says those inspections are in `sections/verification-publication-steps.md:234-617`, but V-CONSUMER actually starts at line 639. Similarly, `PLAN.md:591` points to lines `234-392` for checks whose Spring/Jackson static portion continues through line 440.

Precise correction required: update the verification section to the chosen `expl/consumer-maven` path everywhere, remove the placeholder/default references to `examples/basic-consumer`, provide exact consumer build and dependency-tree commands for that path, and correct the master line-range references. Make clear which parts of the old compressed step machine are superseded planner input rather than executable evidence.

### 4. BLOCKING — the build-plugin ordering contradicts the migration architecture and weakens the controlled isolation gates

Affected locations: `PLAN.md:146`, `PLAN.md:316-330`, `sections/migration-architecture.md:244-250`, `sections/migration-architecture.md:613-632`.

Evidence and reasoning: the master schedules `impl-04` build-plugin modernization before the pure package rename. The migration architecture explicitly states the opposite ordering policy: the general plugin upgrade occurs after package and external-dependency migrations so new warnings are attributable to the isolated plugin step, and `MA-07` depends on `MA-06`. `impl-04` even permits “minimal warning-correction source files” before the rename, which can contaminate the otherwise pure rename evidence and block the mechanical migration on unrelated compiler-plugin behavior. The master does not explain why it reversed the detailed architecture.

Precise correction required: either reorder the master steps to match the architecture — pure coordinate/package rename with the existing dependency/plugin generation, then Spring/JUnit, then Jackson, then plugin modernization/JAR metadata — or explicitly justify the reversal and update the migration architecture so implementers receive one consistent order. The safer correction is to move general plugin modernization after dependency migration and place `Automatic-Module-Name` in that later isolated build-metadata step.

### 5. BLOCKING — `docs-03` is too large for one fresh-context implementation step

Affected locations: `PLAN.md:433-449`, `sections/docs-hygiene-style.md:67-86`, `sections/migration-architecture.md:411-415`.

Evidence and reasoning: `docs-03` combines at least three different kinds of work: correcting 17 inventoried behavior/default/build mismatches, creating ten missing file-logging argument pages, and classifying/updating a 99-candidate package/coordinate documentation sweep across 36 files. It touches most of `docs/1.5.0`. Unlike the atomic mechanical package rename, this requires editorial judgment and behavioral verification in several independent domains. A fresh-context agent cannot reliably complete and evidence it as one focused session without inventing priorities or mixing partially independent review concerns.

Precise correction required: split `docs-03` into smaller steps, at minimum: (a) strict-main behavior/default synchronization including boot-order and terminal/default corrections; (b) the ten file-logging argument pages and index/link validation; (c) active coordinate/package/Spring-scan documentation sweep; and optionally (d) Docker integration documentation if it is not fully owned by `impl-03`. Update dependencies, review evidence, and the cost estimate accordingly.

### 6. BLOCKING — the env-template audit is not strong enough for public hygiene and does not inspect history

Affected locations: `sections/verification-publication-steps.md:491-522`, `sections/verification-publication-steps.md:1361-1368`.

Evidence and reasoning: the audit treats any digit-only value as safe (`normalized.isdigit()`), regardless of whether the key is `KEY_STORE_PWD`, a token, or another secret-like key. A real numeric password would therefore pass the readiness gate. The plan correctly warns that real secrets in tracked history require escalation, but provides no history inspection or maintainer-attestation gate. Replacing a secret in the current worktree does not remove it from the git history that would become public.

Precise correction required: make the audit key-sensitive: for password/token/secret/credential/private-key-like names, only empty values or explicit placeholder markers should pass; numeric and realistic opaque values must be `REVIEW-REQUIRED`. Add either a no-value automated history audit over all revisions of the tracked env-template paths or an explicit maintainer manual-history-review prerequisite with recorded evidence. Keep the no-printed-values rule.

### 7. BLOCKING — rollback uses moving `origin/main` instead of the immutable approved baseline

Affected location: `sections/verification-publication-steps.md:1418-1425`.

Evidence and reasoning: rollback instructs `git restore --source=origin/main --worktree -- <explicit paths>`. If `origin/main` advances during implementation, this silently restores files from the newer main rather than from the strict baseline approved at `impl-00`, violating the no-silent-synchronization rule and potentially importing unresearched changes during rollback.

Precise correction required: record the exact baseline commit hash in `STATUS.md` during `impl-00` and use that immutable hash in all rollback examples, for example `git restore --source=<recorded-base-sha> --worktree -- <explicit paths>`. Keep the explicit-path and no-broad-reset rules.

### 8. BLOCKING — publication instructions are not reconciled between the master plan and the detailed publication section

Affected locations: `PLAN.md:623-630`, `sections/verification-publication-steps.md:1246-1291`.

Evidence and reasoning: the master commit split differs from the detailed section. The master puts CI/Dependabot in a separate final commit and documentation before examples; the detailed section puts CI/Dependabot in the first hygiene commit and examples before documentation. The master also references `sections/verification-publication-steps.md:1206-1220` for the finer commit sequence, but those lines are plan-file exclusion controls; the finer sequence is actually at `1277-1291`. Finally, the broad migration commit will necessarily include the four earlier comment-only style edits inside the same files, but the master commit description does not disclose that mixed content. A publication operator reading both artifacts receives conflicting instructions.

Precise correction required: make one canonical commit table and delete or explicitly mark the other as superseded. Correct the line reference. For the no-early-commit default, state exactly which small in-file changes are unavoidably folded into the atomic migration commit and make the commit message/approval text accurately describe them. Keep explicit pathspecs and the existing prohibition on `git add .`, `git add -A`, and `git commit -a`.

### 9. MAJOR — the release dry-run descriptor preflight is weaker than the plan claims

Affected locations: `sections/verification-publication-steps.md:681`, `sections/verification-publication-steps.md:748-755`, `sections/verification-publication-steps.md:908-920`.

Evidence and reasoning: the preflight checks only `grep -q 'skipUpload'` and `grep -q 'centralBaseUrl'` in free-form `help:describe` output. A mention inside another parameter's description could satisfy the substring check without proving that the exact parameter exists in the plugin descriptor. The layered controls — copied POM, empty settings, loopback endpoint, and production-POM immutability checks — are good and materially reduce upload risk, so this is not a catastrophic flaw by itself, but the plan overstates the proof.

Precise correction required: make the preflight structural. Inspect the exact resolved plugin JAR's `META-INF/maven/plugin.xml` for both parameter names, or parse `help:describe` output for parameter headings rather than arbitrary substrings. Also verify the copied POM XML itself contains the injected `skipUpload=true` and loopback `centralBaseUrl` before any deploy probe.

## Non-blocking observations

1. The cost estimate at `PLAN.md:243` is more honest than the compressed earlier estimate because it uses the higher 40-44 session budget. Nevertheless it still assumes most steps fit one implementer session and does not explicitly price the step-evidence management mechanism or the needed `docs-03` split. Recalculate after corrections.
2. The serial dependency chain is conservative and mostly coherent. Step IDs are unique. The atomic 104-file package rename is large but acceptable as one mechanical boundary because the plan provides exact inventories, do-not-rename rules, and validation gates; it should not be split if the goal is a single compilable pure-rename gate.
3. The baseline gates are strong: fresh fetch, strict hash/advanced-main escalation, branch equality, tracked-worktree cleanliness, Java/Maven version checks, and a mandatory green baseline build are all appropriate.
4. The master publication plan correctly keeps publication unapproved until explicit gates, targets `impr` rather than `main`, forbids broad staging, excludes `plan/`, blocks `main` direct commits, and makes push contingent on final approval and completed reviews. Those parts should be preserved.
5. The release dry run is conceptually safe in design because it uses a copied project/POM, no credentials, no GPG, loopback defense-in-depth, and explicit non-upload limitations. It should be retained after strengthening the descriptor proof.

## Open questions and unverified assumptions

1. Execution-blocking user decisions remain open by design: env-template rename policy, Central namespace ownership, old-artifact distribution, security contact channel, public/private plan-tree decision, and Jackson patch state. They are honestly disclosed, but the execution gate must resolve the ones needed by `impl-03`, `impl-07`, docs, and release wording.
2. I did not run Maven builds or the release dry run because this critique artifact is read-only outside the verdict file and those commands write build output.
3. External dependency versions were not independently reverified against live upstream beyond spot-checking the Central publishing documentation; the plan already requires an implementation-time recheck for Jackson and plugin versions.

## Required next action

Return these findings to the planner/orchestrator. Another critique round is required after revision because the blocking findings affect execution readiness, verification validity, review independence, and publication operability.
