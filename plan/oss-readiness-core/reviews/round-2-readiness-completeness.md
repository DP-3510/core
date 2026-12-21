# Critic verdict — round 2 readiness/completeness

- initiative: `oss-readiness-core`
- lens: readiness and completeness against the user's open-source goal, with focused verification of the round-1 readiness blockers
- reviewed plan version: `PLAN.md` dated 2026-12-09, `STATUS: DRAFT`, the three revised section files, `STATUS.md`, and the round-1 readiness verdict
- review date: 2026-12-09

## Verdict: CHANGES_REQUESTED

Round 2 fixes several important round-1 defects: raw recursive public-path greps over `docker` were replaced by file-type-filtered scans; the old-core reference regex now uses negative-prefix logic; `expl/consumer-maven` is the canonical location in the master plan, consumer verification, and publication staging; plan-tree privacy, CI purpose-branch exposure, and git-history publication privacy are visible as unresolved gates; LICENSE/NOTICE verification is assigned in the master `docs-02` step; `Automatic-Module-Name` is mandatory in artifact inspection; and the no-early-commit step-evidence mechanism is much clearer.

The plan is still not approval-ready. The env audit does not implement its own sensitive-key acceptance rule, the strict-main file-logging behavior matrix remains factually incomplete in exactly the area round 1 asked to be precise, the live step table is still absent, and several detailed planner-local instructions remain inconsistent with the authoritative master plan.

## Findings ordered by severity

### 1. BLOCKING — V-ENV still lets non-placeholder sensitive values pass because placeholder detection is substring-based and key exceptions contradict the stated policy

Affected locations:

- `sections/verification-publication-steps.md:510-529` — marker list and `secret_value_key` predicate.
- `sections/verification-publication-steps.md:548-556` — sensitive-key pass/fail logic.
- `sections/verification-publication-steps.md:570-575` — acceptance claims that only empty values or explicit placeholders may pass for sensitive keys.
- `sections/docs-hygiene-style.md:296-299` — the stricter key-aware policy the audit is supposed to implement.
- `PLAN.md:317` — master acceptance repeats that sensitive keys pass only when empty or explicitly placeholder-shaped.

Evidence and reasoning:

The audit treats any sensitive value containing a substring such as `<`, `>`, `example`, or `change-me` as `obvious_placeholder`. That is not an explicit placeholder shape. A real password or token can legally contain angle brackets or those substrings; because V-ENV prints only the key and length, the reviewer would receive a passing `placeholder-or-safe-default` classification and would not know that the value was not actually a placeholder. This directly violates the plan's own acceptance language at `sections/verification-publication-steps.md:572` and `PLAN.md:317`.

The key predicate also returns non-sensitive for every key ending in `_FILE` before checking password/token/credential material (`sections/verification-publication-steps.md:515-525`). That contradicts the prose one paragraph earlier, which says password-file names are secret-value keys and that only deliberate path/coordinate keys are exceptions. Even if a `*_PASSWORD_FILE` value is normally a path rather than secret material, the current broad exception means a numeric or ordinary accidental secret under such a key can be treated as a safe non-sensitive value. The classifier is therefore not the deliberate key-aware predicate required by round 1.

Required correction:

1. For sensitive keys, accept only empty values or full-match, explicitly enumerated placeholder forms such as an allowlisted `REPLACE_ME`/`<REPLACE_ME>` style pattern. Do not pass a value merely because a placeholder-looking substring appears anywhere inside it.
2. Resolve the `_FILE` contradiction deliberately: either classify password/token/credential/private-key/key-material `_FILE` keys conservatively as sensitive, or replace the broad `_FILE` exception with a narrow documented list of pure path/coordinate keys. Do not silently exempt secret-file keys through a generic suffix rule.
3. Include the missing secret-material synonyms needed by the stated policy, at minimum passphrase and key-material forms, while keeping explicit non-secret exceptions such as `NTW_VAULT_SECRET_PATH` and store location/type/alias keys narrow.
4. Keep every uncertain value as `REVIEW-REQUIRED`; the audit must fail closed, never silently pass because a secret resembles a substring-based placeholder.

### 2. MAJOR — The necessary env-file exclusion creates an unverified host-path blind spot inside the env templates themselves

Affected locations:

- `sections/verification-publication-steps.md:613-644` — V-HYGIENE excludes every env-like path from value-printing scans.
- `sections/verification-publication-steps.md:493-565` — V-ENV is the only replacement inspection for those files but has no forbidden-host-path classification.
- `PLAN.md:320` — `impl-03` claims safe scans show no active `/srv/docker-fs` or local-machine path in public Docker/template files.
- `PLAN.md:643` — env-like files are inspected only through V-ENV.

