# Known design constraints and migration notes

This file describes intentional constraints and remaining limitations in `1.5.0`.

## Breaking package migration

All packages moved from `core.*` to `io.github.dp3510.core.*`. This is intentional. Downstream
projects must update imports, reflection references, component-scan configuration, and documentation
examples when migrating from `1.3.x` or `1.4.x`.

## Corrected names are breaking

`VaultServerAdapter`, `CommandSetter`, and `buildBasicConfigModules` replace the older misspelled
names. Compatibility aliases are intentionally not provided in `1.5.0`.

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

## Terminal input can block

`Terminal.stop()` interrupts the terminal thread, but interactive console input can remain blocked
inside a read operation. Hosts that require deterministic non-interactive shutdown should not start
the terminal or should provide controlled input. Daemon-terminal creation is available through
`ModuleManager.initTerminal(true)`.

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
