# Critic verdict — ecosystem correctness

- Lens: ECOSYSTEM CORRECTNESS
- Plan reviewed: PLAN.md + sections/{progress-format,commands-and-output,ecosystem-and-publication}.md + research/00-index.md (last-updated 2026-12-15, STATUS IN_REVIEW)
- Verdict: **CHANGES**

Verified every rename table against actual `placeCommand`/`replaceCommand` call sites, help-command files, test files, pom layouts, and the pinned legacy core semantics. Coverage of registered command strings is otherwise complete and the `modules-stats` collision analysis is correct; the findings below are correctness gaps that must be fixed before approval.

## Findings (by severity)

### 1. BLOCKING — binance-data-collector `all-status` → `all-stats` rename is a silent no-op risk (and leaves the old name registered)

Plan location: `sections/ecosystem-and-publication.md` §"apps/binance-data-collector" table (`all-status` → `all-stats`).

Evidence:
- `binance-data-collector/.../AdditionalCommands_Setter.java:14` registers `Terminal.replaceCommand("all-status", new UpdatedAllStatus_Command())` — a **replace**, i.e. it overrides a command that the pinned legacy core `own-frameworks:core:1.0-SNAPSHOT` (pom.xml:35-36) must already register.
- Legacy `Terminal.replaceCommand` semantics (`core/terminal/Terminal.java`, confirmed in `plan/oss-readiness-core/step-evidence/impl-04/before/.../Terminal.java:103-109`) is `COMMAND_PER_CLASS_MAP.replace(...)` — **a no-op when the key does not exist**. `placeCommand` is `putIfAbsent` (same file :95-101).
- Consequence: renaming the string to `replaceCommand("all-stats", ...)` only works if legacy core 1.0 already registers `all-stats` (unknown — the `own-frameworks:core:1.0-SNAPSHOT` jar is not in the local `.m2`, only `hyperliquid-java-sdk`, `hyperliquid-order-execution`, `quant-sdk` are). If it does not, the command silently disappears. If the line is instead deleted, legacy core's own `all-status` stays registered and the "no old names" goal fails for this repo.

