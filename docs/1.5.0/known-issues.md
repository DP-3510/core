# Known design constraints and migration notes

This file describes intentional constraints and remaining limitations in `1.4.5`.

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

## Terminal input can block

`Terminal.stop()` interrupts the terminal thread, but interactive console input can remain blocked
inside a read operation. Hosts that require deterministic non-interactive shutdown should not start
the terminal or should provide controlled input. Daemon-terminal creation is available through
`ModuleManager.initTerminal(true)`.

## Command interruption is cooperative

Since 1.5.0 `$ interrupt` interrupts the active terminal command thread, but Java interruption is
cooperative. Long-running commands must respond to `InterruptedException` and check the interrupted
status in loops. Commands that ignore interruption cannot be stopped safely; core intentionally does
not use the unsafe deprecated `Thread.stop()` operation.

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
