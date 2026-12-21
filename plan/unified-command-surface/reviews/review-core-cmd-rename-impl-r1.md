# REVIEW — core-cmd-rename-impl (round 1)

- Step: `core-cmd-rename-impl` (implementation)
- Stage/repo: core — `/home/main/Projects/Repositories/own/sdks/core`, branch `dev`
- Date: 2026-12-12
- Verdict: **APPROVED**

## Evidence inspected (produced by reviewer)

1. `git diff` of the three touched files — `git status` confirms ONLY these are modified:
   - `core/src/main/java/io/github/dp3510/core/setters/CommandSetter.java`
   - `core/src/main/java/io/github/dp3510/core/terminal/available_commands/main/HelpCommand.java`
   - `core/src/main/java/io/github/dp3510/core/terminal/available_commands/configurations_secrets_managment/EditEnvironmentVariableCommand.java`
   No test or doc files touched. No commits made.
2. Full read of `CommandSetter.java` (77 lines) — counted `placeCommand` calls: 6 main + 15 status + 10 management = **31**, matching spec §3.1 result line.
3. Full read of `HelpCommand.java` — `LinkedHashMap` keys checked against every old/hidden/removed name.
4. `grep -rn` over `core/src/main/java` for all renamed/removed/alias spellings outside `CommandSetter.java` — only hits are the canonical `[$ rebuild-config]` in `EditEnvironmentVariableCommand.java:102` and canonical help keys; `TerminalCommandController.java:101` references only unchanged `$ interrupt`.
5. `cd core && mvn -q compile` → **exit 0** (BUILD SUCCESS, quiet).

## §3.1 disposition verification (row-by-row)

| §3.1 row | Required | Actual | OK |
|---|---|---|---|
| `$ help/clear/start/stop/interrupt/terminate` | unchanged | lines 24–29, all present; `new InterruptCommand(terminal)` wiring preserved at :28 | ✓ |
| `$ all-stats`, `$ main-stats` | unchanged canonical | :34, :37 | ✓ |
| `$ stats` | hidden alias of main-stats | :38 `placeCommand` present | ✓ |
| `$ runtime-stats` | unchanged | :41 | ✓ |
| `$ run-stats` | REMOVED | absent from file | ✓ |
| `$ debugging-stats` + `$ dbg-stats` hidden | canonical + alias | :44, :45 | ✓ |
| `$ network-stats` + `$ ntw-stats` | canonical + alias | :48, :49 | ✓ |
| `$ vault-stats` + `$ vlt-stats` | canonical + alias | :52, :53 | ✓ |
| `$ clients-stats` + `$ clnts-stats` + `$ clnt-stats` | canonical + 2 aliases | :56–58 | ✓ |
| `$ all-secrets-stats` | hidden alias of `secrets-stats` | :61 canonical `secrets-stats`, :62 alias `all-secrets-stats` | ✓ |
| `$ secrets-stats` | unchanged→canonical | :61 | ✓ |
| `$ src-stats` | REMOVED | absent | ✓ |
| `$ edit-env` | hidden alias of `edit-env-var` | :66 canonical, :67 alias | ✓ |
| `$ rebuild-conf` | hidden alias of `rebuild-config` | :69 canonical `rebuild-config`, :70 alias `rebuild-conf` | ✓ |
| `$ add-modules-stats` | hidden alias of `modules-stats` | :71 canonical `modules-stats`, :72 alias | ✓ |
| `$ load-ntw-secrets` | hidden alias of `load-network-secrets` | :73 canonical, :74 alias | ✓ |
| `$ rebuild-tools`, `$ remove-secrets` | unchanged | :68, :75 | ✓ |

Alias ordering: canonical `placeCommand` precedes its hidden alias in every pair — consistent with §4.1.

## HelpCommand verification

- Status group: 8 keys — `all-stats, main-stats, runtime-stats, debugging-stats, network-stats, vault-stats, clients-stats, secrets-stats` — all canonical, all hidden/removed names absent (incl. bare `[$ stats]`).
- Management group: 6 keys — `edit-env-var, rebuild-tools, rebuild-config, modules-stats, load-network-secrets, remove-secrets` — all canonical; `edit-env`, `rebuild-conf`, `add-modules-stats`, `load-ntw-secrets` absent.

## Acceptance criteria

- All 30 §3.1 dispositions implemented; 31 total `placeCommand` calls. ✓
- `HelpCommand.java` contains no `[$ <old-name>]` key; all canonical names present. ✓
- `EditEnvironmentVariableCommand.java:102` prompt reads `Use [$ rebuild-config]`. ✓
- `InterruptCommand(terminal)` wiring preserved. ✓
- `mvn -q compile` passes. ✓
- Scope: only the 3 files in `touches`; no scope creep, no test/doc edits (those belong to `core-cmd-rename-tests` / `core-cmd-rename-docs`).

## Findings

None blocking.

## Non-blocking observations

- §4.1 permits `sameInstanceOrNewInstance` for aliases; the implementation keeps the pre-existing separate-`new`-instance pattern (e.g. `new MainStatusCommand()` twice). Compliant — instances are stateless command objects.
- `// hidden alias` inline comments added on alias lines are new but harmless and self-documenting; consistent enough with surrounding style.

## Follow-up

No further review pass required for this step. Downstream `core-cmd-rename-tests` should assert the 31 registrations / canonical help map.
