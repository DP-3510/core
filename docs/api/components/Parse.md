# Parse

`io.github.dp3510.core.tools.Parse` — environment string to typed value, always returning `ProcessingResult`.
Each parser has a strict overload and a default-value overload:

| Method | Validation |
|--------|-----------|
| `toString(name, value[, defaultValue])` | non-null, non-empty |
| `toCharArray(name, value)` | non-null, non-empty |
| `toInt(name, value[, defaultValue])` | integer syntax |
| `toPort(name, value[, defaultValue])` | integer syntax + range 1-65535 |
| `toLong(name, value[, defaultValue])` | long syntax |
| `toBytes(name, value[, defaultValue])` | byte size: plain integer = bytes, or decimal `KB`/`MB`/`GB` suffix (case-insensitive, decimals allowed) |
| `toBoolean(name, value[, defaultValue])` | `true` / `false` case-insensitive |
| `toSha256(String)` / `toSha256(char[])` | SHA-256 hex digest |

Every method validates the **variable name** too — a null/empty name is an immediate error.
A missing or empty value uses the supplied default in the default-value overload. A present but
invalid value is still an error; defaults do not hide malformed configuration.

Standard caller pattern:

```java
ProcessingResult<Integer> portResult = Parse.toPort("MAIN_MODULE_APP_PORT", System.getenv("MAIN_MODULE_APP_PORT"), 8080);
if (!portResult.getSuccess())
    return ProcessingResult.error(LogStatus.ERROR, "Failed to build the network module.");
```

For environment-backed configuration, prefer the typed methods on [EnvironmentModule](../../core/bootstrap/EnvironmentModule.md).
They call these parsers while removing repeated `System.getenv` plumbing:

```java
ProcessingResult<Integer> portResult = environment.parsePort("MAIN_MODULE_APP_PORT", 8080);
```

Use `Parse` directly when the input string does not come from an `LxEnvironmentInt` instance.

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
