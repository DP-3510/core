# Changelog

All notable changes to this project are documented here. The format is based on Keep a Changelog,
and the project uses semantic versioning once published.

## [1.5.0] - Unreleased

### Breaking changes

- Migrated all Java packages from `core.*` to reverse-DNS `io.github.dp3510.core.*`.
- Renamed `VaultServerAddapter` to `VaultServerAdapter`.
- Renamed `Command_Setter` to `CommandSetter`.
- Renamed `builBasicConfigModules` to `buildBasicConfigModules`.
- `CoreStarter.processing()` now returns `ProcessingResult<Boolean>` so upper layers can inspect
  bootstrap success directly.
- String-keyed module registration operations now return boolean status instead of `void`, making
  failed or duplicate registration visible during startup.
- Documentation moved from `core/src/main/description` into versioned `docs/<version>` trees.

### Added

- `CoreBootstrap` fluent bootstrap facade for upper layers.
- Injectable immutable `Environment` configuration source with overlay support.
- Typed `Environment` parsing methods for strings, character arrays, integers, ports, longs, and booleans.
- Type-safe module registration through `ModuleManager.addModule(Class<T>, T)` and
  `ModuleManager.getModule(Class<T>)`.
- Required module access through `ModuleManager.requireModule` and
  `ModuleManager.requireAdditionalModule`.
- `CoreRuntimeStatus` operational snapshots and `$ runtime-stats` / `$ run-stats` terminal commands.
- `CoreLifecycleStatus` and observable lifecycle states.
- Synchronized replaceable `LogOutput` boundary; error/security entries use standard error by default.
- `@Sensitive` output redaction and automatic redaction of secret-like variable, field, map-key, and
  section names.
- Replaceable `ShutdownController` lifecycle boundary.
- Optional HTTP retry delay and corrected remaining-attempt reporting.
- Daemon-terminal creation through `ModuleManager.initTerminal(true)` and terminal stop-and-wait API.
- Human-readable `Output` formatter for scalars, arrays, collections, maps, and objects.
- `ProcessingResult` data-output factories for explicit payload printing.
- Maven test infrastructure, JaCoCo coverage, compiler warnings as errors, and build enforcement.
- Maven Central publishing metadata and release build profile.
- Open-source project governance, security, contribution, and community documentation.

### Changed

- Environment configuration now has safe defaults; only feature-specific values are required when
  a feature is enabled.
- Core configuration builders now consume the typed `Environment` parsing API directly instead of
  repeating raw environment reads and parse calls.
- Core startup stops clearly when configuration, secret loading, or required client construction
  fails, and startup results are propagated programmatically.
- HTTP clients validate TLS versions and use hostname verification for secure clients.
- Vault secret loading tries the custom and default HTTP clients first; the insecure trust-all client
  is an explicit opt-in final fallback when it is enabled.
- Secret storage uses defensive copies, thread-safe storage, and explicit clearing.
- Terminal startup is idempotent, command registration is thread-safe, and command names are
  normalized case-insensitively.
- Processing loops now respond correctly to interruption.

### Fixed

- `SecretManager.get(null)` no longer returns an unexpected non-empty array.
- `CallerUtil` no longer reports its own frame.
- `CUSTOM_HTTP_CLIENT_TLS_VERSION` and `DEFAULT_HTTP_CLIENT_TLS_VERSION` are honored.
- `MESSAGE_OUT_PUT` and `SECURITY_OUT_PUT` are validated correctly.
- `$ rebuild-tools` no longer discards the terminal input stream scanner.
- Retry logging no longer reports a retry when no attempts remain.
