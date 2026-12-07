# Changelog

All notable changes to this project are documented here. The format is based on Keep a Changelog,
and the project uses semantic versioning once published.

## [1.4.6] - Unreleased

### Fixed

- `SslSetter` now maps `mTLS_ENABLED=true` to Tomcat `ClientAuth.NEED`, so Spring Boot servers
  actually require a client certificate instead of only configuring one-way TLS with a truststore.
- Added a regression test covering the server-side mutual-TLS client authentication mapping.

## [1.4.5] - Unreleased

### Compatibility

- Kept the `DP-3510-frameworks` Maven group ID used by the `1.3.x` line.
- Kept all Java packages under `core.*`; the reverse-DNS package migration remains reserved for a
  future breaking release line.
- Kept the legacy `VaultServerAddapter` and `Command_Setter` class names as compatibility types.
- Kept the legacy `builBasicConfigModules` method name beside the corrected `buildBasicConfigModules`.
- Kept legacy no-argument `void` startup, builder, loader, and module-registration signatures.
- Marked all legacy-only compatibility members as `@Deprecated(since = "1.4.5", forRemoval = true)`:
  the misspelled adapter/setter types and builder method, and the legacy `void` methods that discard
  operation status. Deprecation is a compile-time warning only; the members stay fully functional
  through the `1.4.x` line.
- Migrated core internals and terminal commands to the result-returning API so the library itself
  uses only the non-deprecated surface.
- Added result-returning overloads and explicit `...WithResult` methods for callers that need the
  hardened `1.5.0`-style programmatic startup status.
- Added status-returning singular module methods `addAdditionalModule`, `replaceAdditionalModule`,
  and `removeAdditionalModule` while the legacy plural methods keep their original `void` signatures.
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
- Maven publishing metadata and release build profile.
- Open-source project governance, security, contribution, and community documentation.
- Reflection-based backward-compatibility tests for the public `1.3.0` API surface.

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
- Copyright and developer metadata use the full author name Dmytro Pylypenko.

### Fixed

- `SecretManager.get(null)` no longer returns an unexpected non-empty array.
- `CallerUtil` no longer reports its own frame.
- `CUSTOM_HTTP_CLIENT_TLS_VERSION` and `DEFAULT_HTTP_CLIENT_TLS_VERSION` are honored.
- `MESSAGE_OUT_PUT` and `SECURITY_OUT_PUT` are validated correctly.
- `$ rebuild-tools` no longer discards the terminal input stream scanner.
- Retry logging no longer reports a retry when no attempts remain.