Required correction: the plan must specify the mechanism, not just the string. Likely correct shape: `Terminal.placeCommand("all-stats", new UpdatedAllStatus_Command())` + `Terminal.removeCommand("all-status")` (legacy `Terminal.removeCommand` exists, same evidence file :111-117), after the implementer confirms which names the pinned core registers. Also note `UpdatedHelpCommand.java` embeds `[$ remote-config-status]` / `[$ load-remote-config]` rows that must be renamed (plan's "help text" note covers this, keep it explicit).

### 2. MAJOR — verification/build command is wrong for every repo: no repo-root `pom.xml` exists

Plan location: PLAN.md §12 and `sections/ecosystem-and-publication.md` §"Per-repo build/verify commands" — `mvn -B -ntp -f <repo>/pom.xml clean verify`.

Evidence: `ls <repo>/pom.xml` fails for all seven repos. Every repo keeps the buildable module one level down:

- sdks/infra-plane-integration-sdk → `infra-plane-integration-sdk/pom.xml`
- apps/infra-plane → `infra-plane/pom.xml`
- apps/market-data-collector → `market-data-collector/pom.xml`
- apps/feature-engine → `feature-engine/pom.xml`
- apps/quant-research-engine → `quant-research-engine/pom.xml` (AGENTS.md confirms: "the repo root has no pom")
- apps/runtime-market-data-collector → `runtime-market-data-collector/pom.xml`
- apps/binance-data-collector → `binance-data-collector/pom.xml`

The plan's hedge ("implementer must check pom.xml location") resolves correctly but leaves the canonical command in PLAN.md §12 wrong as written. Required correction: state the exact per-repo pom path in the verification plan (they are now all confirmed — no "VERIFY" needed).

### 3. MAJOR — feature-engine `TerminalRuntimeTest` references every renamed command and will fail `clean verify`

Plan location: E4 step / per-repo sections (no mention of consumer test updates).

Evidence: `feature-engine/.../src/test/java/io/github/dp3510/feature_engine/TerminalRuntimeTest.java:93-124` asserts `fetchCommand("$ strategies-stats")`, `"$ performance-stats"`, `"$ parallelism-stats"`, `"$ modules-stats"`, `"$ feature-engine-modules-stats"`, `"$ parse-binance-market-data"`, `"$ reload-remote-config"`, `"$ reload-remote-report"`, `"$ remote-config-stats"`, `"$ remote-report-stats"`, `"$ startup-stats"` and uses `placeCommand("$ strategies-stats", ...)`/`replaceCommand("$ help", ...)` at :115-116. All of these names are renamed/removed by the plan. No other consumer repo has command-name-dependent tests (grepped all six repos' test trees — only FE matched). Required correction: add "update `TerminalRuntimeTest` command-name assertions" to the feature-engine step inputs/outputs.

### 4. MAJOR — RMDC `rtm-status`/`col-status` keep `-status`, violating the plan's own naming rule and preserving a near-collision with core `rtm-stats`

Plan location: `sections/ecosystem-and-publication.md` §"apps/runtime-market-data-collector" table + `sections/commands-and-output.md` naming rule ("Status/report commands keep the `-stats` suffix (never `-status`)").

Evidence:
- Actual RMDC registrations (`L2CommandSetter.java:34-46`): `$ runtime-status`, `$ collection-status` — live status commands, distinct from stats reports.
- Plan renames them to `$ rtm-status` / `$ col-status`, retaining `-status` — contradicting the normative "never `-status`" rule (binance-data-collector in the same plan DOES unify `all-status`→`all-stats`, so the rule is applied inconsistently).
- Worse: core renames `$ runtime-stats` → `$ rtm-stats` in the same terminal. RMDC's `$ rtm-status` vs core's `$ rtm-stats` differ by one suffix — the exact "runtime-stats vs runtime-status near-collision" hazard the research index (:21) flagged, reproduced post-rename. They cannot share a name (`placeCommand` putIfAbsent would silently drop RMDC's), so they must be clearly distinct.

Required correction: pick names that are both rule-compliant and unambiguous — e.g. `$ rtm-state`/`$ col-state` or `$ rtm-info`/`$ col-info` (or formally amend the naming rule to allow `-status` for live-state commands and document the deliberate `rtm-status` vs `rtm-stats` distinction). Planner decision needed; current table is internally inconsistent.

### 5. MODERATE — help-command files embedding renamed command names are not listed as touched files for SDK, infra-plane, feature-engine, RMDC

Plan location: `sections/ecosystem-and-publication.md` per-repo sections (only QRE gets "update every L2HelpCommand description text and every help table row"; MDC gets a modules-stats-specific note).

Evidence — every repo's help file keys its text by the old command strings:
- SDK `commands/main/L1HelpCommand.java:23-27` — `[$ all-stats]`, `[$ infrastructure-stats]`, `[$ load-infrastructure-secrets]`.
- infra-plane `command/main/L1HelpCommand.java:23-41` — 15 rows (`list-*`, `reload-*`, `purge-*`).
- MDC `commands/main/L2HelpCommand.java:22-34` — 9 rows (note: it does NOT list `$ modules-stats`, so the plan's "Update L2HelpCommand text accordingly" for the modules-stats removal is slightly off — the real help edit is `mdc-modules-stats`→`mdc-mod-stats`).
- FE `commands/main/L2HelpCommand.java:28-45` — 10 rows incl. `[$ modules-stats]`, `[$ performance-stats]`, `[$ startup-stats]`.
- RMDC `commands/main/L2HelpCommand.java:21-37` — 13 rows (verified it `implements LxCommandInt` + `System.out.print` at :55 — the plan's normalization note to `LxNonInteractiveCommandInt` + `LogOutput.printCommandOutput` is correct; both APIs exist in core).
- QRE `commands/main/L2HelpCommand.java` — 103 lines, 38 `$ `-rows (plan covers this).

The commit-split section's generic "(+help text)" partially implies it, but the per-repo rename tables should name the help file explicitly per repo so the implementer doesn't treat help as optional. Required correction: add the help-command file path to each repo's section.

### 6. MODERATE — QRE operator documentation references renamed commands; plan is silent on scope

Plan location: QRE section + verification strategy ("grep each repo for removed command names → zero hits outside docs/history").

Evidence: `apps/quant-research-engine/AGENTS.md` references `$ run-ideal-search`, `$ graceful-stop`, `$ resume-processing`; `notes/next-gen-qre/04-delivery/10-operational-instructions.md` is the operator runbook cited by AGENTS.md and references command names; `notes/docs/05-usage/01-commands.md` is a command reference doc; plus `notes/next-gen-qre/03-upper-layers/05-terminal-commands.md` and others (16+ files matched). Whether `notes/` counts as "docs/history" under the verification grep is undefined — if it does, the runbook and AGENTS.md become wrong after rename; if it doesn't, the grep produces dozens of hits and the verification criterion is unverifiable as stated. Required correction: explicitly decide — either include updating `AGENTS.md` + `notes/docs/05-usage/01-commands.md` + the operational runbook in E6, or declare notes/plan history out of scope and narrow the grep to `src/` + top-level docs.

### 7. MINOR — core rename table omits existing hidden-alias registration lines that become dead duplicates

Plan location: `sections/commands-and-output.md` §"Core command rename table".

Evidence: `core/.../setters/CommandSetter.java` already registers hidden aliases that ARE the target names: `$ dbg-stats` (:47), `$ ntw-stats` (:51), `$ vlt-stats` (:55), `$ clnts-stats`/`$ clnt-stats` (:59-60), `$ prf-stats` (:68), plus `$ load-ntw-secrets` (:80), `$ rebuild-conf` (:76), `$ edit-env` (:73) — the last three ARE listed as removed aliases, but the first six are not. After renaming e.g. `$ debugging-stats`→`$ dbg-stats`, the file would contain two `placeCommand("$ dbg-stats", ...)` lines (putIfAbsent makes the second dead). Harmless but violates "zero aliases" cleanliness and confuses the mechanical implementer. Required correction: enumerate every registration line to delete, including alias lines whose name equals the new canonical name.

### 8. MINOR — verb-prefix dictionary is incomplete vs. names the plan itself introduces

Plan location: `sections/commands-and-output.md` naming rule + rename tables.

Evidence: the dictionary lists `ld-/rl-/rb-/rm-/ls-/pg-/del-/val-/ana-/insp-/cmp-/ver-/rn-/rec-/cln-/flsh-/app-` but the tables introduce `prs-bn-md` (parse — no `prs-`/`parse` verb defined), `f-catch-up` (force — `f-` undefined; `flsh-` exists), `g-stop` (graceful), `res-proc` (resume — `res-` undefined), `rtm-*`/`col-*`/`ws-*`/`sim-*` noun prefixes (acceptable as domain abbrevs like `dbg`/`vlt`, but unstated). Required correction: extend the dictionary with `prs-`/`f-`/`g-`/`res-` (or adjust names, e.g. `val-`-style alternatives) so the rule is actually normative.

## Verified correct (no change needed)

- **Coverage**: every `placeCommand`/`replaceCommand` string in all six modern repos is accounted for — SDK 4 place + 2 replace (help/all-stats unchanged, correctly omitted), infra-plane 17 place, MDC 10, FE 12 place + 1 replace, RMDC 14, QRE ~40. No registered command missed; no new name collides with a same-repo name or an unintentional core name.
- **modules-stats semantics**: `Terminal.placeCommand` = `putIfAbsent`, `replaceCommand` = `Map.replace` (Terminal.java:106-120) — confirmed. MDC's `$ modules-stats` is a dead putIfAbsent vs core → removal correct. QRE's loses the same way → new unique `$ qre-mod-stats` registered normally is correct (and necessary: post-rename core no longer owns `$ modules-stats`, so leaving it would have silently started winning). FE's `replaceCommand("$ modules-stats")` genuinely overrides core today → `$ mod-stats` via replaceCommand preserves semantics given L2-after-core ordering. All correct.
- **binance-data-collector assessment**: legacy `Command_Int`, no `$` prefix, `Terminal.replaceCommand("help")`/`("all-status")` + two `placeCommand` — plan's "legacy strings only, do not port" scope is right (modulo finding 1).
- **Out-of-scope repos**: runtime-feature-engine, network-controller, runtime-decision-engine, order-execution-clients-messenger-tlg, console-controller, runtime-exchanges-order-messenger have zero command registrations; hyperliquid-order-execution has only unregistered `AllMidsCommand`. core-test-layer tests use generic names (`$ start`, `$ help`, custom `$ count-cmd`) unaffected by renames.
- **Lengths**: all proposed names ≤ 15 chars, well under 24.
- **docker-images**: edits sufficient — `java-21/README.md:81-86` describes the run folder without naming it (plan adds `current-run` explicitly); `java-21/core-env/debugging.env:25-27` comment references "the run directory"; no `<run>` literal exists anywhere in docker-images. Core mirror `docker/java-21/core-env/debugging.env.example:25-27` and `expl/environment/file-logging.env.example:45-52` confirmed to contain the `<run>`/`<run>-N` + Windows-reserved-chars text the plan rewrites.
- **`<run>` → `current-run` mechanics**: `FileLoggingController.java:21` `RUN_FOLDER_NAME = "<run>"` plus collision-prefix logic at :183-186 (`RUN_FOLDER_NAME + "-"`) — consistent with plan's `current-run-N` probing note.

## Open questions / unverified assumptions

- Which command names the pinned `own-frameworks:core:1.0-SNAPSHOT` registers (needed to resolve finding 1) — jar not present in local `.m2`; implementer must resolve the dependency or inspect the legacy core source before choosing place/replace/remove calls.
- Whether `notes/` in QRE counts as updatable docs or frozen history (finding 6).

## Recommendation

Return to planner for revision addressing findings 1-6 (finding 1 requires a mechanism decision, 4 requires a naming decision); findings 7-8 are mechanical table/dictionary fixes. Another critique round is required after planner revision.
