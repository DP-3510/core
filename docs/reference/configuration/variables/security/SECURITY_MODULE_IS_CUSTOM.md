# SECURITY_MODULE_IS_CUSTOM

## Name

`SECURITY_MODULE_IS_CUSTOM`

## Type

**Boolean** — `true`/`false`; missing or empty values fall back to the default.

## Category

Security configuration (token infrastructure, `SecurityModuleBuilder`).

## Required when

Optional.

## Default

`true` — an absent or empty variable behaves exactly like `true`.

## Purpose

Controls whether `SecurityModuleBuilder` parses the module's custom
environment variables (`SECURITY_TOKEN_SECRET_LENGTH_CHARS` and
`SECURITY_TOKEN_ID_GENERATION_ATTEMPTS`). When set to `false`, every custom
variable is ignored and the module is built with pure defaults — the
previous hardcoded token-infrastructure defaults, exactly as if none of
them were set. An invalid non-empty value fails the module build.

## Example

```bash
export SECURITY_MODULE_IS_CUSTOM=false
```

## Used by

| Class | Method |
|-------|--------|
| `SecurityModuleBuilder` | `tryToBuild()` — reads through `LxEnvironmentInt.parseBoolean()`; `false` rebuilds against an empty environment so every module variable falls back to its default |

## Stored in

Not stored — consumed only at build time; the built `SecurityModule` carries the resolved values.

## Related variables

- [SECURITY_TOKEN_SECRET_LENGTH_CHARS.md](SECURITY_TOKEN_SECRET_LENGTH_CHARS.md) — manager-default secret length
- [README.md](README.md) — security variable index
- [../README.md](../README.md) — consolidated configuration reference

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-18
