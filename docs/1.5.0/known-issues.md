# Known design constraints and migration notes

This file describes intentional constraints and remaining limitations in the current `1.5.x` line.

## Compatibility API shape

Core `1.4.5` intentionally keeps the `core.*` package structure and the legacy public API names used
by `1.3.x`. Corrected names `VaultServerAdapter`, `CommandSetter`, and `buildBasicConfigModules` are
available, but `VaultServerAddapter`, `Command_Setter`, and `builBasicConfigModules` remain supported
compatibility types and methods.

Java does not allow two methods that differ only by return type. For that reason, legacy no-argument
methods such as `CoreStarter.processing()` remain `void`, while programmatic status is exposed through
overloads and explicit `...WithResult` methods. New code should prefer the result-returning forms.

## Deprecated compatibility API

All legacy-only compatibility members are annotated with `@Deprecated(since = "1.4.5", forRemoval = true)`:

- `Command_Setter` and `VaultServerAddapter` (use `CommandSetter` and `VaultServerAdapter`)
- `builBasicConfigModules(...)` (use the correctly spelled result-returning forms)
- legacy `void` methods that discard operation status: `CoreStarter.processing()`,
  `buildBasicConfigModules()`, `buildAdditionalConfigModules()`, `buildBasicTools()`,
  `buildHttpClients()`, `loadEnvSecrets()`, `loadRemoteSecrets()`, secret loader `processing()`
  methods, and the plural `ModuleManager` additional-module methods

Deprecation is a compile-time warning only; it never affects already compiled consumers and never
fails a standard build. The legacy members remain fully functional throughout the `1.4.x` line and
will be removed only in the future breaking reverse-DNS release line. Core's own internals use only
the result-returning API.

## Process-wide runtime registry

`ModuleManager` is still a static process-scoped runtime registry. It now uses volatile references
and concurrent module maps, and supports type-safe module registration, but it does not provide
multiple isolated core contexts inside one JVM. A future major redesign can introduce fully
instance-scoped runtime contexts, but doing so safely also requires redesigning terminal ownership,
process logging, and Spring integration.

## Process-wide console and logging

`ProcessingResult` output is process-wide by design. `LogOutput` synchronizes entries and supports a
custom sink, but it is not a per-application logging framework. The interactive terminal redirects
process streams and owns console input while running.

Platform-specific terminal and file-logging constraints, including the verified Linux CI baseline and
the absence of Windows/macOS parity claims, are documented in [platform support](platform-support.md).

## Terminal stop and daemon mode

`Terminal.stop()` closes the session input stream — `terminal/tools/InterruptibleInputStream`, which
`TerminalInputStream` also delegates to — so the blocked console read wakes, the read loop exits,
and the `terminal-thread` terminates; `stopAndWait(timeoutMs)` joins it within the timeout. The
terminal thread is non-daemon by default, so the JVM stays alive while the terminal runs;
daemon-terminal creation is available through `ModuleManager.initTerminal(true)`.

## Command interruption is cooperative

Since 1.5.0 `$ interrupt` interrupts the active terminal command thread, but Java interruption is
cooperative. Long-running commands must respond to `InterruptedException` and check the interrupted
status in loops. Commands that ignore interruption cannot be stopped safely; core intentionally does
not use the unsafe deprecated `Thread.stop()` operation.

## Terminal progress limitations

Since `1.5.1-beta-01-SNAPSHOT` core provides reusable terminal progress output. Its documented
constraints:

- sessions nest as a stack rendered as stacked strict rows in one footer block; only the display
  caps visible rows at 8 with a `… +N more` summary, while the model itself has no depth limit —
  very deep stacks hide ancestor bars;
- the enhanced-mode "bottom" position is a continuously recomposed footer block adjacent to the input
  row, not a permanently fixed scroll-region row;
- pre-terminal bootstrap frames are best-effort transient output and can interleave with ordinary
  bootstrap logs because no console footer ownership exists before terminal startup;
- simple/non-interactive mode has no live frames — the final bar is printed directly to standard output
  as a single colored line while the `ProcessingResult` message carries only the stats;
- terminal width is read once when the session starts; resize during a session is unsupported;
- the final line is file-logged in plain text after ANSI stripping; when file logging is enabled the
  session mirror (`terminal-session.log`) records console output — including live footer frames — and
  submitted user input, while the authoritative capture contract lives in
  [components/FileLogging.md](components/FileLogging.md) and
  [components/TerminalProgress.md](components/TerminalProgress.md);
- legacy commands do not gain progress automatically — they must compose through
  `TerminalProgressCommandAdapter` or drive an `LxTerminalProgressInt` session with exactly-once
  finalization and cooperative interruption.

## Trust-all Vault fallback is dangerous

`BUILD_TRUST_EVERY_ONE_HTTP_CLIENT=true` disables certificate and hostname verification. Core uses
it only as a final explicit Vault fallback after custom and default secure clients fail. It emits a
`SECURITY` log when used. Prefer adding the Vault CA/certificate to the truststore.

## Secret material in immutable strings

Core stores secrets as `char[]` and clears mutable copies it controls. Strings created by Vault JSON
parsing, TLS APIs, or external systems cannot always be erased reliably on the JVM.

## Output redaction is heuristic plus annotation-based

`Output` redacts fields annotated with `@Sensitive` and names that look secret-like. This reduces
accidental disclosure but cannot prove that every application-specific value is safe. Do not print
raw secret managers, Vault responses, or security configuration objects.

## Spring SSL wiring remains in core

`SslSetter` is Spring Boot-specific and remains in the core artifact for this line. The dependency
is optional so non-Spring consumers do not inherit the web stack. A future modular release can move
this integration into a separate artifact.

## Release publication is not yet complete

The Maven build is prepared for open-source release quality, but publication still requires external
namespace verification, credentials/signing setup, repository visibility decisions, and a release
workflow execution.
