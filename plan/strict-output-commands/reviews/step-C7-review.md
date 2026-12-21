# Review — STEP C7 (command renames + strict help tables)

- Step: C7 (impl stage), review round 1
- Date: 2026-12-15
- Reviewer: independent reviewer subagent (did not write this code)
- Verdict: **APPROVED**

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/setters/CommandSetter.java` (full rewrite; diff vs HEAD inspected line-by-line)
- `core/src/main/java/io/github/dp3510/core/terminal/available_commands/main/HelpCommand.java` (rewritten to `Output.formatTable` rows; diff inspected)
- `core/src/main/java/io/github/dp3510/core/terminal/available_commands/configurations_secrets_managment/EditEnvironmentVariableCommand.java` (diff: hint `[$ rebuild-config]`→`[$ rb-config]`, auto-invokes `EnvironmentInspectorTool.printVariableDetail`)
- `core/src/test/java/io/github/dp3510/core/terminal/TerminalTest.java` (canonical positive assertions + `testRemovedCommandNamesDoNotResolve`)
- ~13 updated per-command test files (spot-read TerminalTest fully; grepped all test sources for old names)
- `core/src/main/java/io/github/dp3510/core/terminal/available_commands/status/AllSecretsStatusCommand.java` (single secrets-status class; no per-name differentiation possible)
- SDK read-only check: `infra-plane-integration-sdk/.../L1HelpCommand.java:33` consumes `helpCommand.fetchCommandText()` and appends its own section — contract preserved.
- Spec: `plan/strict-output-commands/sections/commands-and-output.md` rename table + naming rule.

## Verification run (own evidence)

1. `mvn -B -ntp -f core/pom.xml test -Dtest='TerminalTest,AllSecretsStatusCommandTest,ClientsStatusCommandTest,EditEnvironmentVariableCommandTest,GcCommandTest,EnvListCommandTest,LogsAuditCommandTest'` → **BUILD SUCCESS, 35 tests, 0 failures**.
2. `mvn -B -ntp -f core/pom.xml test -Dtest='OutputTest,EnvironmentTest,EnvVarInspectCommandTest,RebuildToolsCommandTest,LoadNetworkSecretsCommandTest,RemoveSecretsCommandTest,BuildConfigurationsModulesCommandTest,AllStatusCommandTest,MainStatusCommandTest,RuntimeStatusCommandTest,DebuggingStatusCommandTest,NetworkStatusCommandTest,VaultStatusCommandTest,PerfStatsCommandTest,AdditionalModulesStatsCommandTest'` → **BUILD SUCCESS, 72 tests, 0 failures**.
3. `mvn -B -ntp -f core/pom.xml clean verify` → **BUILD SUCCESS, Tests run: 583, Failures: 0, Errors: 0, Skipped: 0** — implementer's 583-green claim reproduced exactly by the reviewer.

## Findings per review question

1. **Canonical set — PASS.** CommandSetter registers exactly 26 commands, matching the spec rename table row-for-row: `help, clear, gc, start, stop, interrupt, terminate` unchanged; `gc-collect` alias removed; `stats` alias removed; `runtime-stats`→`rtm-stats`; `debugging/network/vault/perf-stats` long lines deleted, short alias lines kept; `clients-stats`+`clnts-stats`+`clnt-stats`→single `cli-stats`; `secrets-stats`+`all-secrets-stats`→`sec-stats`+`allsec-stats`; `modules-stats`+`add-modules-stats`→single `mod-stats`; `edit-env-var`+`edit-env`→single `env-edit`; `rebuild-tools`→`rb-tools`; `rebuild-config`+`rebuild-conf`→single `rb-config`; `load-network-secrets`+`load-ntw-secrets`→single `ld-ntw-sec`; `remove-secrets`→`rm-sec`; NEW `env`, `env-var`, `log-audit`. No `placeCommand`/`replaceCommand` calls exist outside CommandSetter in `core/src/main` (grep-verified), so no stray registrations.
2. **`sec-stats` + `allsec-stats` → same class — INTENDED, not accidental.** Spec table explicitly maps `$ secrets-stats` AND its alias `$ all-secrets-stats` to the pair `$ sec-stats` + `$ allsec-stats`; both old names already pointed to `AllSecretsStatusCommand` (the only secrets-status class in core). The implementer preserved the spec'd pair rather than inventing a second class. Reasonable.
3. **HelpCommand — PASS.** One `Output.formatTable("<Group>", ["Command","Description"], rows)` per group (Main / Status / Configurations & secrets management), `=== CORE commands ===` header retained, all 26 registered commands listed including `env`, `env-var`, `env-edit`, `log-audit`; longest description is 55 chars (≤60); `fetchCommandText()` still returns plain `String` and L1HelpCommand (SDK, line 33) appends via `Output.formatSection` unchanged — contract preserved for L1/L2.
4. **Old-name residue — PASS.** Grep of `core/src` for every removed name finds only: (a) `assertNull(terminal.fetchCommand("$ <old>"))` negative assertions in TerminalTest and 8 per-command test files — intentional removal proofs; (b) `[perf-stats]` log-tag prefixes in `PerformanceMonitor` session entries and their test fixtures — a log line tag, not a command name, out of C7 scope; (c) `EditEnvironmentVariableCommand` hint now correctly says `[$ rb-config]`; `TerminalCommandController` hint `[$ interrupt]` already canonical.
5. **Style conformance — PASS.** CommandSetter keeps grouped `// main` / `// status` / `// configurations & secrets management` comments and `setXxxCommands` split; HelpCommand uses try/catch constructor, `ProcessingResult.error(LogStatus.EXCEPTION, ...)` on failure, `for`-free row building via a small static `helpRow` helper, import-section comment headers, 4-space/LF/same-line braces. `mod-stats` moved from the management group into the status group — consistent with it being a stats command and with the spec's status-table intent.
6. **Tests — PASS.** TerminalTest asserts all 26 canonical names non-null and all 21 removed names null (`testRemovedCommandNamesDoNotResolve`), satisfying the spec acceptance "test asserts command map contents". Per-command tests updated to canonical names with alias lines converted to `assertNull`. Full verify green (583/0) reproduced by reviewer.

## Non-blocking observations

- HelpCommand lists `sec-stats` ("outputs secrets status.") and `allsec-stats` ("outputs all loaded secrets.") with different descriptions although both resolve to the same `AllSecretsStatusCommand` producing identical output. Pre-existing spec ambiguity (the old pair was also one class); consider aligning descriptions or documenting in C8 docs.
- No `HelpCommandTest` exists; help-table rendering is covered only indirectly via `OutputTest`/`formatTable` tests. Acceptable — formatTable itself is tested — but a snapshot-style assertion would harden the contract.
- `[perf-stats]` remains as a PerformanceMonitor session-log tag (not a `$` command). If the ecosystem naming rule is meant to cover log tags too, that's a separate decision; flagging for C8/orchestrator awareness.
- HelpCommand has no `// VARIABLES`-style member-section comments; the pre-rewrite file also lacked them, so this is consistent with the file's prior state, not a regression.

## Verdict rationale

Every spec rename-table row is implemented exactly, zero old names resolve (asserted by tests), no aliases remain, help output uses strict tables with all commands and ≤60-char descriptions, the `fetchCommandText` L1/L2 append contract is intact, style conforms, and the reviewer independently reproduced the full `clean verify` green run (583 tests). No blocking findings.

## Follow-up

No second review pass required for C7. Non-blocking observations may be folded into C8 docs or left as documented.
