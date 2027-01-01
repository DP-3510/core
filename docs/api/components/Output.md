# Output

`io.github.dp3510.core.tools.Output` — the human-readable output formatter and printer of the framework.
It turns scalars, arrays, collections, maps and objects into terminal output. It has two
related modes:

- `format(...)` keeps the detailed diagnostic tree format used for data output;
- `formatSection(...)` renders strict operational blocks for command, status, and summary output.

## API

| Method | Purpose |
|--------|---------|
| `format(value)` | Format a value under the default name `value` |
| `format(name, value)` | Format a named value as a detailed diagnostic tree |
| `format(name, value, maxDepth, maxItems, maxTextLength)` | Format with custom safety limits |
| `formatSection(sectionName, value)` | Format a strict titled terminal section |
| `formatSection(sectionName, value, maxDepth, maxItems, maxTextLength)` | Format a strict section with custom safety limits |
| `formatSection(layerId, sectionName, value[, maxDepth, maxItems, maxTextLength])` | Layer-aware variant — styles the `===` title via `LayerOutput`; null/blank `layerId` opts out (plain title) |
| `formatSectionHeader(layerId, sectionName)` | Format only the decorated `=== name ===` + ruler header block shared by `formatSection`/`formatTable` |
| `print(value)` / `print(name, value)` | Print a formatted value through the synchronized console boundary |
| `printSection(sectionName, value)` | Print a strict terminal section through the synchronized console boundary |
| `printSection(layerId, sectionName, value)` | Layer-aware section print — same null/blank opt-out contract |
| `formatTable(title, headers, rows)` | Format a strict bordered table with aligned fixed-width columns |
| `formatTable(title, headers, rows, redactSensitiveCells)` | Format a strict table with caller-controlled cell redaction |
| `formatTable(layerId, title, headers, rows[, redactSensitiveCells])` | Layer-aware table format — only the `===` title is decorated |
| `printTable(title, headers, rows)` / `printTable(title, headers, rows, redactSensitiveCells)` | Print a strict table through the synchronized console boundary |
| `printTable(layerId, title, headers, rows[, redactSensitiveCells])` | Layer-aware table print — same null/blank opt-out contract |

`format(...)` returns the tree without a trailing newline. `formatSection(...)` returns a leading
newline, a fixed-width `=== section ===` topic line, the formatted content, and a trailing newline.

### Layer-colored titles

Every section/table header renders through `formatSectionHeader(layerId, name)`: the title text is
normalized first (raw escapes flattened), then styled by `LayerOutput.applyStyle(layerId, …)` when a
non-blank `layerId` is supplied — SGR color/attributes from the `TERMINAL_OUTPUT_*` knobs
(`TERMINAL_OUTPUT_STYLING_ENABLED`, `TERMINAL_OUTPUT_LAYER_STYLES`,
`TERMINAL_OUTPUT_UNCLAIMED_STYLE`; see
[layer-colored-output](../../guides/layer-colored-output.md)). The `=` ruler width is measured on the
VISIBLE title width, so styling never breaks alignment. The no-layerId overloads pass `null` and stay
byte-identical plain output — the opt-out for callers that cannot honestly attribute a layer.

## Strict section blocks

Since 1.5.0, section output is operational rather than type-oriented. A nested map or object becomes
a named block and noisy container metadata such as `[Map size=4]` is not printed inside sections:

```text
=== Main modules =================================================

[Module integration]
  [CORE] => [ACTIVE]
  [APPLICATION] => [INACTIVE]

[Core]
  CORE_VERSION      : 2.0.1
  MAIN_MODULE_CORE_AUTO_START   : true
  CORE_STATE        : BASIC_STARTED
  CORE_STATE_MESSAGE: Core basic bootstrap completed.

[Application]
  MAIN_MODULE_IS_APP_ACTIVE: false
  MAIN_MODULE_APP_NAME     : example-application
  APP_VERSION  : 1.0.0
```

Empty collections and maps are summarized as `<empty>`. Item limits and truncation markers still
protect the terminal from very large output.

Terminal commands should pass ordered `LinkedHashMap` rows to `Output.printSection(...)` instead of
manually concatenating section text. This keeps alignment, indentation, redaction, safety limits,
and block structure centralized in core.

## Strict tables

