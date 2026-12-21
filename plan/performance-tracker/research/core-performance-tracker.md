# Research — core live performance metrics row (`$ perf-stats`)

- mandate: target-repository analysis for a btop-style live JVM metrics row
  in the terminal footer, toggled by a new `$ perf-stats` command.
- target repository: `/home/main/Projects/Repositories/own/sdks/core`
  (read-only for research; Maven project at `core/`).
- researched by: orchestrator (research subagent session was lost; mandate
  executed inline — recorded as a deviation in STATUS.md).
- date: 2026-12-13

## 1. Confirmed facts

### 1.1 Footer block composition (interactive mode)

- `ConsoleController` owns exactly ONE live footer line state:
  `footerLineColoredText` + `footerLineActive`
  (`terminal/tools/ConsoleController.java:32-33,77-78`).
- The footer lease is process-wide and single-owner:
  `FOOTER_LEASE_LOCK`, `UNSCOPED_FOOTER_OWNER`, `ACTIVE_FOOTER_OWNER`
  (`ConsoleController.java:19-21`). Only the lease owner may render/commit
  the footer line (`renderFooterLine`, `ConsoleController.java:227-280`).
- A `TerminalFooterLine` value object carries `COLORED_TEXT`, `PLAIN_TEXT`,
  `VISIBLE_WIDTH`, `ALLOCATED_VISIBLE_WIDTH`
  (`terminal/tools/TerminalFooterLine.java:6-30`). Structural and width
  validation live in `TerminalFooterLineValidator`
  (`terminal/tools/TerminalFooterLineValidator.java`).
- `TerminalInputStream.redrawFooterUnsafe()` draws the footer block:
  first the single footer line (when active), then `\n`, then the prompt
  `"> "` plus the editable buffer
  (`terminal/tools/TerminalInputStream.java:544-570`).
- `eraseFooterUnsafe()` computes `rowsAboveCursor` as the input cursor row
  plus `+1` when the footer line is drawn, then emits `\r`, cursor-up, and
  `\u001B[J` (erase below) (`TerminalInputStream.java:518-542`). The row
  count is currently hardwired to a single optional footer row.
- Application output (`System.out`/`System.err`) is wrapped in
  `ConsoleOutputStream`; every write erases the footer, writes the chunk,
  then redraws it (`ConsoleController.java:186-224,464-510`). This is the
  mechanism that keeps the stream log above the footer and prevents the
  live rows from being corrupted by application output.
- `writeChunk` redraws the footer only when the chunk ends with `\n`
  (`ConsoleController.java:213-221`).

### 1.2 Renderer layer

- `InteractiveTerminalProgressRenderer` wraps `ConsoleController` as a
  `LxTerminalProgressRendererInt` with a dedicated `FOOTER_OWNER = this`
  (`tools/progress/InteractiveTerminalProgressRenderer.java:18-30,64-77`).
  It passes `TerminalFooterLine` instances through `render()` /
  `commitFinal()`.
- `TerminalProgressController` / `TerminalProgressRunner` /
  `TerminalProgress` own progress lifecycle and final-message emission;
  `TerminalProgressLineBuilder` builds the colored
  `<[####....] 38%>` line (`tools/progress/TerminalProgressLineBuilder.java`).
- `TransientProgressFooterController` (437 lines) is the composite controller
  used for pre/post terminal progress rendering
  (`tools/progress/TransientProgressFooterController.java`).
- `LxTerminalProgressRendererResolverInt` + `TerminalProgressRendererResolver`
  pick the interactive renderer when a `ConsoleController` exists and fall
  back to `PreTerminalProgressRenderer`/simple mode otherwise
  (`tools/progress/TerminalProgressRendererResolver.java`).

### 1.3 Command and status-command conventions

- Terminal commands implement `LxNonInteractiveCommandInt` (plain
  `processing()`), `LxCommandInt`, or `LxInterruptibleCommandInt`
  (`interfaces/`). Status commands live under
  `terminal/available_commands/status/`.
- `CommandSetter.setStatusCommands` registers all status commands on the
  shared `Terminal` with `terminal.placeCommand("$ name-stats", new X());`
  plus hidden aliases (`setters/CommandSetter.java:29-72`).
- `AllStatusCommand` delegates to each concrete status command
  (`status/AllStatusCommand.java`).
- Output formatting goes through `Output.printSection(sectionName,
  LinkedHashMap<String,Object>)` (`tools/Output.java:88-97`) with
  `OutputStatus` colored markers (`tools/Output.java:37-80`).
