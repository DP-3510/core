# SECURITY_TOKEN_SECRET_LENGTH_CHARS

## Name

`SECURITY_TOKEN_SECRET_LENGTH_CHARS`

## Type

**Integer** — `>= 16`.

## Category

Security configuration (token infrastructure)

## Required when

Optional in Phase 1.

## Default

`32`

## Purpose

Sets the manager-default token secret length in characters. When a registered
`LxTokenTypeInt` reports a non-positive `getSecretLengthChars()`,
`TokenManagerModule.issueToken` falls back to this value instead of the
historical hardcoded `32`.

The value is resolved lazily, lock-free, once per `issueToken` call:
`TokenSecretModule.resolveDefaultSecretLengthChars()` reads the latched
`SecurityModule` through `ModuleManager.getModule(SecurityModule.class)` and
carries the result inside the `IssuancePlan` into the atomic `TOKEN_LOCK`
section, so the locked issuance path never touches the module registry. An
absent `SecurityModule` (bare/test bootstrap) or a failed lookup reproduces
the built-in `DEFAULT_SECRET_LENGTH_CHARS` (`32`) fail-safe. The same
fail-safe applies when the resolved value is not positive.

An invalid non-empty value (`< 16`) fails the security module build, which
fails the Phase-1 bootstrap.

## Example

```bash
export SECURITY_TOKEN_SECRET_LENGTH_CHARS=48
```

## Used by

| Class | Method |
|-------|--------|
| `SecurityModuleBuilder` | `tryToBuild()` — reads through `LxEnvironmentInt.parseInt()`, validates `>= 16` |
| `SecurityModule` | `SECURITY_TOKEN_SECRET_LENGTH_CHARS` field |
| `TokenSecretModule` | `resolveDefaultSecretLengthChars()` — lazy resolution |
| `TokenManagerModule` | `IssuancePlan.DEFAULT_SECRET_LENGTH_CHARS` → `issueTokenLocked()` secret generation fallback |

## Stored in

`SecurityModule.SECURITY_TOKEN_SECRET_LENGTH_CHARS` (module key
`security-module`); readable via `ModuleManager.getModule(SecurityModule.class)`.

## Related variables

- [SECURITY_TOKEN_ID_GENERATION_ATTEMPTS.md](SECURITY_TOKEN_ID_GENERATION_ATTEMPTS.md) — token-id collision-retry budget

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-18