Evidence and reasoning:

Excluding env-like files from V-HYGIENE is correct and fixes the round-1 secret-printing defect. However, the nine tracked Docker templates are themselves public template files, and V-HYGIENE no longer checks them for `/srv/docker-fs`, `/home/`, or `/Users/`. V-ENV does not classify those substrings either; it only classifies placeholder/safe-default status. Under the current substring logic, a host-specific value containing a placeholder marker can pass, and even after correction of finding 1 there is no explicit rule that a placeholder-shaped `/srv/docker-fs` path is forbidden. Therefore the master acceptance at `PLAN.md:320` is not actually enforced for the env-template portion of `docker/java-21`.

Required correction:

1. Extend V-ENV with a no-value forbidden-host-path classification for `/srv/docker-fs`, `/home/`, and `/Users/` in env-like files. Output only the path, line number, key, sensitivity class, classification, and value length, never the value.
2. Treat any such host-path classification as `REVIEW-REQUIRED` or a hard failure regardless of whether the value otherwise looks placeholder-shaped.
3. State in `impl-03` and final V-HYGIENE acceptance that public-path freedom covers env templates through this key-only V-ENV extension, while non-env public files remain covered by the file-type-filtered scans.

### 3. MAJOR — The strict-main file-logging behavior matrix is still factually incomplete and partly inaccurate

Affected locations:

- `sections/docs-hygiene-style.md:396-406` — strict-main lifecycle/rebuild matrix.
- `PLAN.md:494-498` — `docs-04` acceptance repeats the incomplete behavior model.

Evidence and reasoning:

The revision correctly adds the double-builder invocation, double-success restart gate, in-place update branch, collision suffixes, and the absence of a strict-main rebuild integration test. Those parts are improvements. The exact behavior is still wrong or under-specified in three ways:

1. The plan says partial module replacement risk exists “if one builder succeeds and the other fails” (`sections/docs-hygiene-style.md:405`, `PLAN.md:496`). Strict-main evidence is broader: `ModuleBuilderController` immediately installs each successful basic module before returning an aggregate error (`origin/main:core/src/main/java/core/builders/ModuleBuilderController.java:43-73`) and does the same for additional modules (`origin/main:core/src/main/java/core/builders/ModuleBuilderController.java:93-125`). Therefore partial replacement can occur whenever any subset of module builds succeeds before any aggregate builder failure, including cases where both top-level builder results fail. Round 1 specifically requested the partial-builder-module risk, not only the narrower one-builder-succeeds/one-fails case.
2. The replacement branch is not always “created and started.” In strict main, `FileLoggingController.startWithResult` returns a successful `ProcessingResult` with data `false` when file logging is disabled (`origin/main:core/src/main/java/core/tools/debugging/FileLoggingController.java:55-61`). `BuildConfigurationsModulesCommand` checks only `getSuccess()` and then installs the replacement controller (`origin/main:core/src/main/java/core/terminal/available_commands/configurations_secrets_managment/BuildConfigurationsModulesCommand.java:70-77`). A lifecycle change to disabled can therefore stop the old controller and install a non-running replacement controller; it is not accurate to document that branch universally as a started replacement.
3. When replacement start truly fails after the old controller was stopped, the command returns before `ModuleManager.setFileLoggingController(replacementController)` (`BuildConfigurationsModulesCommand.java:67-77`). File logging is not restarted, and the module manager still references the old, now-stopped controller. The current requirement says only “not restarted,” which omits the operationally important stale-stopped-controller state a docs implementer must describe accurately.

Required correction:

1. Reword the partial-rebuild requirement to cover every partial module replacement caused by per-module immediate installation before aggregate builder failure, including double-failure cases.
2. Add the disabled-file-logging replacement branch explicitly: stop of the old controller, successful non-running replacement result, and installation of that non-running replacement controller.
3. Add the failed-start state explicitly: old controller already stopped, replacement not installed, module manager still references the stopped old controller.
4. Keep the existing prohibitions on feature-only `MIXED`, literal `<run>` correction, and partial-rebuild-fix documentation unchanged.

### 4. MAJOR — The live operational state still has no step rows, and the plan index remains stale

Affected locations:

- `STATUS.md:30-33` — the step table header exists but contains zero rows.
- `PLAN.md:254-621` — the authoritative plan now defines 21 steps.
- `PLAN.md:86` — the master plan defers population of those rows to the orchestrator before execution.
- `plan/README.md:3-5` — the initiative index still says `INTAKE` even though the initiative is in draft/review.
- `/home/main/.config/devin/skills/task-to-impl/format/plan-format.md:67-79` — the pipeline contract requires one row per step in the live status file.