- `CoreRuntimeStatus.capture()` is the established immutable-snapshot
  pattern for status rows (`main/CoreRuntimeStatus.java:16-45`).

### 1.4 Build, tests, and versioning

- Verified build/test command: `mvn -B -ntp -f core/pom.xml clean verify`
  (`README.md:99`, `CONTRIBUTING.md:20,91`, `STYLE_GUIDE.md:218`); install:
  `mvn -B -ntp -f core/pom.xml clean install` (`README.md:111`).
- Tests live in `core/src/test/java/io/github/dp3510/core/` mirroring
  production packages (40 test classes; JUnit Jupiter, `core/pom.xml:85`).
- Current version `1.5.1-beta-01-SNAPSHOT` (`core/pom.xml:10`); runtime
  version via `CoreVersion.get()` → `MainConfigurations.CORE_VERSION`
  (`configs/MainConfigurations.java:9`). User confirmed the version is NOT
  bumped for this initiative.
- `System.nanoTime`/`currentTimeMillis`/`ManagementFactory` are not yet used
  in production sources (grep produced no hits) — no existing timing infra.

## 2. Implementation implications

1. A live perf row that sits ABOVE the progress row requires generalizing
   the single-row footer into a two-layer footer: a metrics layer (top) and
   a progress layer (bottom), then prompt+buffer. `redrawFooterUnsafe` and
   `eraseFooterUnsafe` are the two functions whose row math must change;
   `ConsoleController` needs a second slot + owner for the metrics layer.
2. The metrics row can reuse `TerminalFooterLine` (it already supports a
   plain-text fallback for capture) and its validator.
3. A dedicated renderer/controller pair parallel to
   `InteractiveTerminalProgressRenderer` is the cleanest fit: a
   `PerformanceFooterController` (new) that holds a refresh timer, builds
   the metrics `TerminalFooterLine`, and calls a new
   `ConsoleController.renderMetricsLine(...)` entry point under its own
   footer owner; progress keeps the existing owner/lease.
4. For non-interactive terminals (`System.console() == null` or streams not
   installed), `$ perf-stats` should degrade to a one-shot
   `Output.printSection` dump — same metrics, no live row.
5. Tests: footer-line composition and row-count math are the regression
   risk; unit-test `eraseFooterUnsafe` row counting, multi-line
   composition, and lease behavior. A `PerformanceMetrics.capture()`
   snapshot class mirrors `CoreRuntimeStatus.capture()` and is trivially
   testable.
6. No version bump; no `MainConfigurations.CORE_VERSION` change; no POM
   change beyond what tests require.

## 3. Contradictions, risks, and open questions

1. RISK: `eraseFooterUnsafe` row math is the most delicate part — off-by-one
   corrupts the prompt. Mitigation: dedicated unit tests + interactive
   manual verification through `expl/` consumer.
2. RISK: refresh cadence. A periodic `ScheduledExecutorService` updater
   must not churn the footer while a progress session holds the lease; the
   metrics layer needs its own ownership path that does not steal the
   progress lease.
3. OPEN: exact metric subset and unit formatting (bytes vs MB, GC totals vs
   per-collector).
4. OPEN: whether the metrics row appears only while `$ perf-stats` is
   toggled on (likely yes), and whether `$ stop`/`$ interrupt` force a
   one-shot commit or just deactivates the row.
5. OPEN: package name inside `tools/` — `tools/performance/` recommended to
   match `tools/progress/`, `tools/debugging/`.

## 4. Sources inspected

- `core/pom.xml`, `README.md`, `CONTRIBUTING.md`, `STYLE_GUIDE.md`
- `core/src/main/java/io/github/dp3510/core/main/{ModuleManager,CoreRuntimeStatus}.java`
- `core/src/main/java/io/github/dp3510/core/configs/MainConfigurations.java`
- `core/src/main/java/io/github/dp3510/core/tools/Output.java`
- `core/src/main/java/io/github/dp3510/core/tools/CoreVersion.java`
- `core/src/main/java/io/github/dp3510/core/setters/{CommandSetter,Command_Setter}.java`
- `core/src/main/java/io/github/dp3510/core/terminal/available_commands/status/*.java`
- `core/src/main/java/io/github/dp3510/core/terminal/tools/{TerminalFooterLine,TerminalFooterLineValidator,ConsoleController,TerminalInputStream,SttyCommandExecutor,TerminalWidthProbe,TransientProgressFooterController,TerminalProgressCommandAdapter}.java`
- `core/src/main/java/io/github/dp3510/core/tools/progress/*.java`
- `core/src/test/java/io/github/dp3510/core/` (40 test classes listed)
