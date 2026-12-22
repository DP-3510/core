# Review — config-01 (implementation, round 1)

- Step: config-01 — TerminalConfigurationsModule + builder + term-stats
- Stage: implementation
- Date: 2026-12-22
- Reviewer: independent subagent (direct inspection)

## Verdict: APPROVED

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/modules/TerminalConfigurationsModule.java` (NEW, 66 lines) — read in full.
- `core/src/main/java/io/github/dp3510/core/builders/env/modules/TerminalConfigurationsModuleBuilder.java` (NEW, 163 lines) — read in full; compared against `ProgressModuleBuilder.java` (read in full).
- `core/src/main/java/io/github/dp3510/core/terminal/available_commands/status/TerminalStatsCommand.java` (NEW, 123 lines) — read in full.
- `core/src/main/java/io/github/dp3510/core/builders/ModuleBuilderControllerModule.java` — `git diff` + full read of `createModuleBuildEntries` (:344-364), `BASIC_MODULE_KEYS` (:56-67), `registerModuleBuilders`/`buildRegisteredModules`/`tryPlaceDefaultPreset` (:313-536).
- `core/src/main/java/io/github/dp3510/core/setters/CommandSetterModule.java` — `git diff`: exactly one registration block added inside `setStatusCommands` (:130-132) after `$ exe-status`; wildcard import `terminal.available_commands.status.*` already present (:10).
- `core/src/main/java/io/github/dp3510/core/interfaces/commands/LxCommandInt.java` — new contract (:42-154); `fetchInteractiveInput()` default `true` (:107-109).
- `core/src/main/java/io/github/dp3510/core/modules/ProgressModule.java` (:17-66) — mirror pattern reference.
- `terminal/invocation/TerminalCommandDocs.java` — `empty(String)` exists (:54); `tools/Output.java` — `printSection(String, Object)` (:90) + `OutputStatus` enum (:39) with `instanceof OutputStatus` rendering (:328).
- `terminal/available_commands/modules_secrets_management/BuildModulesCommand.java` — `$ rb-modules` calls `buildBasicModulesWithResult()` (:24).
- Spec: `plan/terminal-rework/sections/terminal-loop.md` §5 (:301-328) and step config-01 (:366-380); `STATUS.md` deviation/agent notes.

## Reviewer-produced verification

- `javac -nowarn -proc:none -d /tmp/cfg01-out -sourcepath src/main/java modules/TerminalConfigurationsModule.java` → exit 0, clean (reproduces implementer's claim).
- `javac` over all 4 touched/new files (builder + stats command + controller + setter): 100 errors, ALL either missing-classpath packages (`tools.jackson`, `okhttp3`) or the expected contract-01 mid-rework breakage — 27 sibling commands "cannot be converted to LxCommandInt" at `CommandSetterModule.java:83-140`. **Zero errors reference `TerminalStatsCommand`, `TerminalConfigurationsModuleBuilder`, or the new config module**; notably `CommandSetterModule.java:132` (`$ term-stats`) produces NO error, proving `TerminalStatsCommand` satisfies the new `LxCommandInt` contract while pre-rework siblings still fail (owned by cmd-05). Consolidated mvn gate correctly deferred to engine-05/test-05 per R7.

## Acceptance criteria check

1. **Module**: `implements LxConfigurableInt`; all 9 knobs `public final int` + `public final boolean ARE_SET`; no-arg ctor = §5 defaults with `ARE_SET=false`; 9-arg ctor `ARE_SET=true` — exact mirror of `ProgressModule.java:30-66`. PASS.
2. **Builder**: `LxBuildableInt<TerminalConfigurationsModule>`, two ctors (env / env-null fallback), `validateInputArgs` (all knobs >= 1, per-knob error messages), 9 `environment.parseInt` calls with exact §5 defaults (100, 8, 64, 100, 16, 64, 3, 300000, 64), all-or-nothing success check → null → `ProcessingResult.error`, `build()`/`buildDefaultPreset()` mirroring `ProgressModuleBuilder`. PASS.
3. **Defaults match spec exactly**: verified field-by-field against §5 table (:310-318). PASS.
4. **ModuleBuildEntry + KEY**: `TERMINAL_CONFIGURATIONS_MODULE_KEY = "terminal-configurations-module"` (:50), entry appended after PROGRESS entry (:361). PASS.
5. **BASIC_MODULE_KEYS deviation — JUDGED REQUIRED, APPROVED**: `registerModuleBuilders` only registers builders whose key is in the passed key list (:324 `moduleKeys.contains(entry.getKey())`); `buildRegisteredModules` only builds keys in the same list (:454-463). `$ rb-modules` → `BuildModulesCommand` → `buildBasicModulesWithResult` → `buildBasicModules(BASIC_MODULE_KEYS)` is the ONLY bootstrap/rebuild path for this module. Without the key in `BASIC_MODULE_KEYS` the module would NEVER build at bootstrap and could never be rebuilt — the deviation is not scope creep but the only way the spec's own acceptance ("`$ rb-modules` rebuild path exists") can hold. Precedent confirmed: `PROGRESS_MODULE_KEY` is in `BASIC_MODULE_KEYS` (:65); the spec intends terminal-configurations as a basic module (same lifecycle as ProgressModule). The touches entry ("entries list + key constant") covers the registration concern; the key-list addition is the same concern's required mechanics. PASS — deviation logged correctly in STATUS.md.
6. **TerminalStatsCommand**: implements new `LxCommandInt` (`processing(TerminalCommandInvocation) → ProcessingResult<Boolean>` :38-50, try/catch → EXCEPTION error per convention); explicit `fetchInteractiveInput() { return false; }` (:55-57) per R5; `fetchCommandDocs()` short description via `TerminalCommandDocs.empty`. Prints two `Output.printSection` sections covering module ACTIVE/INACTIVE + ARE_SET + all 9 `TERMINAL_*` knobs (:64-93) and ProgressModule ACTIVE/INACTIVE + ARE_SET + all 8 `TERMINAL_PROGRESS_*` fields (:95-122) — every effective value per spec; absent-module fallback to `new XModule()` defaults is the established pattern. PASS.
7. **CommandSetterModule**: `git diff` confirms the ONLY change is the `// terminal configuration (config-01)` comment + one `placeCommand("$ term-stats", ...)` line at end of `setStatusCommands` — cmd-05's territory untouched. PASS.
8. **Style**: header comment blocks, `// CONSTRUCTORS`/`// VALIDATORS`/`// IMPL`/`// OTHER` section markers, `ProcessingResult` discipline, LinkedHashMap ordered rows, per-section try/catch — all conform to DP-3510 style and ProgressModule precedent. PASS.

