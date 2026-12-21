# STATUS — unified-command-surface

STATE: COMPLETED
TYPE: impr (improvement/refactor)
TARGET REPO: /home/main/Projects/Repositories/own/sdks/core (plan host)
CROSS-REPO WRITE: none yet — per-repo publication decisions pending user approval
READ-ONLY RESEARCH ROOTS: /home/main/Projects/Repositories/own/{sdks,apps,other}

## Steps
Planner delivered `sections/execution-plan.md` (step decomposition, cross-repo
orchestration, risk register, verification strategy). r1 critic fixes applied:
MDC/RMDC/FE impl steps re-scoped to VERIFY-ONLY (manifest marks all their names
unchanged); FE phantom-file attribution corrected to QRE; depends_on concretized
(`$ help`/`$ all-stats` frozen → no app→core/sdk edges); CHANGELOG criterion added;
gating text corrected (rename-manifest.md exists, binds naming-spec.md §3; approval =
ratify dispositions + OQ-1..OQ-6); PLAN.md 14-section assembly flagged as pending
orchestrator task. Decision gates collapsed into `policy-gates` step.

Naming planner delivered `sections/naming-spec.md` (canonical verb vocabulary,
suffix rules, complete rename mapping = the rename manifest, alias/deprecation
policy, out-of-scope, open questions OQ-1..OQ-6) plus `sections/rename-manifest.md`
pointer so execution-plan steps resolve their manifest input.

Critic r1 fixes applied: F1 FE/QRE `RunRandomEntriesSimulationCommand` misattribution
corrected in naming-spec §3.6/§3.7, rename-impact.md §2.3, execution-plan `app-fe-rename`
goal + R5; F2 core counts corrected to 30 registrations / 20 canonical names;
F3 `list-<noun>` rule scoped outside group namespaces; F4 `force-` verb added to §1.1;
F5 infra-plane help path `command/main/` (singular) fixed in execution-plan touches.
Note: completeness-critic F2/F3 (re-scoping no-op impl steps, depends_on concretization)
target execution-plan structure — left for the execution-plan owner / next revision.

## Approval gate (2026-12-12)

- User APPROVED the plan. Decisions: purpose branch = `dev` for ALL repos; after all work finishes, merge `dev`→`main` per repo (explicit instruction covers all touched repos).
- OQ ratification (user: "other, I approve" → spec recommendations accepted):
  - OQ-1: bare `$ stats` kept as hidden alias of `main-stats`.
  - OQ-2: REST/command name coupling — no forced mirroring; endpoint names are decided per-repo at rename time (divergence acceptable, document when it happens).
  - OQ-3: binance-data-collector excluded; §3.8 names recorded as future migration spec.
  - OQ-4: `force-catch-up` kept; `force-` documented as job-modifier prefix.
  - OQ-5: hard removals confirmed — `run-stats`, `src-stats`, `saved-cofngis` get NO aliases.
  - OQ-6: publication = `dev` branch per repo, merge to `main` when the initiative completes (user instruction).
- STATE → APPROVED; stage → STEP EXECUTION.

## Step table