Since 1.5.1, `formatTable(...)`/`printTable(...)` render a titled `=== title ===` block containing a
bordered table — a header row, a `-` separator row, and the data rows — where every rendered row
has an identical visible width. Each column is as wide as its longest cell (capped at 60
characters), and longer cells are truncated with a trailing `~`. When
`ConsoleControllerModule.fetchTerminalWidth()` returns a latched console width — refreshed only
while `TERMINAL_WIDTH_WATCH_ENABLED` runs or an on-demand refresh fires — a table whose rows
would exceed that width has its widest columns shrunk, never below the larger of 4 columns or
the header's visible width, and every cell is re-truncated to its final column width, so the
identical-visible-width invariant always survives; headless contexts without a probe keep the
historical uncapped layout. `printTable` writes through the
same synchronized console boundary as `printSection`, so a table is emitted atomically. By default
cells that look secret-like are redacted; pass `redactSensitiveCells = false` when a column
legitimately holds sensitive-looking names — for example the `NAME` column of the `$ var`
variables table — and redact values per-variable instead. `$ help`, `$ var`, `$ var-get`, and
`$ log-audit` render their output through these methods.

## Module status summaries

`Output.OutputStatus` is the reusable semantic status value for module-integration summaries. When
a row value is an `OutputStatus`, strict output renders the linked-map form:

```java
LinkedHashMap<String, Object> rows = new LinkedHashMap<>();
rows.put("TERMINAL", Output.OutputStatus.ACTIVE);
rows.put("TRUST_EVERY_ONE_HTTP_CLIENT", Output.OutputStatus.FALLBACK);
Output.printSection("Module integration", rows);
```

```text
[TERMINAL] => [ACTIVE]
[TRUST_EVERY_ONE_HTTP_CLIENT] => [FALLBACK]
```

The status text is colored in terminal output:

- green: `LOADED`, `ACTIVE`;
- red: `FALLBACK`, `FAILED`, `MISSING`;
- yellow: `DISABLED`, `INACTIVE`, `SKIPPED`;
- gray: `UNKNOWN`.

ANSI color sequences are generated only for these fixed status values. File logging strips ANSI
sequences before writing operational log entries.

## Detailed diagnostic trees

`Output.format(...)` still exposes type and size information because it is intended for diagnostic
payloads:

```text
values: [Map size=3]
  first : one
  second: 2
  third : [int[] size=2]
    [0]: 1
    [1]: 2
```

## Safety limits

The defaults are bounded so a hot loop or huge model cannot flood the terminal:

| Limit | Default | Behaviour when reached |
|-------|---------|------------------------|
| Maximum depth | 6 | Prints `<max depth reached [Type]>` |
| Maximum items per container | 100 | Prints `... N more elements` |
| Maximum scalar text length | 500 | Prints `... <truncated, length=N>` |

Circular references are detected on the active recursion path and printed as
`<circular reference [Type]>`. `BigDecimal` values use `toPlainString()`, and control characters in
ordinary text are escaped.

## ProcessingResult integration

Standard `ProcessingResult` factories keep their previous behaviour: the payload is stored in
`getData()` but is not printed. Use the explicit data-output factories when the payload should be
visible under the log line:

```java
ProcessingResult.successWithDataOutput(LogStatus.MESSAGE, "Fetched klines.", klines);
```

The detailed data tree uses `Output.format(...)`, not the strict section mode.

## Secret redaction

`Output` redacts values before printing when a variable, object field, map key, or machine-like
section name looks secret-like. It also always redacts fields annotated with `@Sensitive`.

Recognized terms include password, pwd, token, secret, credential, private key, API key, and access
key. Human-readable command descriptions such as `[$ sec-stats]` and section/group labels such
as `Modules & secrets management` are not hidden merely because they contain plural
descriptive words. Metadata counters ending in `COUNT`, for example `SECRET_COUNT`, remain visible.

This protection is heuristic plus annotation-based. Do not print raw Vault responses, secret
managers, TLS objects, or unknown security-sensitive objects.

## Console synchronization

`print(...)` and `printSection(...)` write through `LogOutputModule.printCommandOutput(...)`. They use the
same output lock as operational log entries, so one formatted command block cannot be interrupted in
the middle by an asynchronous `ProcessingResult` line. Independent sections can still be separated
by later operational logs.

## Tabular alignment

Since the strict-output refinement, `Output` uses tab characters for indentation in detailed trees and strict sections. Column positions are calculated with deterministic fixed-width padding, because raw tab stops vary between terminals and cannot guarantee that a table remains aligned. This applies to key/value rows, nested containers, help output, and `[MODULE] => [STATUS]` summaries. Consumers receive stable visual columns regardless of terminal tab-width configuration.

**Last verified:** 2.1.0-SNAPSHOT — 2027-01-01