## Findings

None blocking.

## Non-blocking observations

- `TerminalConfigurationsModuleBuilder` has no `TERMINAL_CONFIGURATIONS_IS_CUSTOM` escape hatch, unlike `ProgressModuleBuilder`'s `TERMINAL_PROGRESS_IS_CUSTOM` (:95-101). The spec's §5 table and step goal do not require it (it is a ProgressModule-specific preset mechanism); flagging only so test-03 knows env-var-driven defaults are the sole path — consistent with spec.
- `validateInputArgs` enforces `>= 1` on all 9 knobs including `TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS` (300000 default). Spec defines no per-knob bounds; `>= 1` is the safe minimal validation consistent with `ProgressModuleBuilder`. Acceptable.
- The `processing()` invocation parameter is unused (pure stats dump) — correct; no arg validation needed since the command takes no args (docs declare none).
- cmd-05 must preserve the `$ term-stats` registration when it rewrites `CommandSetterModule` (29th command) — already noted in implementer notes and step touches.

## Follow-up

No further review pass required for this step. Runtime verification (`$ rb-modules` rebuild, env reload) is owned by test-03 per spec; consolidated mvn gate at engine-05/test-05.

---

# Review — config-01 (round 2, focused fix-cycle re-review)

- Date: 2026-12-22
- Scope: post-approval fix for `TerminalStatsCommand.fetchCommandDocs()` group + result fabric.

## Verdict: APPROVED

## Evidence inspected (direct re-read of the file)

`core/src/main/java/io/github/dp3510/core/terminal/available_commands/status/TerminalStatsCommand.java` (130 lines, read in full post-fix).

(a) **Docs signature — PASS.** `TerminalCommandDocs.of(` at :61-68 passes `"Status"` as the FIRST argument, matching the contract-04 factory signature `of(group, shortDescription, longDescription, args, examples, notes)` verified at `TerminalCommandDocs.java:92-98`. All four sibling-facing nulls (`args`, `examples`, `notes`) correctly occupy positions 4-6. `empty()` no longer used.

(b) **Group consistency — PASS.** Spot-check of every `fetchCommandDocs()` in `terminal/available_commands/status/` (15 commands): ALL declare group `"Status"` (AdditionalModulesStats, AllSecretsStatus, AllStatus, ClientsStatus, DebuggingStatus, ExecutionStats, ExecutionStatus, LogsAudit, LogSessions, MainStatus, NetworkStatus, PerfStats, RuntimeStatus, TerminalStats, VaultStatus). `TerminalStatsCommand` now conforms — the `"Application"` DEFAULT_GROUP defect is resolved.

(c) **Result fabric — PASS.** `processing()` now returns `ProcessingResult.successWithoutOutput(LogStatus.INFO, "The terminal stats were printed.", true)` (:45) — identical fabric to `MainStatusCommand.fetchPrintedResult()` (:85-87, `successWithoutOutput(LogStatus.INFO, ..., true)`) after `Output.printSection` output. Correct: the printed sections are the command output; a MESSAGE-status success would duplicate console noise.

(d) **Nothing else changed — PASS.** `fetchInteractiveInput() { return false; }` intact (:55-57) with its explanatory comment. Both `printSection` sections unchanged (:71-129): "Terminal configuration" (module ACTIVE/INACTIVE + ARE_SET + all 9 `TERMINAL_*` knobs) and "Terminal progress" (ProgressModule ACTIVE/INACTIVE + ARE_SET + all 8 `TERMINAL_PROGRESS_*` fields), absent-module `new XModule()` fallback preserved, per-section try/catch + EXCEPTION error fabric preserved, class javadoc and contract-01 comment intact. `git status` confirms the file is untracked-new (no prior committed version to diff); the fix-cycle note in STATUS.md (:1239-1247) accurately describes exactly these two changes.

## Findings

None. Both round-1 flagged items (O1 group, O2 all-stats/term-stats wiring note) — the group defect is FIXED here; the all-stats wiring question remains flagged for the orchestrator/cmd-05 scope as recorded in review-cmd-02/cmd-03 notes (config-01's acceptance does not require all-stats delegation).