| id | stage | state | agent | review | notes |
|---|---|---|---|---|---|
| policy-gates | expl | DONE | orchestrator | n/a | OQ-1..OQ-6 ratified at approval (recorded above) |
| app-mdc-verify | tests | VERIFIED | implementer | REVIEWED-ACCEPTED (reviews/review-app-mdc-verify-r1.md) | Zero file changes. L2CommandSetter registers exactly the 8 §3.4 canonical names (`$ help` replace + 3× load-binance-*-market-data, validate-integrity, reload-remote-config, remote-config-stats, reload-remote-report, remote-report-stats). L2HelpCommand lists the same 7 non-help names. `grep -rn 'remote-configs\|remote-reports' market-data-collector/src/ docs/ README.md` → zero hits. No other placeCommand/replaceCommand calls or embedded `[$ ...]` name strings in src. Docs contain no command-name references. `mvn -B -ntp -f market-data-collector/pom.xml clean verify` → BUILD SUCCESS (Tests run: 3, Failures: 0). Repo `git status` clean on `dev`. |
| app-rmdc-verify | tests | VERIFIED | implementer | REVIEWED-ACCEPTED (reviews/app-rmdc-verify-r1.md) | runtime-market-data-collector: all 14 registered `$` names already canonical per naming-spec §3.5 — `runtime-start/stop/status`, `collection-start/stop/status`, `force-catch-up`, `reload-remote-config`, `remote-config-stats`, `apply-remote-config`, `reload-remote-report`, `remote-report-stats`, `flush-remote-report`, `help` (L2CommandSetter.java:34-47; L2HelpCommand.java:21-37). Zero hits for `remote-configs`/`remote-reports` plurals in src/, docs/, README.md. `InfrastructureController` REST endpoints out of scope per OQ-2. Zero file changes. `mvn -B -ntp -f runtime-market-data-collector/pom.xml clean verify` → BUILD SUCCESS (50 tests, 0 failures). |
| app-qre-rename | implementation | IMPLEMENTED | implementer subagent | REVIEWED-ACCEPTED (reviews/review-app-qre-rename-r1.md) | QRE L2 surface rename per naming-spec §3.7. Files: L2CommandSetter.java (canonical singular names + 5 hidden-alias placeCommand lines), L2HelpCommand.java (canonical-only help; research-candidates/validate-candidate/inspect-positions removed), NextGenCommandSupport.java:388, RunRandomEntriesSimulationCommand.java:89,101, ReloadRemote{Configurations,Reports}Command.java log strings. Verify: `mvn -q clean compile` OK; `mvn -B -ntp -f quant-research-engine/pom.xml clean verify` BUILD SUCCESS (no tests in module). Residual plural grep hits = hidden-alias registrations only + one dev-test comment naming a notes doc file. |
| app-qre-docs | docs | VERIFIED | implementer subagent | REVIEWED-ACCEPTED (reviews/review-app-qre-docs-r2.md) | QRE current operational docs updated to canonical singular names per naming-spec §3.7/§5. Files: `notes/docs/01-getting-started.md`, `notes/docs/04-configuration/01-remote-configurations.md`, `notes/docs/05-usage/01-commands.md`, `notes/docs/07-troubleshooting.md`, `notes/next-gen-qre/03-upper-layers/05-terminal-commands.md`, `notes/next-gen-qre/04-delivery/10-operational-instructions.md`. Plural→singular renames applied (`reload-remote-config`, `remote-config-stats`, `reload-remote-report`, `remote-report-stats`); `$ qre-modules-stats`→`$ modules-stats`; quoted error message `[$ reload-remote-configs]` updated to match new code string (`NextGenCommandSupport.java:388`); demoted aliases `$ research-candidates`/`$ validate-candidate` removed from the indicative command list in 05-terminal-commands.md and marked `(hidden alias)` in the 01-commands.md Alias column (kept as alias notes in 10-operational-instructions.md comments). `presets/README.md`, `docs/`, `README.md`, `CHANGELOG.md`, `notes/docs/05-usage/02-workflows.md` had zero hits — unchanged. Verify: `grep -rn 'reload-remote-configs\|remote-configs-stats\|reload-remote-reports\|remote-reports-stats\|qre-modules-stats' notes/ docs/ presets/ README.md CHANGELOG.md` → zero hits (exit 1). Historical `plan/**` untouched; no commits on `dev`. FIX CYCLE r1 (reviews/review-app-qre-docs-r1.md): blocking finding fixed — `10-operational-instructions.md` now uses canonical core names `$ edit-env-var` (hidden alias `$ edit-env`) and `$ rebuild-config` (hidden alias `$ rebuild-conf`) at ~line 102, and `$ edit-env-var` + `$ rebuild-config` at ~line 122; alias comments at ~155/157 now say "hidden alias". Re-verified: acceptance grep → zero hits (exit 1); `grep -rn '\$ edit-env\b\|\$ rebuild-conf\b'` → only the two `(hidden alias …)` parentheticals remain. r2: reviewer re-verified lines ~102/~122 canonical direction, re-ran acceptance grep (zero hits, exit 1), confirmed no other core-name drift (`edit-env`/`rebuild-conf` appear only inside "hidden alias" parentheticals), and confirmed `git diff` still limited to the 6 declared docs files + residual accepted .java edits. |
| app-infra-plane-rename | implementation | IMPLEMENTED | implementer subagent | REVIEWED-ACCEPTED (reviews/review-app-infra-plane-rename-r1.md) | `saved-services/-configs/-reports/-tokens/-entities` → `list-*` canonical with old names as hidden aliases via shared command instance; `$ saved-cofngis` hard-removed (zero hits in src/). `reload-*`/`purge-*` unchanged; `$ help` replace untouched. L1HelpCommand shows `[$ list-*]` only, group renamed "List entities". No embedded `[$ saved-*]` name strings in command classes; no startup validators/guards duplicate names. Files: `infra-plane/.../setters/L1CommandSetter.java`, `infra-plane/.../command/main/L1HelpCommand.java`. Verify: `mvn -q -B -ntp -f infra-plane/pom.xml compile` → exit 0 (BUILD SUCCESS, quiet). Repo `git status` clean apart from edits; `plan/` untouched. |
| app-infra-plane-docs | docs | VERIFIED | implementer subagent | REVIEWED-ACCEPTED (reviews/review-app-infra-plane-docs-r1.md) | Zero file changes — docs already clean. `docs/` contains only `docs/README.md` (5-line index stub, no command names); `README.md` (33 lines) and `CHANGELOG.md` (Unreleased entry lists only repo-doc alignment, no command names) contain zero `saved-*`/`list-*` references. Acceptance `grep -rn 'saved-services\|saved-configs\|saved-reports\|saved-tokens\|saved-entities' docs/ README.md` → zero hits (exit 1). Repo-wide check: remaining `saved-*` hits are only hidden-alias registrations in `L1CommandSetter.java:30-46` (runtime, not docs) and historical `plan/core-alignment/**` (explicitly out of scope). `plan/` untouched; no commits. |
| app-fe-verify | tests | VERIFIED | implementer | REVIEWED-ACCEPTED (reviews/review-app-fe-verify-r1.md) | feature-engine: all 10 registered `$` names already canonical per naming-spec §3.6 — `$ help` (replace) + `parse-binance-market-data`, `delete-parsed-features`, `strategies-stats`, `startup-stats`, `parallelism-stats`, `reload-remote-config`, `remote-config-stats`, `reload-remote-report`, `remote-report-stats` (L2CommandSetter.java:37-62,217-237 — placedCommands map, placeCommand/replaceCommand calls, NONINTERACTIVE/INTERRUPTIBLE/L2_COMMAND_KEYS lists all consistent). `L2StartupValidator.REQUIRED_COMMANDS` (:40-49) holds the documented 8-name required subset (excludes `delete-parsed-features`/`parallelism-stats` by design — unchanged per §3.6); `L2StartupValidatorTest.java:211-218` mirrors the same 8; `TerminalRuntimeTest` asserts the same canonical names. L2HelpCommand lists all 9 non-help names. `grep -rn 'reload-remote-configs\|remote-configs-stats\|remote-reports-stats\|reload-remote-reports' feature-engine/src/` → zero hits. Embedded `[$ ...]` refs in command classes use only unchanged names (`startup-stats`, `strategies-stats`, `reload-remote-config`, `remote-config-stats`, `remote-report-stats`, `reload-remote-report`, `parallelism-stats`, `parse-binance-market-data`, `delete-parsed-features`). Zero file changes. `mvn -B -ntp -f feature-engine/pom.xml clean verify` → BUILD SUCCESS (Tests run: 491, Failures: 0, Errors: 0). Repo `git status` clean on `dev` (untracked `plan/` dirs untouched). |
| core-cmd-rename-impl | implementation | IMPLEMENTED | implementer subagent | REVIEWED-ACCEPTED (reviews/review-core-cmd-rename-impl-r1.md) | All 30 §3.1 dispositions applied: 3 new canonical primaries (`$ rebuild-config`, `$ modules-stats`, `$ load-network-secrets`) registered before their old spellings; 11 hidden aliases kept (`$ stats`, `dbg-stats`, `ntw-stats`, `vlt-stats`, `clnts-stats`, `clnt-stats`, `all-secrets-stats`, `edit-env`, `rebuild-conf`, `add-modules-stats`, `load-ntw-secrets`) — each `placeCommand` keeps the existing separate-instance pattern; `$ run-stats` and `$ src-stats` hard-removed. Total `placeCommand` calls = 31. `HelpCommand.java` lists canonical names only (8 status + 6 management). `EditEnvironmentVariableCommand.java:102` prompt now `[$ rebuild-config]`. `InterruptCommand(terminal)` wiring preserved; no other core class embeds a renamed name. Files: `core/setters/CommandSetter.java`, `core/terminal/available_commands/main/HelpCommand.java`, `core/terminal/available_commands/configurations_secrets_managment/EditEnvironmentVariableCommand.java`. Verify: `cd core && mvn -q compile` → exit 0. `git status` shows only the 3 source edits; no commits. |
| sdk-rename-impl | implementation | IMPLEMENTED | implementer subagent | REVIEWED-ACCEPTED (reviews/review-sdk-rename-impl-r1.md) | naming-spec §3.2 dispositions applied: `$ load-infrastructure-secrets` registered as canonical `placeCommand` with `$ load-infr-secrets` kept as hidden alias (old spelling); `$ infrastructure-stats` canonical + `$ infr-stats` hidden alias; `$ help`/`$ all-stats` `replaceCommand` first args unchanged. `L1HelpCommand` lists canonical names only (`[$ infrastructure-stats]`, `[$ load-infrastructure-secrets]`); `infr-stats`/`load-infr-secrets` dropped from help. No other src file embeds renamed names (`grep -rn 'infr'` clean); `LoadInfrastructureSecretsCommand` embeds no command names — untouched. Files: `infra-plane-integration-sdk/.../setters/L1CommandSetter.java`, `.../commands/main/L1HelpCommand.java`. Verify: `cd infra-plane-integration-sdk && mvn -q compile` → exit 0; `mvn -B clean verify` → BUILD SUCCESS (Tests run: 38, Failures: 0, Errors: 0). Repo `git status` shows only the 2 source edits on `dev`; no commits. |
| sdk-rename-docs | docs | IMPLEMENTED | implementer subagent | REVIEWED-ACCEPTED (reviews/review-sdk-rename-docs-r1.md) | All `docs/1.5.0/**` references to `$ infr-stats` / `$ load-infr-secrets` rewritten to canonical `$ infrastructure-stats` / `$ load-infrastructure-secrets` (alias spellings dropped entirely — no compat notes in docs). Files: `docs/1.5.0/components/{L1CommandSetter,L1DataLoadController,InfrastructureConfigurations}.md`, `docs/1.5.0/getting-started.md`, `docs/1.5.0/terminal/README.md`, `docs/1.5.0/usage/terminal.md`, 11× `docs/1.5.0/arguments/infrastructure/*.md`. `README.md` already canonical (no old-name hits). `CHANGELOG.md` gained an Unreleased bullet documenting canonical names with old spellings as hidden aliases; historical entries contain no renamed-name references. Verify: `grep -rn 'load-infr-secrets\|infr-stats' docs README.md CHANGELOG.md` → zero hits in docs/README.md (CHANGELOG compat note only). `plan/` untouched; no commits on `dev`. |
| core-cmd-rename-tests | tests | DONE | implementer subagent | REVIEWED-ACCEPTED (reviews/review-core-cmd-rename-tests-r1.md) | TerminalTest now asserts all 20 canonical names + new testHiddenAliasesResolveAndRemovedNamesDoNot (11 hidden aliases resolve, `run-stats`/`src-stats` null); TerminalCommandControllerTest label `$ edit-env` → `$ edit-env-var`. OutputTest/TerminalSessionCaptureControllerTest/FileLoggingIntegrationTest unaffected (`[$ secrets-stats]` still canonical, `$ help` cosmetic). Verify: `mvn test -Dtest='TerminalTest,TerminalCommandControllerTest,OutputTest,TerminalSessionCaptureControllerTest,FileLoggingIntegrationTest'` → 50 tests, 0 failures; `mvn -q test` → 293 tests, 0 failures/errors. |
| core-cmd-rename-docs | docs | VERIFIED | implementer subagent | REVIEWED-ACCEPTED (reviews/review-core-cmd-rename-docs-r1.md) | All `docs/1.5.0/**` + `CHANGELOG.md` command references rewritten to canonical names per naming-spec §3.1; all 11 hidden-alias spellings (`$ stats`, `dbg-stats`, `ntw-stats`, `vlt-stats`, `clnts-stats`, `clnt-stats`, `all-secrets-stats`, `edit-env`, `rebuild-conf`, `add-modules-stats`, `load-ntw-secrets`) dropped from docs entirely (no compat notes), removed names `$ run-stats`/`$ src-stats` eliminated. Renames applied: `rebuild-conf`→`rebuild-config`, `add-modules-stats`→`modules-stats`, `load-ntw-secrets`→`load-network-secrets`, `all-secrets-stats`→`secrets-stats`, `edit-env`→`edit-env-var`. Files: `docs/1.5.0/terminal/README.md` (full command table now canonical-only), `components/{CommandSetter,CoreRuntimeStatus,Environment,FileLogging,ModuleManager}.md`, `getting-started.md`, `arguments/README.md`, 10× `arguments/file-logging/*.md`, `arguments/main/APP_NAME.md`, 3× `arguments/network/*.md`, 9× `arguments/clients/*.md` (alias `/ $ clnt-stats` etc. dropped), `architecture/README.md`, `integration/README.md`, `usage/configuration.md`, `CHANGELOG.md`. `usage/terminal.md`, `docs/1.5.0/README.md`, root `README.md` needed no changes (already canonical). DEVIATION (acceptance-required, touches-list extension): `arguments/{clients,network,main}/*.md`, `components/CoreRuntimeStatus.md`, `integration/README.md` were outside the declared touches but contained hidden-alias spellings that the docs/-wide zero-hit acceptance requires removing. CHANGELOG: new `### Changed` bullet in `[1.5.1] - Unreleased` documents canonical names, hidden aliases, and the two removals; dated `[1.5.0]`/`[1.4.5]` Unreleased sections keep old names as records of what those lines introduced (each verified to describe a past line's additions, e.g. `$ run-stats` added in 1.4.5 line). Verify: boundary-aware `grep -rPn '\$ (rebuild-conf\|add-modules-stats\|load-ntw-secrets\|all-secrets-stats\|run-stats\|src-stats\|edit-env\|stats\|dbg-stats\|ntw-stats\|vlt-stats\|clnts-stats\|clnt-stats)(?![a-z-])' docs/ README.md` → zero hits (exit 1). NOTE for reviewer: the literal acceptance grep `grep -rn '\$ rebuild-conf\|...'` substring-matches canonical `$ rebuild-config`/`$ edit-env-var` (old names are prefixes of new ones); every hit it returns was manually verified to be a canonical name, zero true old-name hits. `plan/` untouched except this STATUS row; no commits on `dev`. |
| ctl-rename-tests | tests | VERIFIED | implementer subagent | REVIEWED-ACCEPTED (reviews/review-ctl-rename-tests-r1.md) | core-test-layer name assertions updated to post-rename surface (tests run against installed core/sdk artifacts — required `mvn install` of renamed core + infra-plane-integration-sdk 1.5.1-beta-01-SNAPSHOT first; installed jars were stale pre-rename). Files: `core-test-layer/src/test/java/io/github/dp3510/core_test/Command_SetterTest.java` (name array rebuilt to 20 canonical + 11 hidden aliases = all 31 registrations, added previously-missing `$ interrupt`/`$ edit-env-var`/`$ runtime-stats`, added assertNull checks for removed `$ run-stats`/`$ src-stats`), `core-test-layer/src/test/java/io/github/dp3510/core_test/L1CommandSetterTest.java` (canonical `$ load-infrastructure-secrets` + hidden `$ load-infr-secrets`/`$ infr-stats` registration asserts; help asserts canonical-only `[$ infrastructure-stats]`/`[$ load-infrastructure-secrets]` + assertFalse on hidden spellings). TerminalTest/TerminalProcessingTest/TerminalInputStreamTest/CoreStarterTest needed no changes (synthetic names or unchanged `$ help`/`$ start`/`$ stop`). Verify: `mvn -B -ntp -f core-test-layer/pom.xml clean verify` → all 189 tests pass (0 failures/errors) but BUILD FAILURE at OWASP dependency-check-maven 13.0.0 (`NvdApiException: Invalid API Key` — NVD API key required since plugin bump 9.0.9→13.0.0 in commit eaee36f; pre-existing env/repo issue unrelated to test changes). `mvn -B -ntp -f core-test-layer/pom.xml clean verify -Ddependency-check.skip=true` → BUILD SUCCESS (Tests run: 189, Failures: 0, Errors: 0). No commits on `dev`. |
| final-verify-all | tests | VERIFIED | implementer | REVIEWED-ACCEPTED (reviews/review-final-verify-all-r1.md) | Cross-repo verification sweep — all checks pass, zero file modifications. Evidence in verification log below. |

- core-cmd-rename-tests: REVIEWED-ACCEPTED — reviewer inspected `git diff` of both test files (only `TerminalTest.java` + `TerminalCommandControllerTest.java` changed; production edits in tree belong to the already-accepted impl step), counted all 20 canonical `assertNotNull` names against naming-spec §3.1 (6 main + 8 status + 6 management), verified the new `testHiddenAliasesResolveAndRemovedNamesDoNot` covers exactly the 11 spec aliases and `assertNull` on `run-stats`/`src-stats`, cross-checked every asserted name against `CommandSetter.java:24-75` (31 placeCommand calls), and independently ran `cd core && mvn -q test` → exit 0 with surefire aggregate 293 tests, 0 failures/errors/skipped. Verdict file: reviews/review-core-cmd-rename-tests-r1.md.

- app-mdc-verify: REVIEWED-ACCEPTED — reviewer independently re-ran `mvn -B -ntp -f market-data-collector/pom.xml clean verify` (BUILD SUCCESS, 3 tests, 0 failures) and re-grepped L2CommandSetter/L2HelpCommand/whole-repo: all 8 registered names canonical per naming-spec §3.4, zero file changes, `git status` clean. Verdict file: reviews/review-app-mdc-verify-r1.md.

- core-cmd-rename-impl: REVIEWED-ACCEPTED — reviewer independently ran `git diff`/`git status` (only the 3 source files modified, no tests/docs/commits), counted 31 `placeCommand` calls in CommandSetter.java, verified every §3.1 row (3 new canonical primaries present before their aliases, all 11 hidden aliases present, `run-stats`/`src-stats` absent), grepped HelpCommand for zero old-name keys (8 status + 6 management canonical), confirmed `EditEnvironmentVariableCommand.java:102` → `[$ rebuild-config]`, `InterruptCommand(terminal)` wiring intact, and re-ran `cd core && mvn -q compile` → exit 0. Verdict file: reviews/review-core-cmd-rename-impl-r1.md.

- sdk-rename-impl: REVIEWED-ACCEPTED — reviewer independently re-ran `mvn -B clean verify` in `infra-plane-integration-sdk/` (BUILD SUCCESS, Tests run: 38, Failures: 0) and `mvn -q compile` (exit 0); verified all §3.2 rows in `L1CommandSetter.java:44-57` (`$ help`/`$ all-stats` replaceCommand unchanged, canonical + hidden-alias `placeCommand` pairs), `L1HelpCommand.java` canonical-only, no other src/test files embed renamed names, `git status` shows only the 2 source edits on `dev`. Verdict file: reviews/review-sdk-rename-impl-r1.md.

- app-rmdc-verify: REVIEWED-ACCEPTED — reviewer independently re-ran `mvn -B -ntp -f runtime-market-data-collector/pom.xml clean verify` (BUILD SUCCESS, Tests run: 50, Failures: 0) and re-grepped L2CommandSetter.java:34-47 / L2HelpCommand.java:21-37: all 14 `$` names canonical per naming-spec §3.5, plural `remote-configs`/`remote-reports` zero hits, `InfrastructureController` untouched (git status clean on dev, zero file changes). Verdict file: reviews/app-rmdc-verify-r1.md.

- app-infra-plane-rename: REVIEWED-ACCEPTED — reviewer re-ran `mvn -q -B -ntp -f infra-plane/pom.xml compile` (exit 0) and re-grepped/inspected L1CommandSetter.java:26-58 + L1HelpCommand.java diff: all five `saved-*` → `list-*` canonical with same-instance hidden aliases, `saved-cofngis` zero hits in src/, `reload-*`/`purge-*` unchanged, `$ help` replace untouched, help shows `[$ list-*]` only; `git diff` limited to the 2 declared files, `plan/` untouched. Verdict file: reviews/review-app-infra-plane-rename-r1.md.

- app-qre-rename: REVIEWED-ACCEPTED — reviewer independently ran `git diff` on all 6 modified files, extracted all `[$ ...]` help keys (36 canonical) vs all `placeCommand` registrations (36 canonical + 8 hidden aliases + `$ help` replace) and confirmed exact consistency, verified every naming-spec §3.7 row (5 singular canonicals at L2CommandSetter.java:61-65, 5 plural/prefixed hidden aliases at :68-72, research-candidates/validate-candidate/inspect-positions still registered as aliases at :91,94,106 but absent from L2HelpCommand), grepped src/main+src/test for plural names (only alias lines + one dev-test comment naming a historical notes doc), confirmed embedded strings fixed at NextGenCommandSupport.java:388, RunRandomEntriesSimulationCommand.java:89,101, ReloadRemote{Configurations,Reports}Command.java:17, verified `simulation-to-validate/` untouched (untracked fixtures, not in diff), and re-ran `mvn -q clean compile` (exit 0) + `mvn -B -ntp -f quant-research-engine/pom.xml clean verify` (BUILD SUCCESS). Verdict file: reviews/review-app-qre-rename-r1.md.

- sdk-rename-docs: REVIEWED-ACCEPTED — reviewer independently ran `git status`/`git diff --stat` (18 files: CHANGELOG.md + 17 under docs/1.5.0/**; the 2 modified Java sources are residual uncommitted sdk-rename-impl work, not this step), re-ran `grep -rn 'load-infr-secrets\|infr-stats' docs/ README.md` → zero hits (exit 1), confirmed canonical `infrastructure-stats`/`load-infrastructure-secrets` present across all touched pages, verified CHANGELOG contains only the acceptable compat bullet (lines 32-34), spot-checked diffs of terminal/README.md, components/L1CommandSetter.md, arguments/infrastructure/IS_SERVER.md (alias spellings fully dropped, canonical-only), and confirmed `plan/` untouched with no commits. Verdict file: reviews/review-sdk-rename-docs-r1.md.
- app-qre-docs: REVIEWED-ACCEPTED (r2) — reviewer independently re-verified `10-operational-instructions.md` lines ~102/~122 now present canonical `$ edit-env-var`/`$ rebuild-config` with `(hidden alias …)` parentheticals for `$ edit-env`/`$ rebuild-conf` (r1 blocking finding resolved), re-ran the acceptance grep over `notes/ docs/ presets/ README.md CHANGELOG.md` (zero hits, exit 1), confirmed `edit-env`/`rebuild-conf` appear only inside hidden-alias parentheticals (no other core-name drift), and confirmed `git status`/`git diff` still limited to the 6 declared docs files plus residual accepted `app-qre-rename` .java edits (`plan/` untouched, no commits). Verdict file: reviews/review-app-qre-docs-r2.md. Prior r1 record below.
- app-qre-docs r1: CHANGES_REQUESTED — reviewer independently ran `git status`/`git diff` (docs diff limited to the 6 claimed files; 6 modified .java files are residual accepted app-qre-rename work; plan/ untouched, no commits), re-ran the acceptance grep over `notes/ docs/ presets/ README.md CHANGELOG.md` (zero hits for all 5 renamed plural/prefixed names), verified `(hidden alias)` marking in 01-commands.md and alias removal from the indicative list in 05-terminal-commands.md, and confirmed embedded error string `[$ reload-remote-config]` matches accepted code. BLOCKING finding: `notes/next-gen-qre/04-delivery/10-operational-instructions.md` lines ~102 and ~122 document core commands with reversed alias direction — presents hidden aliases `$ edit-env`/`$ rebuild-conf` as canonical when §3.1 canonicals are `$ edit-env-var`/`$ rebuild-config`. Ruled in-scope (§5 names this file an explicit current-operational-doc target). Fix required, then r2 review. Verdict file: reviews/review-app-qre-docs-r1.md.
- app-infra-plane-docs: REVIEWED-ACCEPTED — reviewer independently re-ran `grep -rn 'saved-services\|saved-configs\|saved-reports\|saved-tokens\|saved-entities' docs/ README.md CHANGELOG.md` (exit 1, zero hits) and `grep -rn 'saved-cofngis'` on same scope (zero hits); broader `grep -rniE 'saved-|list-|reload-|purge-|\[\$ '` over docs/README.md/CHANGELOG.md also zero hits — no command-name references at all in docs. `git status` on `dev` shows only the two files already accepted under app-infra-plane-rename (`L1CommandSetter.java`, `L1HelpCommand.java`); `plan/` untouched, no doc modifications. Repo-wide `saved-` hits confined to untracked historical `plan/core-alignment/**` (out of scope). Verdict file: reviews/review-app-infra-plane-docs-r1.md.

- final-verify-all: REVIEWED-ACCEPTED — reviewer independently re-ran `cd sdks/core/core && mvn -q test` (exit 0; surefire aggregate 293 tests, 0 failures/errors/skipped) and `cd apps/quant-research-engine/quant-research-engine && mvn -B -ntp clean verify` (BUILD SUCCESS); re-ran 3 grep sweeps (`run-stats`/`src-stats` → only TerminalTest assertNull lines; `saved-cofngis` → only `plan/**` historical docs; QRE old names → only hidden-alias placeCommand lines at L2CommandSetter.java:68-72 under `// hidden aliases` comment); re-ran `git status --porcelain` on all 3 verify-only repos (market-data-collector and runtime-market-data-collector empty; feature-engine only untracked plan dirs); confirmed all 8 touched repos on `dev` and residual modified files match accepted steps only. Verdict file: reviews/review-final-verify-all-r1.md.

- ctl-rename-tests: REVIEWED-ACCEPTED — reviewer inspected `git diff` of both test files (only `Command_SetterTest.java` + `L1CommandSetterTest.java` changed, uncommitted on `dev`), counted the 20 canonical `assertNotNull` names + 11 hidden-alias names + 2 `assertNull` removals against naming-spec §3.1 and verified each against `CommandSetter.java:24-75` (31 placeCommand calls); verified `L1CommandSetterTest` canonical+alias asserts and help `assertFalse` on hidden spellings against `infra-plane-integration-sdk/.../L1CommandSetter.java:44-57` and naming-spec §3.2. Independently ran `mvn -B -ntp -f core-test-layer/pom.xml clean verify -Ddependency-check.skip=true` → BUILD SUCCESS (Tests run: 189, Failures: 0, Errors: 0). OWASP ruling: `dependency-check-maven` 13.0.0 (bumped in pre-existing commit eaee36f) fails with `NvdApiException: Invalid API Key` — reproduced via `mvn verify -DskipTests` → BUILD FAILURE; NVD_API_KEY configured nowhere (pom, settings.xml, env). Environmental/pre-existing repo issue, NOT caused by this step and does not block acceptance; flagged as repo-health item for the user before final dev→main merge. Verdict file: reviews/review-ctl-rename-tests-r1.md.

- core-cmd-rename-docs: REVIEWED-ACCEPTED — reviewer independently ran `git status`/`git diff --stat` (42 files: docs-side changes confined to `docs/1.5.0/**` + `CHANGELOG.md`; the 5 modified `core/src/**` files are residual accepted impl/tests work, no commits on `dev`), re-ran word-boundary acceptance greps over `docs/ README.md` for all 13 old/removed names (zero hits, exit 1 — verified old names are prefixes of canonical ones so `$`-anchored patterns used), counted exactly 20 canonical command-table rows in `terminal/README.md` (6 main + 8 status + 6 management, no aliases), verified CHANGELOG `[1.5.1] - Unreleased` uses canonical-first text while `[1.5.0]`/`[1.4.5]` dated entries retain old names only as historical records of what those lines introduced, inspected every diff hunk in the deviation files (`arguments/{clients,network,main}`, `CoreRuntimeStatus.md`, `integration/README.md` — all pure renames/alias removals, justified by the docs/-wide zero-hit criterion), and confirmed `architecture/README.md`/`getting-started.md` show only canonical substitutions with user content preserved. Verdict file: reviews/review-core-cmd-rename-docs-r1.md.

## Verification evidence log — final-verify-all (2026-12-12)

Verification-only step; zero file modifications in any repo. All commands run from the
repo roots named in execution-plan §2.2/§4.

### 1. Per-repo builds

| Repo | Command | Result |
|---|---|---|
| sdks/core | `cd core && mvn -q test` (in `sdks/core/core`) | exit 0; surefire aggregate over `target/surefire-reports/TEST-*.xml`: **Tests run: 293, Failures: 0, Errors: 0, Skipped: 0** — matches expected ~293 green |
| sdks/infra-plane-integration-sdk | `cd infra-plane-integration-sdk && mvn -B clean verify` | **BUILD SUCCESS**; Tests run: 38, Failures: 0, Errors: 0, Skipped: 0 |
| sdks/core-test-layer | `mvn -B -ntp -f core-test-layer/pom.xml clean verify -Ddependency-check.skip=true` | **BUILD SUCCESS**; Tests run: 189, Failures: 0, Errors: 0, Skipped: 0 |
| apps/infra-plane | `mvn -q -B -ntp -f infra-plane/pom.xml compile` | exit 0 (quiet = BUILD SUCCESS; module has no tests) |
| apps/quant-research-engine | `cd quant-research-engine && mvn -B -ntp clean verify` | **BUILD SUCCESS** (374 sources compiled; "No tests to run" — module has no surefire tests) |
| apps/quant-research-engine dev tests | `java -cp "target/classes:$(cat /tmp/qre-cp.txt)" ...RunAllDevTests` | exit 0; **12 × `_DEV_TEST_OK`** lines (NEXT_GEN_FOUNDATION … NEXT_GEN_COMMAND_OUTPUT) |
| apps/quant-research-engine dev tests | `...RunPrototypeDevTests` | exit 0; **6 × `_DEV_TEST_OK`** lines |

Pre-existing env issue (recorded, NOT a step failure): plain
`mvn -B -ntp -f core-test-layer/pom.xml clean verify` fails at OWASP
`dependency-check-maven` 13.0.0 with `NvdApiException: Invalid API Key` (NVD API key
required since plugin bump 9.0.9→13.0.0 in commit eaee36f; already ruled
pre-existing/environmental in review-ctl-rename-tests-r1.md). The
`-Ddependency-check.skip=true` variant is green as shown above. Flagged as repo-health
item before the dev→main merge.

### 2. Ecosystem grep sweep (stale canonical violations)

Scope: current `*.java`/`*.md` in each touched repo; excluded `plan/**`, dated
`CHANGELOG.md`/historical notes entries, and intentional hidden-alias `placeCommand`
lines (each hit reviewed manually).

- **sdks/core** — removed names `$ run-stats`/`$ src-stats`: only hits are
  `TerminalTest.java:89-90` `assertNull` checks (correct — asserts removal).
  Renamed old names (`all-secrets-stats`, `edit-env`, `rebuild-conf`,
  `add-modules-stats`, `load-ntw-secrets`, `dbg-stats`, `ntw-stats`, `vlt-stats`,
  `clnts-stats`, `clnt-stats`, `stats`): only hits are hidden-alias `placeCommand`
  lines in `CommandSetter.java:45-74` (each marked `// hidden alias`), alias asserts in
  `TerminalTest.java:77-86`, and the `[1.5.1] - Unreleased` CHANGELOG compat note
  (lines 26-32). Dated CHANGELOG entries (lines 70/79/85/121/159) retain old names as
  historical records per the accepted core-cmd-rename-docs ruling. `docs/1.5.0/**` +
  `README.md`: zero old-name hits (only canonical `edit-env-var`/`rebuild-config`
  matches). **PASS**
- **sdks/infra-plane-integration-sdk** — `infr-stats`/`load-infr-secrets`: only hits are
  hidden-alias `placeCommand` lines `L1CommandSetter.java:51,57` and the CHANGELOG
  compat note (line 33). `L1HelpCommand` canonical-only. **PASS**
- **apps/infra-plane** — `saved-services`/`saved-configs`/`saved-reports`/
  `saved-tokens`/`saved-entities`: only hits are hidden-alias `placeCommand` lines
  sharing the same command instance as canonical `list-*` at
  `L1CommandSetter.java:29-46`. `saved-cofngis`: **zero hits** repo-wide outside
  `plan/`. **PASS**
- **apps/quant-research-engine** — `reload-remote-configs`, `remote-configs-stats`,
  `reload-remote-reports`, `remote-reports-stats`, `qre-modules-stats`: only hits are
  the 5 hidden-alias `placeCommand` lines under the `// hidden aliases of the
  infrastructure commands` comment at `L2CommandSetter.java:68-72`. `research-candidates`,
  `validate-candidate`, `inspect-positions`: only alias registrations at
  `L2CommandSetter.java:91,94,106`. Zero hits in `notes/`, `docs/`, `presets/`,
  `README.md`, `CHANGELOG.md`. **PASS**
- **Verify-only repos** — `market-data-collector`, `runtime-market-data-collector`,
  `feature-engine`: grep for all renamed/removed old names → **zero hits** outside
  `plan/`. **PASS**

### 3. Verify-only repos zero-diff re-confirmation

`git status --porcelain` (all on branch `dev`):

- `apps/market-data-collector`: **empty** — zero modifications.
- `apps/runtime-market-data-collector`: **empty** — zero modifications.
- `apps/feature-engine`: only untracked `plan/core-sdk-150-transfer/` and
  `plan/warmup-report-ranged-delete/` directories (pre-existing plan artifacts, not
  source changes). Zero source/doc modifications.

Changed-repo `git status` (expected residual work, all REVIEWED-ACCEPTED, uncommitted
on `dev`, no commits made by this step): sdks/core (3 src + tests + docs/1.5.0 +
CHANGELOG), sdks/infra-plane-integration-sdk (2 src + docs/1.5.0 + CHANGELOG),
sdks/core-test-layer (2 test files), apps/infra-plane (2 src files + untracked
`plan/`), apps/quant-research-engine (5 src + 6 docs + untracked
`simulation-to-validate/`).

### 4. Alias sanity spot-checks

- core `CommandSetter.java`: `$ rebuild-config` (:69) + hidden `$ rebuild-conf` (:70)
  both registered; 31 `placeCommand` calls total; `EditEnvironmentVariableCommand.java:102`
  prints `Use [$ rebuild-config]`.
- sdk `L1CommandSetter.java`: `$ infrastructure-stats` (:49) + `$ infr-stats` (:51);
  `$ load-infrastructure-secrets` (:55) + `$ load-infr-secrets` (:57);
  `replaceCommand("$ help")`/`("$ all-stats")` unchanged (:44,:48).
- infra-plane `L1CommandSetter.java`: each `list-*` canonical immediately followed by
  its `saved-*` hidden alias on the same instance (:29-46); `$ help` replaceCommand
  unchanged (:26).
- QRE `L2CommandSetter.java`: 5 singular canonicals (:61-65) + 5 plural hidden aliases
  (:68-72) + demoted aliases (:91,94,106); `$ help` replaceCommand unchanged (:59).

### Verdict

All §4 checks pass. `final-verify-all` → **VERIFIED**. No escalations. Publication
(commit/push/merge per repo) remains a separate user-approved stage per §2.4.

## Publication (2026-12-12)

- All 14 steps REVIEWED-ACCEPTED; final-verify-all sweep green (core 293 tests, sdk 38, ctl 189, QRE verify+dev-tests OK; verify-only repos zero-diff).
- Commits on `dev` per repo, pushed, `main` fast-forwarded and pushed:
  - core: `d934379` impl, `346c361` tests, `15d98b3` docs
  - infra-plane-integration-sdk: `1016b08` impl, `2511098` docs
  - core-test-layer: `89ae8ea` tests
  - infra-plane: `437a6d9` impl
  - quant-research-engine: `fd5c9aa` impl, `ad8b1d7` docs
- STATE → COMPLETED.
- KNOWN ISSUE (pre-existing, out of scope): core-test-layer `mvn clean verify` fails at OWASP dependency-check-maven 13.0.0 — requires NVD API key (plugin bumped in eaee36f). Tests pass with `-Ddependency-check.skip=true`. Flagged for user.
