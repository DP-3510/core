# FND-04b review — terminal commands + ALL setters orientation

- Step: FND-04b (implementation, sections/01 §FND-04b)
- Review round: 1
- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected

- `git status` / `git rev-parse HEAD`: HEAD unchanged at `295d4cd`, no commits; wave-wide uncommitted diff. FND-04b files within declared touches (`terminal/available_commands/**`, `setters/**`, `terminal/tools/**`, `interfaces/LxCommandInt.java`, mirroring tests, STATUS.md); all other modifications belong to concurrent sibling steps (FND-03/04a/05/06a/07/08/09a/09b, REN-*).
- `interfaces/LxCommandInt.java` (full read + `git diff HEAD`): now `extends LxExecutableInt`, keeps `void processing()`, adds `default ProcessingResult<Boolean> execute()` bridging `processing()` in try/catch → `success(INFO, ..., true)` / `error(EXCEPTION, ..., e)`. `LxExecutableInt` declares only `execute()` — no signature conflict.
- `interfaces/LxNonInteractiveCommandInt.java`, `LxInterruptibleCommandInt.java`: extend `LxCommandInt` → inherit `execute()` transitively; `interrupt()` untouched. All 25 `available_commands/**` files implement a command interface (grep `-L` empty); none override `execute()` → no conflicts.
- `setters/CommandSetterModule.java` (full read): `implements LxExecutableInt`; `setBuildInCommands(LxTerminalInt)` returns `ProcessingResult<Boolean>` with `validateInputArgs` + try/catch; NEW `execute()` fetches `ModuleManager.getTerminal()` → `LxTerminalInt` and delegates; 26 `placeCommand` calls, command names byte-identical to HEAD `CommandSetter` except `$ rb-config`→`$ rb-modules`, which is REN-04's approved rename (verified via STATUS.md REN-04 row + ren-04-review.md), not an FND-04b deviation.
- `setters/SslSetterModule.java`: `git mv` rename; keeps `@Configuration` + `WebServerFactoryCustomizer<TomcatServletWebServerFactory>` framework-fixed signature; internals unchanged.
- `terminal/TerminalModule.java:67`: ctor still calls `new CommandSetterModule().setBuildInCommands(this)` directly — correct, module not yet registry-stored during construction; `this` is `LxTerminalInt`.
- `terminal/TerminalCommandControllerModule.java:227`: dispatch still calls `command.processing()` — void terminal contract preserved; `execute()` is only the `LxExecutableInt` adapter for non-terminal callers.
- `available_commands/main/InterruptCommand.java`: ctor/field retyped `TerminalModule`→`LxTerminalInt`, only calls `interruptActiveCommand()` — correct role typing.
- `terminal/tools/`: 6 service-like classes renamed (`ConsoleControllerModule`, `CommandInputStreamModule`, `InterruptibleInputStreamModule`, `TerminalInputStreamModule`, `SttyCommandExecutorModule`, `TerminalWidthProbeModule`); value/statics kept per OQ-1 (`AnsiText`, `EnvironmentInspectorTool`, `TerminalFooterLineValidator`, `TerminalFooterBlock`, `TerminalFooterLine`).
- `terminal/tools/TerminalInputStreamModuleTest.java:20-31`: `@AfterEach releaseLeakedFooterLease()` added, same unscoped `commitFooterLine` cleanup pattern as `ConsoleFooterBlockTest.java:21-35` — legitimate latent static-lease leak fix.
- `docs/2.0.0/architecture/module-orientation.md:23-25,60-62`: OQ-6 `*Command` naming exception recorded.
- Old-name greps (own): `Command_Setter`, `CommandSetter` (non-Module), `SslSetter` (non-Module), bare old tools class names in `core/src` → zero code hits (remaining `ConsoleController`-like hits are local variable names, not types).
- Build (own evidence): `mvn -B -ntp -f core/pom.xml clean verify` → **BUILD SUCCESS**, Tests run: **603**, Failures: 0, Errors: 0, Skipped: 0 (~22s), jar built.

## Acceptance criteria

| Criterion | Result |
|---|---|
| `mvn -B -ntp -f core/pom.xml clean verify` green | PASS — independently re-run, 603/0/0/0 |
| All `$` commands registered; `$ help` output unchanged | PASS — 26 placeCommand calls, names identical modulo REN-04's approved `$ rb-config`→`$ rb-modules` |
| `Command_Setter` absent | PASS — `git rm`, zero refs in `core/src` |

## Findings

No blocking findings.

## Non-blocking observations

1. `LxCommandInt.execute()` default returns `success(true)` unconditionally after void `processing()` — commands cannot propagate failure through the `LxExecutableInt` role. Acceptable bridge for terminal-dispatched commands (dispatch uses `processing()` + its own try/catch); flagged interpretation vs. per-command `execute()` is reasonable. FND-10 may revisit if a non-terminal caller needs real status.
2. `docs/2.0.0/{known-issues,migration,integration/README}.md` still describe `Command_Setter` as "remains supported" — now stale since this step deleted it. Docs sweep is FND-10/FND-16 scope; flag for that step.
3. `EnvironmentInspectorTool`, `TerminalFooterLineValidator`, `AnsiText` kept as all-static utilities (Parse/Output precedent) and the 6 `*Module` tools have no fitting catalog `Lx` role — correctly flagged by implementer for FND-10 orientation audit.
4. Test count 603 vs prior 604: consistent with sibling FND-08/FND-09a test renames/consolidation noted in STATUS.md; this step's renames preserve method counts. Build green is the operative gate.
5. `SslSetterModule` keeps Spring `@Configuration`/`WebServerFactoryCustomizer` with no registry role — implementer flagged for FND-10; acceptable per framework-fixed signature.

## Follow-up review required?

No. Step may proceed; FND-10 should absorb observations 1–3.
