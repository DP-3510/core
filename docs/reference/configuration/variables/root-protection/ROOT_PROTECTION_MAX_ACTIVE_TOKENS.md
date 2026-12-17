# ROOT_PROTECTION_MAX_ACTIVE_TOKENS

## Name

`ROOT_PROTECTION_MAX_ACTIVE_TOKENS`

## Type

**Integer** — `>= 1`.

## Category

Root protection configuration

## Required when

Optional in Phase 1.

## Default

`8`

## Purpose

Caps the number of simultaneously ACTIVE `registry-unlock` tokens — the token
type that carries `UNLOCK`/`WRITE` privilege for the `core-root` registry. The
limit is enforced atomically inside `TokenManagerModule`'s `TOKEN_LOCK` during
`issueToken`: issuance is rejected with `WARNING` once the count of ACTIVE,
non-expired tokens of the type reaches the cap. Expired records transition to
`EXPIRED` lazily inside the same lock hold, so the count is always computed on
the post-transition state.

The cap applies identically under `STRICT_PROTECTION` and `DYNAMIC_ACCESS`.
`RegistryUnlockTokenTypeModule.getMaxActiveTokens()` resolves it lazily from the
registered `RootProtectionModule`, falling back to `8` when the module is absent
or carries an invalid value.

An invalid non-empty value (`< 1`) fails the root-protection module build, which
fails the Phase-1 bootstrap.

## Example

```bash
export ROOT_PROTECTION_MAX_ACTIVE_TOKENS=4
```

## Used by

| Class | Method |
|-------|--------|
| `RootProtectionModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parseInt()` |
| `RootProtectionModule` | `ROOT_PROTECTION_MAX_ACTIVE_TOKENS` field |
| `RegistryUnlockTokenTypeModule` | `getMaxActiveTokens()` — lazy resolution |
| `TokenManagerModule` | `issueTokenLocked()` — atomic active-count check |

## Stored in

`RootProtectionModule.ROOT_PROTECTION_MAX_ACTIVE_TOKENS` (module key
`root-protection-module`).

## Related variables

- [ROOT_PROTECTION_MODE.md](ROOT_PROTECTION_MODE.md) — protection mode the cap applies under

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-17
