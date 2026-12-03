# Parse

`core.tools.Parse` — env string to typed value, always returning `ProcessingResult`:

| Method | Validation |
|--------|-----------|
| `toString(name, value)` | non-null, non-empty |
| `toCharArray(name, value)` | non-null, non-empty |
| `toInt(name, value)` | integer syntax |
| `toPort(name, value)` | integer syntax + range 1-65535 |
| `toLong(name, value)` | long syntax |
| `toBoolean(name, value)` | `true` / `false` case-insensitive |
| `toSha256(String)` / `toSha256(char[])` | SHA-256 hex digest |

Every method validates the **variable name** too — a null/empty name is an immediate error.
Standard caller pattern:

```java
ProcessingResult<Integer> portResult = Parse.toPort("APP_PORT", System.getenv("APP_PORT"));
if (!portResult.getSuccess())
    return null;
```
