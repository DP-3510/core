# VARIABLES_MAX_DOTCONF_SPECS

## Name

`VARIABLES_MAX_DOTCONF_SPECS`

## Type

**Integer** — `>= 1`.

## Category

Variables configuration (`.conf`/file machinery residency bounds)

## Required when

Optional in Phase 1.

## Default

`8`

## Purpose

Caps the number of registered `DotConfSpec` app specs in `DotConfSpecRegistry`
— the manifest-driven `.conf` file-layer declarations an application registers
to claim its own config-file namespaces. The bound is a process-lifetime
residency cap resolved at USE time: registrations that run before the
`VariablesConfigurationsModule` is built observe the absent-module default
(`8`, the previously hardcoded `MAX_DOTCONF_SPECS` constant), and a
`$ var-set` + `$ rb-modules` cycle applies the new bound to every LATER registration.

An invalid non-empty value (`< 1`) fails the variables-configurations module
build, which fails the Phase-1 bootstrap.

## Example

```bash
export VARIABLES_MAX_DOTCONF_SPECS=16
```

## Used by

| Class | Method |
|-------|--------|
| `VariablesConfigurationsModuleBuilder` | `tryToBuild()` — reads through `LxVariablesInt.parseInt()`, validates `>= 1` |
| `VariablesConfigurationsModule` | `VARIABLES_MAX_DOTCONF_SPECS` field |
| `DotConfSpecRegistry` | lazy resolution via `ModuleManager.getVariablesConfigurations()` at registration time |

## Stored in

`VariablesConfigurationsModule.VARIABLES_MAX_DOTCONF_SPECS` (module key
`variables-configurations-module`); readable via
`ModuleManager.getVariablesConfigurations()` and printed by `$ var-stats`.

## Related variables

- [VARIABLES_MAX_FILE_PARSERS.md](VARIABLES_MAX_FILE_PARSERS.md) — var-file parser format bound
- [VARIABLES_MAX_SCAN_DEPTH.md](VARIABLES_MAX_SCAN_DEPTH.md) — `.conf` layer subdirectory scan-depth bound
- [VARIABLES_PRECEDENCE_ORDER.md](VARIABLES_PRECEDENCE_ORDER.md) — default var-source precedence chain

**Last verified:** 2.1.0-SNAPSHOT — 2027-01-01
