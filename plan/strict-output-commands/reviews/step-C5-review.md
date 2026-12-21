# Review — step C5 (env / env-var / env-edit commands)

- Step: C5 — env/env-var/env-edit commands (`$ env`, `$ env-var`, `$ env-edit`, shared `EnvironmentInspectorTool`)
- Stage: EXECUTE / impl review, round 1
- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected

Files read in full:

- `core/src/main/java/io/github/dp3510/core/terminal/available_commands/configurations_secrets_managment/EnvListCommand.java` (new)
- `core/src/main/java/io/github/dp3510/core/terminal/available_commands/configurations_secrets_managment/EnvVarInspectCommand.java` (new)
- `core/src/main/java/io/github/dp3510/core/terminal/tools/EnvironmentInspectorTool.java` (new)
- `core/src/main/java/io/github/dp3510/core/terminal/available_commands/configurations_secrets_managment/EditEnvironmentVariableCommand.java` (diff + full read)
- `core/src/main/java/io/github/dp3510/core/tools/Output.java` (diff; verified `isSensitiveName` now `public`, `formatTable`/`printTable` 3-arg overloads delegate with `redactSensitiveCells=true`)
- `core/src/main/java/io/github/dp3510/core/setters/CommandSetter.java` (diff — only the three env lines changed; wildcard import already covers new classes)
- `core/src/main/java/io/github/dp3510/core/tools/Environment.java` (`get`, `isSet`, `isOverridden`, `fetchOverriddenKeys`, `asMap` all present — C4 contract)
- New/updated tests: `EnvListCommandTest`, `EnvVarInspectCommandTest`, `EnvironmentInspectorToolTest`, `EditEnvironmentVariableCommandTest` diff, `OutputTest` diff
- Spec: `plan/strict-output-commands/sections/commands-and-output.md` lines 92–123, 62–90

Commands run by reviewer:

- `mvn -B -ntp -f core/pom.xml test -Dtest='EnvListCommandTest,EnvVarInspectCommandTest,EnvironmentInspectorToolTest,EditEnvironmentVariableCommandTest,OutputTest'` → **BUILD SUCCESS, Tests run: 40, Failures: 0, Errors: 0** (EnvList 2, EnvVarInspect 5, InspectorTool 6, EditEnv 5, OutputTest 22).

## Verification against acceptance criteria

1. **`$ env` table** — PASS. `EnvListCommand` builds a `TreeMap` copy of `environment.asMap()` (deterministic sorted order, null keys skipped), headers `NAME|VALUE|LEN|STATE`. NAME raw; VALUE = `<redacted>` when `Output.isSensitiveName(key)` else raw value; LEN = `String.valueOf(value.length())` or `-` when sensitive (also `-` for null value — safe extra); STATE = `override`/`system` via `environment.isOverridden(key)`. `Output.printTable(..., false)` disables per-cell redaction so sensitive-looking NAMEs are not hidden — exactly the contract resolved in the C2 review note; VALUE redaction is done per-variable-name by the command. Verified against spec lines 94–104.
2. **`$ env-var` detail** — PASS. `EnvironmentInspectorTool.printVariableDetail` prints strict fields NAME, STATE (system/override), SET (yes/no via `Environment.isSet`), LENGTH (`-` for null), SENSITIVE (yes/no), VALUE (raw or `<redacted>`). Missing var → `Output.printSection("Environment variable", OutputStatus.MISSING)` and success-with-false result. Section name deliberately generic so a sensitive-looking var name cannot redact the whole section (commented in code). Interactive wrapper prompts via `ModuleManager.getScanner()`, `quit` cancels, empty input re-prompts, `NoSuchElementException` handled. Verified against spec lines 106–115.
3. **`$ env-edit`** — PASS. Registration is only `$ env-edit` (`$ edit-env-var`/`$ edit-env` removed; test asserts `fetchCommand` returns null for both). Post-update hint now reads "Use [$ rb-config] to rebuild configuration modules." and `EnvironmentInspectorTool.printVariableDetail(variableName)` auto-invokes the same renderer after `setEnvironmentVariable` success. Prompt/quit/empty-input flow preserved unchanged (diff shows only the hint line and the added call).
4. **Output.java backward compatibility** — PASS. Both `formatTable` and `printTable` gained 4-arg overloads with `boolean redactSensitiveCells`; the original 3-arg signatures delegate with `true`, preserving C2 default behavior — `OutputTest` 22/22 green including all pre-existing redaction tests. `isSensitiveName` widened `private`→`public` (required for command/tool reuse; documented choice).
5. **CommandSetter scope** — PASS. Diff shows exactly three lines replaced: `$ env`→EnvListCommand, `$ env-var`→EnvVarInspectCommand, `$ env-edit`→EditEnvironmentVariableCommand. No other registrations touched; remaining renames correctly left to C7.
6. **Style conformance** — PASS. `ProcessingResult<T>` returns with try/catch bodies, validators with own error logs, `for (int i…)` loops, no streams/lambdas/`var`, section comments, `LxNonInteractiveCommandInt` for `$ env`, `LxCommandInt` for interactive commands, `System.out.println` only for prompts, kebab-case command names, package layout matches siblings. Tests use captured `System.out` and restore `ModuleManager` state in `@AfterEach`.
7. **Tests meaningful** — PASS. Cover: redaction of sensitive values with raw NAME kept, `-` length hiding, override vs system state, empty environment, missing variable → MISSING, quit flow, missing scanner, registration map contents (incl. old names absent), auto-detail after edit, and `formatTable` width invariance/truncation/ANSI (OutputTest additions).

## Findings

Blocking: none.

Non-blocking observations:

- `EditEnvironmentVariableCommand` ignores the `ProcessingResult` returned by `printVariableDetail` — acceptable since failures are already logged inside the tool; spec only requires auto-invocation.
- `EnvListCommand` emits LEN `-` for null values in addition to redacted values; spec only mandates `-` when redacted. Harmless defensive choice.
- `HelpCommand` still lists `[$ edit-env-var]` and does not yet list `$ env`/`$ env-var`; per the step table this is C7 scope (command renames + help tables). C7 must update help rows so the new commands are discoverable and the removed names disappear.
- `EnvVarInspectCommand.inspectEnvironmentVariable`/`readInputLine` are instance methods that could be static; consistent with sibling command style, no action needed.

## Review pass required after fixes

No — approved as-is. C7 must still cover HelpCommand entries for the env commands.