Evidence and reasoning:

Round 1 already identified this defect and required rows for the assembled steps. The rows are still absent. The revised plan now says the orchestrator must populate them before execution, but that does not make the current durable plan tree coherent for approval: a fresh orchestrator still cannot inspect `STATUS.md` and see the 21 authoritative step states or review states. The stale `INTAKE` index compounds the operational inconsistency.

Required correction:

1. Populate `STATUS.md` with exactly the 21 authoritative step IDs in master-plan order: `impl-00` through `impl-08`, `tests-01`, `docs-01` through `docs-06`, `expl-01` through `expl-03`, `tests-02`, and `tests-03`, initially `PENDING` with review state not started unless the orchestrator records otherwise.
2. Keep evidence and review-state links synchronized with the step-evidence mechanism in `sections/verification-publication-steps.md:1051-1069`.
3. Update `plan/README.md` from `INTAKE` to the current coherent planning/review status.

### 5. MEDIUM — The env-template decision timing still contradicts the authoritative step order in one verification gate

Affected locations:

- `sections/verification-publication-steps.md:1281-1290` — risk gate says the `.env` versus `.env.example` layout must be explicit before `impl-04`.
- `PLAN.md:306-320` — the layout decision is required for `impl-03`, the env/template hygiene step itself.

Evidence and reasoning:

The authoritative order executes env/template hygiene as `impl-03`; `impl-04` is already the package/coordinate migration. Saying the layout can remain undecided until before `impl-04` is too late and contradicts the master acceptance that the confirmed policy or approved fallback must be recorded before `impl-03` implementation.

Required correction:

Change the verification risk gate to require the env-template layout decision before `impl-03` begins, or explicitly before any env/template remediation edit. Keep the master-plan conditional wording unchanged.

### 6. MEDIUM — Planner-local detailed step schemas still conflict with master artifact/touch requirements for EXPL and LICENSE/NOTICE evidence

Affected locations:

- `sections/docs-hygiene-style.md:736-751` — `DHS-EXPL-02` touches only `expl/downstream/` and `expl/consumer-maven/`; its outputs omit both the consumer test and the Docker expectations artifact.
- `sections/docs-hygiene-style.md:493-518` — the same file's required layout includes `expl/docker/java-21-template-expectations.md` and `consumer-maven/src/test/java/consumer_example/CoreBootstrapConsumerTest.java`.
- `sections/docs-hygiene-style.md:583-588` and `sections/docs-hygiene-style.md:616-620` — required content for both omitted artifacts.
- `PLAN.md:558-568` — master `expl-02` correctly requires `expl/docker`, the consumer test, and canonical `expl/consumer-maven` verification.
- `sections/docs-hygiene-style.md:699-716` — `DHS-DOCS-03` acceptance verifies LICENSE/NOTICE, but `touches` at line 706 omits both files.
- `PLAN.md:447-460` — master `docs-02` correctly includes `LICENSE` and `NOTICE` in touches and acceptance.

Evidence and reasoning:

The master plan is authoritative, but the detailed section explicitly says its planner-local steps are to be used for content ownership and acceptance detail (`sections/docs-hygiene-style.md:627`). A fresh implementer or reviewer using those detailed schemas can therefore miss required artifacts or fail to capture them in step evidence, even though the master plan requires them. This is no longer the round-1 canonical-location contradiction — `expl/consumer-maven` itself is now consistent — but the artifact-level synchronization is still incomplete.

Required correction:

1. Update `DHS-EXPL-02` touches/outputs/acceptance to include `expl/docker/`, `docker/java-21-template-expectations.md`, and `consumer-maven/src/test/java/consumer_example/CoreBootstrapConsumerTest.java`, or remove the conflicting planner-local output list and state that the master outputs are the only operative artifact list.
2. Add `LICENSE` and `NOTICE` to the detailed community-step touches, or make the master `docs-02` touch domain explicitly controlling for evidence capture.
3. Re-scan the planner-local step schemas for any remaining output/touch mismatch against the 21-step master table before approval.

## Open questions and unverified assumptions from this critique

1. I did not read `.env` or `*.env` contents and did not run Maven builds/tests; this critique was read-only apart from writing this verdict file. Baseline build health remains correctly gated on `impl-00`.
2. I verified the corrected old-core regex shape against representative old and new package strings read-only: the negative-prefix pattern matches old `core.tools...` references and does not match correct `io.github.dp3510.core.tools...` references.
3. Another focused critique round is required after planner revision because finding 1 is a blocking safety defect.
