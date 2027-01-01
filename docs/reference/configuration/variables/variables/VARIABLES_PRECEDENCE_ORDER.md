# VARIABLES_PRECEDENCE_ORDER

## Name

`VARIABLES_PRECEDENCE_ORDER`

## Type

**String** — comma-separated list of the var sources `{args,file,env}`,
highest precedence first, no duplicates; normalized to lowercase. Any
non-empty subset is legal (the bootstrap filters the chain to the ACTIVE
sources at resolve time).

## Category

Variables configuration (default var-source precedence chain)

## Required when

Optional in Phase 1.

## Default

`args,file,env`

## Purpose

Supplies the DEFAULT var-source precedence chain used by `CoreVarBootstrap`
when the explicit `--config-order` bootstrap directive is absent: `args`
(bootstrap `--KEY=VALUE` args) on top, then `file` (app `.conf`/file layers),
then `env` (OS environment variables as the fallback layer — env fills only
keys no consumer source set). The canonical default reproduces
`args > file > env`; before this knob the order was hardcoded.

Bootstrap-scope caveat: the knob is resolved from the ACTIVE args/env layers
only — a file-layer value cannot steer the merge that produces it (the same
value is what the latched `VariablesConfigurationsModule` reports for
`$ var-stats`). An explicit `--config-order` directive overrides the var
entirely.

The value is normalized at module build (`normalizePrecedenceOrder`):
whitespace-trimmed, lowercased, duplicates and unknown tokens rejected. An
unset or empty value yields the canonical `args,file,env`; any malformed
value fails the variables-configurations module build, which fails the
Phase-1 bootstrap — and an invalid value also fails `CoreVarBootstrap`
resolution directly when it is read from the active layers.

## Example

```bash
export VARIABLES_PRECEDENCE_ORDER=file,args,env
```

## Used by

| Class | Method |
|-------|--------|
| `VariablesConfigurationsModuleBuilder` | `tryToBuild()` + `normalizePrecedenceOrder()` — reads through `LxVariablesInt.parseString()` |
| `VariablesConfigurationsModule` | `VARIABLES_PRECEDENCE_ORDER` field |
| `CoreVarBootstrap` | `PRECEDENCE_ORDER_VAR` — resolved from the active args/env layers when `--config-order` is absent |

## Stored in

`VariablesConfigurationsModule.VARIABLES_PRECEDENCE_ORDER` (module key
`variables-configurations-module`); readable via
`ModuleManager.getVariablesConfigurations()` and printed by `$ var-stats`.

## Related variables

- [VARIABLES_MAX_FILE_PARSERS.md](VARIABLES_MAX_FILE_PARSERS.md) — var-file parser format bound
- [VARIABLES_MAX_DOTCONF_SPECS.md](VARIABLES_MAX_DOTCONF_SPECS.md) — registered `DotConfSpec` app-spec bound
- [VARIABLES_MAX_SCAN_DEPTH.md](VARIABLES_MAX_SCAN_DEPTH.md) — `.conf` layer subdirectory scan-depth bound

**Last verified:** 2.1.0-SNAPSHOT — 2027-01-01
