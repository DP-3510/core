# MODULE_BUILDING_IS_CUSTOM

## Name

`MODULE_BUILDING_IS_CUSTOM`

## Type

**Boolean** — `true`/`false` (parsed via `LxEnvironmentInt.parseBoolean`).

## Category

Module-build configuration (`ModuleBuildingModule`) — module-level switch.

## Required when

Optional.

## Default

`true`

## Purpose

Module-level switch for `ModuleBuildingModule`, the tiny configuration module
that carries the `CORE_DEFAULT_PRESET_FALLBACK` flag consumed by
`ModuleBuilderControllerModule` before each core-group build loop. Setting
`MODULE_BUILDING_IS_CUSTOM=false` ignores every custom variable of this module
and rebuilds it against an empty environment — i.e. pure defaults, which means
`CORE_DEFAULT_PRESET_FALLBACK=false` (preset fallback disabled).

An unparseable value fails the module build (`ERROR` result); `false` never
fails — it recurses once into the default-preset build.

## Example

```bash
export MODULE_BUILDING_IS_CUSTOM=false   # force pure defaults
```

## Used by

| Class | Method |
|-------|--------|
| `ModuleBuildingModuleBuilder` | `tryToBuild()` — reads through `LxEnvironmentInt.parseBoolean()`; `false` rebuilds via `EnvironmentModule.of(Map.of())` |
| `ModuleBuilderControllerModule` | pre-step before the core-group build loop consults `ModuleBuildingModule` for the preset-fallback flag |

## Stored in

`ModuleBuildingModule` (the `CORE_DEFAULT_PRESET_FALLBACK` flag it carries).

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-22
