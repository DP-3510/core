# Section — Core terminal commands, env inspection, log audit, strict output tables

## Naming rule (ecosystem-wide, normative)

All interactive commands are `$ kebab-case`, lowercase, max ~24 chars.

- Status/report commands keep the `-stats` suffix; `-status` is BANNED
  (legacy `-status` names migrate to `-stats` or `-state` — see ecosystem
  section for the RMDC `-state` decision).
- Known prefixes abbreviate to 2–4 chars: `dbg` debugging, `vlt` vault,
  `ntw`/`net` network, `cli` clients, `prf` perf, `sec` secrets,
  `mod` modules, `env` environment, `log` logs, `rtm` runtime,
  `rem` remote, `cfg` config, `rpt` report, `sim` simulation,
  `ws` workspace, `col` collection, `infra` infrastructure.
- Verb prefixes: `ld-` load, `rl-` reload, `rb-` rebuild, `rm-` remove,
  `ls-` list, `pg-` purge, `del-` delete, `val-` validate, `ana-` analyze,
  `insp-` inspect, `cmp-` compare, `ver-` verify, `rn-` run,
  `rec-` record, `cln-` clone, `flsh-` flush, `app-` apply,
  `prs-` parse, `f-` force, `g-` graceful, `res-` resume.
- **NO aliases.** Every old name is removed; only the shortest canonical
  name registers. Where the canonical name already exists as a hidden alias
  registration line (e.g. `$ dbg-stats`), DELETE the long-name line and KEEP
  the existing short line — do not duplicate.

## Core command rename table (`setters/CommandSetter.java`)

Existing registrations (CommandSetter.java:36-81). "alias lines" = second
`placeCommand` for same class.

| old registration lines | action |
| --- | --- |
| `$ help`, `$ clear`, `$ gc`, `$ start`, `$ stop`, `$ interrupt`, `$ terminate` | unchanged |
| `$ gc-collect` alias | REMOVED |
| `$ all-stats` | unchanged |
| `$ main-stats` + `$ stats` alias | keep `$ main-stats`, REMOVE `$ stats` |
| `$ runtime-stats` | → `$ rtm-stats` |
| `$ debugging-stats` + `$ dbg-stats` alias | DELETE `$ debugging-stats` line, KEEP `$ dbg-stats` |
| `$ network-stats` + `$ ntw-stats` alias | DELETE long, KEEP `$ ntw-stats` |
| `$ vault-stats` + `$ vlt-stats` alias | DELETE long, KEEP `$ vlt-stats` |
| `$ clients-stats` + `$ clnts-stats`/`$ clnt-stats` aliases | → single `$ cli-stats` |
| `$ secrets-stats` + `$ all-secrets-stats` alias | → `$ sec-stats` + `$ allsec-stats` |
| `$ perf-stats` + `$ prf-stats` alias | DELETE long, KEEP `$ prf-stats` |
| `$ modules-stats` + `$ add-modules-stats` alias | → single `$ mod-stats` |
| `$ edit-env-var` + `$ edit-env` alias | → single `$ env-edit` |
| `$ rebuild-tools` | → `$ rb-tools` |
| `$ rebuild-config` + `$ rebuild-conf` alias | → single `$ rb-config` |
| `$ load-network-secrets` + `$ load-ntw-secrets` alias | → single `$ ld-ntw-sec` |
| `$ remove-secrets` | → `$ rm-sec` |
| NEW | `$ env` — EnvListCommand |
| NEW | `$ env-var` — EnvVarInspectCommand |
| NEW | `$ log-audit` — LogsAuditCommand |

`Terminal.invokeCommand` uses the WHOLE line as the command key — there is
NO argument channel. Therefore `$ env-var` and `$ env-edit` are interactive
prompt commands (name asked via `ModuleManager.getScanner()`, `quit` cancels),
consistent with existing edit-env-var. `$ env` and `$ log-audit` are
non-interactive (`LxNonInteractiveCommandInt`).

HelpCommand groups updated; descriptions ≤ 60 chars rendered via strict
table (below). CHANGELOG entry must list every removed command name.

## Strict table tool (new)

`core.tools.Output` gains:

```java
public static String formatTable(
    String title,
    ArrayList<String> headers,
    ArrayList<ArrayList<String>> rows
)
public static void printTable(... same ...)
```

Rules (normative):

- Bordered style: `| col | col |`; columns separated by ` | `; header
  separator row of `-` fills; every row identical rendered width.
- Column width = max(header, cells) VISIBLE length (ANSI-aware via
  `AnsiText.fetchVisibleLength`), capped per column by
  `TABLE_MAX_COLUMN_LENGTH = 60`; longer cells truncated with `~` marker.
- Cells never wrap; `null`/empty → single space; sensitive names redacted
  via existing private `isSensitiveName` (used internally — table cells pass
  through `formatScalar`-like escaping or a dedicated cell formatter;
  implementer picks, document choice).
- Title as `=== Title ===` above the table.

Used by: HelpCommand (one `| Command | Description |` table per group),
EnvListCommand, LogsAuditCommand sections. Converting every stats-command
body is a documented follow-up — BUT help rows and names change now.

## `$ env` — EnvListCommand (`LxNonInteractiveCommandInt`)

- Data: `ModuleManager.getEnvironment().asMap()` sorted by key
  (TreeMap copy for deterministic order).
- `Output.printTable("Environment", ["NAME","VALUE","LEN","STATE"], rows)`:
  - NAME raw; VALUE raw or `<redacted>` when `isSensitiveName(name)`;
    LEN = value length (`-` when redacted); STATE = `override` when the key
    came from `setEnvironmentVariable`/`with`/`withAll`, else `system`.
