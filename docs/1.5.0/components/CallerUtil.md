# CallerUtil

`io.github.dp3510.core.tools.debugging.CallerUtil` — `getCaller()` returns a string describing the first stack
frame above `java.lang.Thread`.

The internal filter still checks the class name `com.bridge.tools.CallerUtil` — a package from
an older project — so in core the returned frame is `getCallerElement` itself. Nothing in core
calls it; treat it as a helper kept for compatibility. See [known-issues](../known-issues.md).
