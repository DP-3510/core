# ROOT_PROTECTION_MODE

## Name

`ROOT_PROTECTION_MODE`

## Type

**String** — a `RootProtectionMode` name: `STRICT_PROTECTION` or `DYNAMIC_ACCESS`
(matched case-insensitively, stored normalized).

## Category

Root protection configuration

## Required when

Optional in Phase 1.

## Default

`STRICT_PROTECTION`

## Purpose

Selects the root-protection mode of the `core-root` registry. The value is read
by `RootProtectionModuleBuilder` into `RootProtectionModule.ROOT_PROTECTION_MODE`,
and `RegistryBootstrapModule.completeBootstrap()` latches it through
`RegistryManagerModule.selectProtectionMode` — the single selection point both
`CoreStarterModule` close sites funnel through.

The mode is fixed once selected: re-selection with the same mode is idempotent
(a failed bootstrap retry stays safe), a different mode is rejected, and no
selection is possible after the bootstrap phase reaches `COMPLETED`.

Both modes keep token presentation mandatory for every root mutation; they
differ only in the token **issuance** policy (`isRootTokenIssuancePermitted`):

- `STRICT_PROTECTION` — root unlock tokens can be issued only while the
  bootstrap phase is `IN_PROGRESS`; after bootstrap completion no new root
  tokens are issued (fail-safe default).
- `DYNAMIC_ACCESS` — issuance stays available after `COMPLETED` under the same
  centralized issuance path and the same active-token limit.

An invalid non-empty value fails the root-protection module build, which fails
the Phase-1 bootstrap.

## Example

```bash
export ROOT_PROTECTION_MODE=DYNAMIC_ACCESS
```

## Used by

| Class | Method |
|-------|--------|
| `RootProtectionModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parseString()`, validates via `RootProtectionMode.valueOf` |
| `RootProtectionModule` | `ROOT_PROTECTION_MODE` field |
| `RegistryBootstrapModule` | `resolveProtectionMode()` — latch at `completeBootstrap()` |
| `RegistryManagerModule` | `selectProtectionMode()` / `isRootTokenIssuancePermitted()` |

## Stored in

`RootProtectionModule.ROOT_PROTECTION_MODE` (module key `root-protection-module`);
the latched runtime value is readable via `LxRegistryManagerInt.getProtectionMode()`.

## Related variables

- [ROOT_PROTECTION_MAX_ACTIVE_TOKENS.md](ROOT_PROTECTION_MAX_ACTIVE_TOKENS.md) — active-token cap under both modes

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-17
