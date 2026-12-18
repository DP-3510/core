# SECURITY_TOKEN_ID_GENERATION_ATTEMPTS

## Name

`SECURITY_TOKEN_ID_GENERATION_ATTEMPTS`

## Type

**Integer** — `>= 1`.

## Category

Security configuration (token infrastructure)

## Required when

Optional in Phase 1.

## Default

`16`

## Purpose

Sets the collision-retry budget for public token id generation during
`TokenManagerModule.issueToken`. `generateUniqueTokenIdLocked` retries id
generation up to this many attempts before rejecting issuance with
`id-generation-failed`.

The value is resolved lazily, lock-free, once per `issueToken` call:
`TokenManagerModule.resolveTokenIdGenerationAttempts()` reads the latched
`SecurityModule` and carries the result inside the `IssuancePlan` into the
atomic `TOKEN_LOCK` section, so the locked issuance path never touches the
module registry. An absent `SecurityModule` (bare/test bootstrap), a failed
lookup, or a non-positive value reproduces the built-in
`TOKEN_ID_GENERATION_ATTEMPTS` (`16`) fail-safe.

An invalid non-empty value (`< 1`) fails the security module build, which
fails the Phase-1 bootstrap.

## Example

```bash
export SECURITY_TOKEN_ID_GENERATION_ATTEMPTS=32
```

## Used by

| Class | Method |
|-------|--------|
| `SecurityModuleBuilder` | `tryToBuild()` — reads through `LxEnvironmentInt.parseInt()`, validates `>= 1` |
| `SecurityModule` | `SECURITY_TOKEN_ID_GENERATION_ATTEMPTS` field |
| `TokenManagerModule` | `resolveTokenIdGenerationAttempts()` — lazy resolution; `IssuancePlan.ID_GENERATION_ATTEMPTS` → `generateUniqueTokenIdLocked()` retry budget |

## Stored in

`SecurityModule.SECURITY_TOKEN_ID_GENERATION_ATTEMPTS` (module key
`security-module`); readable via `ModuleManager.getModule(SecurityModule.class)`.

## Related variables

- [SECURITY_TOKEN_SECRET_LENGTH_CHARS.md](SECURITY_TOKEN_SECRET_LENGTH_CHARS.md) — manager-default token secret length

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-18
