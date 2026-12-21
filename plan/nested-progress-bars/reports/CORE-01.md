# CORE-01 report — Freeze public API additions

## What changed

### `core/src/main/java/io/github/dp3510/core/interfaces/LxTerminalProgressControllerInt.java`
- Added `import java.util.List;` under the `// java` import section (line 3).
- Added parent-aware overloads after the existing `startStepProgress` 3-arg signature (~lines 30–41):
  - `ProcessingResult<LxTerminalProgressInt> startProgress(String progressName, String progressDescription, LxTerminalProgressInt parentProgress)`
  - `ProcessingResult<LxTerminalProgressInt> startStepProgress(String progressName, long totalSteps, String progressDescription, LxTerminalProgressInt parentProgress)`
- Added `public List<TerminalProgressState> fetchActiveStates();` (~line 48) — full stack snapshot, root→leaf; empty when nothing is live.
- Added contract comments (no Javadoc): `parentProgress == null` attaches to innermost; `fetchActiveState()` = innermost non-final; `fetchActiveStates()` = root→leaf.

### `core/src/main/java/io/github/dp3510/core/interfaces/LxTerminalProgressRendererResolverInt.java`
- Added import of `io.github.dp3510.core.tools.progress.TerminalProgressDisplayController`.
- Added `default` overload `processing(TerminalProgressDisplayController displayController)` delegating to `processing()` so external resolver implementations stay source-compatible.

### `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressDisplayController.java` (NEW)
- Minimal placeholder class (empty constructor only) so the resolver overload signature compiles. Real composite display implementation lands in CORE-05; this file will be extended there.

### `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressController.java`
- Added `import java.util.ArrayList;` / `import java.util.List;` under `// java`.
- Implemented both parent-aware overloads (~lines 194–234) as validated stubs: they run the existing `validateInputArgs` validators and return `ProcessingResult.error(LogStatus.WARNING, "Nested terminal progress sessions are not supported yet.")` — real registry wiring deferred to CORE-06 per plan.
- Implemented `fetchActiveStates()` (~lines 258–267): returns an `ArrayList` containing the innermost state when one is live, else an empty list. With the current single-session model this is already correct; CORE-06 extends it over the registry.

## API signatures added

- `startProgress(String, String, LxTerminalProgressInt)`
- `startStepProgress(String, long, String, LxTerminalProgressInt)`
- `List<TerminalProgressState> fetchActiveStates()`
- `default ProcessingResult<LxTerminalProgressRendererInt> processing(TerminalProgressDisplayController)` on `LxTerminalProgressRendererResolverInt`

## Verification

Command: `cd /home/main/Projects/Repositories/own/sdks/core && mvn -B -ntp -f core/pom.xml -DskipTests compile`
Result: **BUILD SUCCESS** (121 source files, javac release 21).

Checked for other `LxTerminalProgressControllerInt` implementers: only `TerminalProgressController` implements it; all other references are consumers (runner, command adapter, ModuleManager, bootstrap). No anonymous implementations in tests — no compile breakage.

## Deviations

1. **New file `TerminalProgressDisplayController.java`**: the plan's CORE-01 file list named only the two interfaces, but the resolver `default` overload signature requires the `TerminalProgressDisplayController` type, which is otherwise created in CORE-05. A minimal stub class was added so the API freezes and compiles; CORE-05 must flesh it out (it can overwrite/extend this file).
2. **Stub behavior choice**: parent-aware overloads validate args then return a `LogStatus.WARNING` error rather than delegating to the existing starters — chosen over silent parent-ignoring delegation so callers get an explicit "not supported yet" signal until CORE-06.
3. `fetchActiveStates()` is already functionally correct for the single-session model (returns 0-or-1-element list); no stub error needed.
