# Output

`io.github.dp3510.core.tools.Output` — the human-readable variable formatter and printer of the framework.
It turns scalars, arrays, collections, maps and objects into an indented tree that can be read
directly in a terminal or appended to a log line.

## API

| Method | Purpose |
|--------|---------|
| `format(value)` | Format a value under the default name `value` |
| `format(name, value)` | Format a named value |
| `format(name, value, maxDepth, maxItems, maxTextLength)` | Format with custom safety limits |
| `formatSection(sectionName, value)` | Format a titled terminal section |
| `formatSection(sectionName, value, maxDepth, maxItems, maxTextLength)` | Format a section with custom safety limits |
| `print(value)` / `print(name, value)` | Print a formatted value to `System.out` |
| `printSection(sectionName, value)` | Print a titled terminal section to `System.out` |

`format(...)` returns the tree without a trailing newline. `formatSection(...)` returns a leading
newline, the `=== section ===` title, the formatted content and a trailing newline, so it can be
printed directly by a terminal command.

## Supported values

- `null` and scalar values: strings, numbers, booleans, characters, enums, dates/times, UUIDs and
  JDK types;
- object arrays and primitive arrays;
- `Iterable`, `Collection`, `List` and `Set`;
- `Map`, preserving the map's iteration order;
- application objects, read through declared fields (including private fields and superclass
  fields). Static and synthetic fields are skipped.

Container headers show the general type and size, for example `[Map size=3]`, `[List size=10]` or
`[int[] size=2]`. Sibling names are aligned vertically. Long text is written on one line: control
characters are escaped as `\n`, `\r`, `\t` or unicode escapes. `BigDecimal` values use
`toPlainString()`.

## Example

```java
LinkedHashMap<String, Object> values = new LinkedHashMap<>();
values.put("first", "one");
values.put("second", 2);
values.put("third", new int[] { 1, 2 });

System.out.println(Output.format("values", values));
```

Output:

```text
values: [Map size=3]
  first : one
  second: 2
  third : [int[] size=2]
    [0]: 1
    [1]: 2
```

A section is the shape used by the built-in terminal commands:

```java
System.out.print(Output.formatSection("Main configurations", rows));
```

```text
=== Main configurations ===

Core       : [Map size=2]
  CORE_VERSION   : 1.5.0-SNAPSHOT
  CORE_AUTO_START: false

Application: [Map size=3]
  IS_APP_ACTIVE: false
  APP_NAME     : not-set
  APP_VERSION  : not-set
```

## Safety limits

The defaults are deliberately bounded so a hot loop or a huge model cannot flood the terminal:

| Limit | Default | Behaviour when reached |
|-------|---------|------------------------|
| Maximum depth | 6 | Prints `<max depth reached [Type]>` |
| Maximum items per container | 100 | Prints `... N more elements` |
| Maximum scalar text length | 500 | Prints `... <truncated, length=N>` |

Circular references are detected on the active recursion path and printed as
`<circular reference [Type]>` instead of recursing forever. A repeated object that is not part of a
cycle can be printed more than once.

## ProcessingResult integration

Standard `ProcessingResult` factories keep their previous behaviour: the payload is stored in
`getData()` but is not printed. Use the explicit data-output factories when the payload should be
visible under the log line:

```java
ProcessingResult.successWithDataOutput(LogStatus.MESSAGE, "Fetched klines.", klines);
ProcessingResult.errorWithDataOutput(LogStatus.ERROR, "Cannot parse frame.", frame);
ProcessingResult.errorWithDataOutput(LogStatus.EXCEPTION, "Cannot parse frame.", exception, frame);
```

The data tree is formatted only when the result's status output toggle is enabled, preserving the
lazy-output behaviour of muted results.

## Secret values

`Output` does not try to guess which fields are sensitive. Built-in core commands print secret
**keys** only, never secret values. Application code must not pass secret-bearing objects, tokens,
passwords or raw secret arrays to `Output` unless exposing them is explicitly intended.


## Secret redaction

`Output` redacts values before printing when the variable, object field, map key, or section name
looks secret-like. It also always redacts fields annotated with `@Sensitive`.

Recognized terms include password, pwd, token, secret, credential, private key, API key, and access
key. Redacted values print as `<redacted>` and their nested content is not traversed.

This protection is heuristic plus annotation-based. Do not print raw Vault responses, secret
managers, TLS objects, or unknown security-sensitive objects.
