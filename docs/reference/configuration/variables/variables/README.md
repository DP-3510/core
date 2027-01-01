# Variables variables (`VARIABLES_*`)

One file per variable consumed by `VariablesConfigurationsModuleBuilder` —
the shared knob module (`VariablesConfigurationsModule` in
`io.github.dp3510.core.modules`) for the variables and `.conf` configuration
machinery itself: the residency bounds of the static registries
(`VarFileParserRegistry`, `DotConfSpecRegistry`, `DotConfOverlay`) and the
default var-source precedence chain. All variables are optional; an absent
`VariablesConfigurationsModule` reproduces the previously hardcoded constants
exactly (absent-module defaults `32` / `8` / `2` / `args,file,env`).

The canonical index with types, defaults, and validation gates is the
["Variables configuration" section of ../README.md](../README.md); this page
is the directory-level map of the same files. Effective values are printed by
the `$ var-stats` terminal command (`VariablesStatsCommand`), which also
reports the latched `CoreVarBootstrap` var-source/config-file observability
report.

Unlike most sibling knob modules there is **no `*_IS_CUSTOM` switch** — the
builder parses the four `VARIABLES_*` values directly, all-or-nothing: any
invalid non-empty value fails the module build, which fails the Phase-1
bootstrap.

| Variable | Default | File |
|----------|---------|------|
| `VARIABLES_MAX_FILE_PARSERS` | `32` | [VARIABLES_MAX_FILE_PARSERS.md](VARIABLES_MAX_FILE_PARSERS.md) |
| `VARIABLES_MAX_DOTCONF_SPECS` | `8` | [VARIABLES_MAX_DOTCONF_SPECS.md](VARIABLES_MAX_DOTCONF_SPECS.md) |
| `VARIABLES_MAX_SCAN_DEPTH` | `2` | [VARIABLES_MAX_SCAN_DEPTH.md](VARIABLES_MAX_SCAN_DEPTH.md) |
| `VARIABLES_PRECEDENCE_ORDER` | `args,file,env` | [VARIABLES_PRECEDENCE_ORDER.md](VARIABLES_PRECEDENCE_ORDER.md) |

Validation gates: the three `MAX_*` bounds must be `>= 1`;
`VARIABLES_PRECEDENCE_ORDER` must be a comma-separated list of the var sources
`{args,file,env}` — any non-empty subset, highest precedence first, no
duplicates (normalized to lowercase).

The bounds are process-lifetime residency caps resolved at USE time:
registrations and scans that run before the module is built (bootstrap var
resolution, static parser registration) observe the absent-module defaults; a
`$ var-set` + `$ rb-modules` cycle picks up new values for every LATER
registration/scan — the same boot-latched semantics every sibling
configurations module has. `VARIABLES_PRECEDENCE_ORDER` is the exception: it
is consumed by `CoreVarBootstrap` at bootstrap merge time, resolved from the
ACTIVE args/env layers only (a file-layer value cannot steer the merge that
produces it), and the explicit `--config-order` bootstrap directive overrides
it entirely.

**Loaded in:** Phase 1 (always) — built as the `variables-configurations-module`
basic module.

---

**Last verified:** 2.1.0-SNAPSHOT — 2027-01-01