- Requires `Environment` overridden-key tracking: `with(k,v)` and `withAll`
  mark their keys overridden; `system()` marks none. Add `isOverridden(k)`
  and `fetchOverriddenKeys()` (immutable `Set<String>` carried in the
  wrapper). Verify `withAll` merge semantics in `tools/Environment.java`
  first and preserve them.

## `$ env-var` — EnvVarInspectCommand (interactive)

- Prompts for variable name (`quit` cancels); missing var →
  `OutputStatus.MISSING` style message.
- Detail via `Output.printSection` strict fields: NAME, STATE
  (system/override), SET (yes/no), LENGTH, SENSITIVE (yes/no), VALUE
  (full when non-sensitive — env values are config, not huge; `<redacted>`
  when sensitive).
- No consumer/registry lookup (no env registry exists — documenting that
  decision; a registry is a separate future task).

## `$ env-edit` — EditEnvironmentVariableCommand

- Same interactive flow as today; registered ONLY as `$ env-edit`.
- After successful `setEnvironmentVariable`: confirmation + automatic
  invocation of the SAME detail renderer as env-var (extract shared
  `EnvironmentInspectorTool` under `terminal/tools/` or `tools/`).
- Hint text updated: "Use [$ rb-config] to rebuild configuration modules."

## `$ log-audit` — LogsAuditCommand + audit engine

New package `core.tools.debugging.audit`:

- `LogEntry` — date, time(millis), `LogStatus`, message, continuation count.
- `LogLineParser` — `ProcessingResult<LogEntry>` per line; header regex
  `^\[\d{4}-\d{2}-\d{2}\] \[\d{2}:\d{2}:\d{2}\.\d{3}\]\t\[([A-Z]+)\]\s*\t(.*)`;
  ANSI strip: `FileLogSink.ANSI_COLOR_PATTERN` is PRIVATE and in package
  `tools.debugging` while audit is `tools.debugging.audit` — change the
  constant to `public static final` (harmless) OR duplicate the regex;
  prefer making it public.
- `LogFileReader` — streams `Path` via `BufferedReader`, attaches
  continuation lines to the owning record, memory-bounded via visitor:
  `processing(Path, LogAuditVisitorInt)` where `LogAuditVisitorInt` has
  `ProcessingResult<Boolean> visit(LogEntry)`.
- `LogAuditStatistics` — fold accumulator: total records, per-LogStatus
  counts, first/last timestamp, unparsable lines, error gaps
  (ERROR+EXCEPTION: min/avg/max gap, longest error-free window, longest
  burst), top-10 normalized messages (`[...]`/digits → `#`), per-hour
  histogram `long[24]`.
- `LogsAuditCommand` (`LxNonInteractiveCommandInt`, `$ log-audit`, placed in
  `terminal/available_commands/status/`):
  - Target: `ModuleManager.getFileLoggingController()` null/inactive → scan
    `FILE_LOGGING_BASE_DIRECTORY` for newest dir matching
    `current-run`/`current-run-N`/`yyyy.MM.dd-NN`/`!yyyy.MM.dd-NN`
    (legacy `<run>`/`<run>-N` dirs are ALSO matched so pre-upgrade runs stay
    auditable); neither → clean error result.
  - Files: all `*.log` EXCEPT `terminal-session.log`; MIXED mode → audit
    only the ALL_IN_ONE file (dedupe rule).
  - Output sections via `Output.printTable`/`printSection`: "Files"
    (name,size,records,unparsable), "Levels" (level,count,share%),
    "Error intervals" (count,min,avg,max gap; longest quiet window; longest
    burst), "Timeline" ASCII histogram ≤60 cols, "Top messages"
    (count,message≤60).
- Style: `ProcessingResult<T>` everywhere, boolean validators with own
  error logs, try/catch bodies, `for (int i…)` loops, no streams/lambdas.

## Files to change (core)

- `tools/Output.java` — `formatTable`/`printTable` + helpers.
- `tools/Environment.java` — overridden-key tracking.
- `tools/debugging/FileLogSink.java` — `ANSI_COLOR_PATTERN` → public.
- `tools/debugging/FileLoggingController.java` — `<run>`→`current-run`
  (step C1; ALSO: `recoverInterruptedRuns`/`fetchUniquePath` must treat
  legacy `<run>`/`<run>-N` dirs as interrupted runs so they archive instead
  of orphaning after upgrade).
- `terminal/available_commands/configurations_secrets_managment/` —
  EditEnvironmentVariableCommand (rename + auto-detail), NEW
  EnvListCommand.java, EnvVarInspectCommand.java.
- `terminal/tools/` or `tools/` — NEW `EnvironmentInspectorTool`.
- `tools/debugging/audit/` — NEW package (6-7 classes).
- `terminal/available_commands/status/LogsAuditCommand.java` — NEW.
- `terminal/available_commands/main/HelpCommand.java` — strict tables.
- `setters/CommandSetter.java` — new registrations, alias removals.
- Tests: Environment override tracking, table formatter (width invariance,
  truncation, ANSI), env commands, audit parser/calculator fixtures,
  registration-list test update.

## Acceptance

- `mvn -B -ntp -f core/pom.xml clean verify` green.
- `$ env` aligned table; `$ env-var` detail; `$ env-edit` updates + detail;
  `$ log-audit` all sections on a fixture run.
- Zero old command names registered (test asserts command map contents).
