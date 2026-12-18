# FILE_LOGGING_IS_CUSTOM

## Name

`FILE_LOGGING_IS_CUSTOM`

## Type

**Boolean** — `true`/`false`; missing or empty values fall back to the default.

## Category

File-logging configuration (`FileLoggingModuleBuilder`).

## Required when

Optional.

## Default

`true` — an absent or empty variable behaves exactly like `true`.

## Purpose

Controls whether `FileLoggingModuleBuilder` parses the module's custom
environment variables (`FILE_LOGGING_ENABLED`, `FILE_LOGGING_BASE_DIRECTORY`,
file names, output toggles, task-log and terminal-capture knobs). When set to
`false`, every custom variable is ignored and the module is built with pure
defaults — file logging stays disabled, exactly as if none of them were set.
An invalid non-empty value fails the module build.

## Example

```bash
export FILE_LOGGING_IS_CUSTOM=false
```

## Used by

| Class | Method |
|-------|--------|
| `FileLoggingModuleBuilder` | `tryToBuild()` — reads through `LxEnvironmentInt.parseBoolean()`; `false` rebuilds against an empty environment so every module variable falls back to its default |

## Stored in

Not stored — consumed only at build time; the built `FileLoggingModule` carries the resolved values.

## Related variables

- [FILE_LOGGING_ENABLED.md](FILE_LOGGING_ENABLED.md) — master switch for persistent file logging
- [README.md](README.md) — file-logging variable index
- [../README.md](../README.md) — consolidated configuration reference

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-18
