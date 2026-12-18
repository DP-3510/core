# TERMINAL_PROGRESS_IS_CUSTOM

## Name

`TERMINAL_PROGRESS_IS_CUSTOM`

## Type

**Boolean** — `true`/`false`; missing or empty values fall back to the default.

## Category

Progress configuration, terminal rendering (`ProgressModuleBuilder`).

## Required when

Optional.

## Default

`true` — an absent or empty variable behaves exactly like `true`.

## Purpose

Controls whether `ProgressModuleBuilder` parses the module's custom
environment variables (every `TERMINAL_PROGRESS_*` width, column-cap, blink,
and visible-row knob). When set to `false`, every custom variable is
ignored and the module is built with pure defaults — the previous hardcoded
progress-rendering defaults, exactly as if none of them were set. An
invalid non-empty value fails the module build.

## Example

```bash
export TERMINAL_PROGRESS_IS_CUSTOM=false
```

## Used by

| Class | Method |
|-------|--------|
| `ProgressModuleBuilder` | `tryToBuild()` — reads through `LxEnvironmentInt.parseBoolean()`; `false` rebuilds against an empty environment so every module variable falls back to its default |

## Stored in

Not stored — consumed only at build time; the built `ProgressModule` carries the resolved values.

## Related variables

- [TERMINAL_PROGRESS_DEFAULT_WIDTH.md](TERMINAL_PROGRESS_DEFAULT_WIDTH.md) — representative rendering knob
- [README.md](README.md) — progress variable index
- [../README.md](../README.md) — consolidated configuration reference

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-18
