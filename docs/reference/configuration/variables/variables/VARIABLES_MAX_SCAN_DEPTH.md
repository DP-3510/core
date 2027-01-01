# VARIABLES_MAX_SCAN_DEPTH

## Name

`VARIABLES_MAX_SCAN_DEPTH`

## Type

**Integer** — `>= 1`.

## Category

Variables configuration (`.conf`/file machinery residency bounds)

## Required when

Optional in Phase 1.

## Default

`2`

## Purpose

Bounds the `.conf` layer subdirectory scan depth in `DotConfOverlay` — how
deep below each spec's resolved shipped/overlay directories the scanner
descends when collecting `.conf` files. The bound is a process-lifetime
residency cap resolved at USE time: scans that run before the
`VariablesConfigurationsModule` is built observe the absent-module default
(`2`, the previously hardcoded `MAX_SCAN_DEPTH` constant), and a
`$ var-set` + `$ rb-modules` cycle applies the new bound to every LATER scan.

An invalid non-empty value (`< 1`) fails the variables-configurations module
build, which fails the Phase-1 bootstrap.

## Example

```bash
export VARIABLES_MAX_SCAN_DEPTH=4
```

## Used by

| Class | Method |
|-------|--------|
| `VariablesConfigurationsModuleBuilder` | `tryToBuild()` — reads through `LxVariablesInt.parseInt()`, validates `>= 1` |
| `VariablesConfigurationsModule` | `VARIABLES_MAX_SCAN_DEPTH` field |
| `DotConfOverlay` | lazy resolution via `ModuleManager.getVariablesConfigurations()` at scan time |

## Stored in

`VariablesConfigurationsModule.VARIABLES_MAX_SCAN_DEPTH` (module key
`variables-configurations-module`); readable via
`ModuleManager.getVariablesConfigurations()` and printed by `$ var-stats`.

## Related variables

- [VARIABLES_MAX_FILE_PARSERS.md](VARIABLES_MAX_FILE_PARSERS.md) — var-file parser format bound
- [VARIABLES_MAX_DOTCONF_SPECS.md](VARIABLES_MAX_DOTCONF_SPECS.md) — registered `DotConfSpec` app-spec bound
- [VARIABLES_PRECEDENCE_ORDER.md](VARIABLES_PRECEDENCE_ORDER.md) — default var-source precedence chain

**Last verified:** 2.1.0-SNAPSHOT — 2027-01-01
