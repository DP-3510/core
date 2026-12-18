# CLIENTS_MODULE_IS_CUSTOM

## Name

`CLIENTS_MODULE_IS_CUSTOM`

## Type

**Boolean** — `true`/`false`; missing or empty values fall back to the default.

## Category

Clients configuration (`ClientsModuleBuilder`).

## Required when

Optional.

## Default

`true` — an absent or empty variable behaves exactly like `true`.

## Purpose

Controls whether `ClientsModuleBuilder` parses the module's custom
environment variables (every `BUILD_*_HTTP_CLIENT`, per-client TLS/timeout/
fallback knob, `HTTP_REQUESTS_*` timeout and retry knob,
`HTTP_RESPONSE_*_MAX_BODY_BYTES` budget, and `HTTP_BODY_READER_*` pool knob).
When set to `false`, every custom variable is ignored and the module is
built with pure defaults — the same result as bootstrapping with none of
them set. An invalid non-empty value fails the module build.

## Example

```bash
export CLIENTS_MODULE_IS_CUSTOM=false
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsModuleBuilder` | `tryToBuild()` — reads through `LxEnvironmentInt.parseBoolean()`; `false` rebuilds against an empty environment so every module variable falls back to its default |

## Stored in

Not stored — consumed only at build time; the built `ClientsModule` carries the resolved values.

## Related variables

- [BUILD_DEFAULT_HTTP_CLIENT.md](BUILD_DEFAULT_HTTP_CLIENT.md) — representative client-build toggle
- [README.md](README.md) — clients variable index
- [../README.md](../README.md) — consolidated configuration reference

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-18
