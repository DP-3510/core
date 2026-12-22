# CORE_DEFAULT_PRESET_FALLBACK

## Name

`CORE_DEFAULT_PRESET_FALLBACK`

## Type

**Boolean** — `true` or `false` (case-insensitive); missing or empty values fall back to the default.

## Category

Module-build configuration, consumed by `ModuleBuilderControllerModule` while building the
core module groups (basic and additional).

## Required when

Optional.

## Default

`false` — an absent or empty variable behaves exactly like `false`.

## Purpose

When `true`, a failed module build inside the core module groups does **not** fail the
group: the controller asks the same builder for its factory-default preset through the
new `LxBuildableInt.buildDefaultPreset()` contract and places that module instead. The
original build failure keeps its `ERROR` logs; the fallback itself always logs a
`WARNING` naming the module key —
`"The module [key] failed to build; fell back to the default preset."` — so a fallback
is never silent. When the preset is unavailable or also fails, a `WARNING`
(`"...default preset is not available."`) is logged and the group still reports the
build failure exactly as before. With `false` (the default) behavior is unchanged.

Rules:

- Applies to **every** module in both core groups — the nine basic modules
  (`debugging-module`, `file-logging-module`, `main-module`, `performance-module`,
  `performance-tuning-module`, `execution-module`, `root-protection-module`,
  `security-module`, `progress-module`) and the three additional modules
  (`vault-module`, `network-module`, `clients-module`). There are **no exclusions**.
- The flag is parsed once per group call from the `environment` argument of
  `buildBasicModules`/`buildAdditionalModules` via `parseBoolean(..., false)`; a parse
  problem falls back to the default (off).
- Only builders that override `buildDefaultPreset()` can fall back — all twelve env
  builders do (each rebuilds against an empty environment, equivalent to the
  `*_IS_CUSTOM=false` path). Builders that do not support presets — for example the
  HTTP client builders — inherit the interface default, which reports an error, so a
  failed build of those simply keeps the original failure.
- Scope: the L0 core module groups built by `ModuleBuilderControllerModule`. The flag
  does not reach upper-layer (`L1`/`L2`) module builds.

Accepted risks — read before enabling:

- **Security-posture downgrades are possible.** Factory defaults can weaken a module:
  `vault-module` defaults to `VAULT_MODULE_USE=false` (Vault secret loading skipped) and
  `network-module` defaults to `NETWORK_MODULE_SSL_ENABLED=false`/`NETWORK_MODULE_MTLS_ENABLED=false` (no mutual-TLS
  client auth). The WARNING log is the only signal that the app booted degraded.
- **`MAIN_MODULE` fallback yields a degraded bootstrap.** The empty-environment
  `MainModule` defaults to `CORE_AUTO_START=false`, so `CoreStarterModule` takes the
  "full bootstrap is disabled" early-success path: the group reports success but
  Phase-2 modules, secrets, and HTTP clients are never built. Under this opt-in flag
  that is survivable-but-degraded — watch for the fallback WARNING.
- Safe defaults verified for the remaining modules (e.g. `security-module` keeps an
  active token configuration, `root-protection-module` keeps `STRICT_PROTECTION`,
  `clients-module` keeps trust-all double-opt-in off).

## Example

```bash
export CORE_DEFAULT_PRESET_FALLBACK=true
```

## Used by

| Class | Method |
|-------|--------|
| `ModuleBuilderControllerModule` | `buildBasicModules`/`buildAdditionalModules` — parses the flag once per group call; `buildRegisteredModules` threads it into `tryPlaceDefaultPreset` |
| `ModuleBuilderControllerModule` | `tryPlaceDefaultPreset` — calls `builder.buildDefaultPreset()`, logs the WARNING, places the preset module on success |
| `LxBuildableInt` | `buildDefaultPreset()` — default method returns an "unsupported" error; the twelve env builders override it |

## Stored in

Not stored — parsed from the environment per group-build call.

## Related variables

- [MAIN_MODULE_CORE_AUTO_START.md](../main/MAIN_MODULE_CORE_AUTO_START.md) — the flag a `MAIN_MODULE` fallback effectively disables
- [MAIN_MODULE_FAILSAFE_MODE.md](../main/MAIN_MODULE_FAILSAFE_MODE.md) — keeps a terminal alive when bootstrap still fails
- [MAIN_MODULE_NEVER_TERMINATE_MODE.md](../main/MAIN_MODULE_NEVER_TERMINATE_MODE.md) — suppresses failure-status shutdowns app-wide
- [README.md](README.md) — module-build variable index
- [../README.md](../README.md) — consolidated configuration reference

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-19
