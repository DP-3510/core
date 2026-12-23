# Module-build variables

Cross-module build controls consumed by `ModuleBuilderControllerModule` while it
builds the core module groups — not tied to a single `*ModuleBuilder` — plus the
`MODULE_BUILDING_IS_CUSTOM` module-level switch of `ModuleBuildingModule` itself.
All variables are optional; missing values fall back to the documented defaults.

The canonical index with types, defaults, and validation gates is the
["Module build configuration" section of ../README.md](../README.md); this page is
the directory-level map of the same files.

| Variable | Default | File |
|----------|---------|------|
| `CORE_DEFAULT_PRESET_FALLBACK` | `false` | [CORE_DEFAULT_PRESET_FALLBACK.md](CORE_DEFAULT_PRESET_FALLBACK.md) |
| `MODULE_BUILDING_IS_CUSTOM` | `true` | [MODULE_BUILDING_IS_CUSTOM.md](MODULE_BUILDING_IS_CUSTOM.md) |

**Loaded in:** Phase 1 and Phase 2 — parsed once per `buildBasicModules` /
`buildAdditionalModules` group call.
