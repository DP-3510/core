# Root protection variables (`ROOT_PROTECTION_*`)

One file per environment variable consumed by `RootProtectionModuleBuilder` —
process-wide settings for the `core-root` registry protection domain: the
protection mode latched at bootstrap close and the active root-token cap.
All variables are optional.

The canonical index with types, defaults, and validation gates is the
[consolidated configuration reference](../../README.md); the
per-variable directory index is [../README.md](../README.md). Behavior owner:
[../../../core/universal-registry.md](../../../../core/universal-registry.md)
(root privilege, protection-mode latch, issuance gate).

Controls the root-protection mode (`STRICT_PROTECTION` fail-safe default or
`DYNAMIC_ACCESS`) selected once inside `RegistryBootstrapModule.completeBootstrap()`
and the maximum number of simultaneously active `registry-unlock` tokens enforced
by the token infrastructure under both modes.

| Variable | Default | File |
|----------|---------|------|
| `ROOT_PROTECTION_IS_CUSTOM` | `true` | [ROOT_PROTECTION_IS_CUSTOM.md](ROOT_PROTECTION_IS_CUSTOM.md) |
| `ROOT_PROTECTION_MODE` | `STRICT_PROTECTION` | [ROOT_PROTECTION_MODE.md](ROOT_PROTECTION_MODE.md) |
| `ROOT_PROTECTION_MAX_ACTIVE_TOKENS` | `8` | [ROOT_PROTECTION_MAX_ACTIVE_TOKENS.md](ROOT_PROTECTION_MAX_ACTIVE_TOKENS.md) |

Validation gates: `ROOT_PROTECTION_MODE` must resolve to a `RootProtectionMode`
name (case-insensitive); `ROOT_PROTECTION_MAX_ACTIVE_TOKENS` must be `>= 1`.
An absent `RootProtectionModule` (bare/test bootstrap) resolves to the
`STRICT_PROTECTION` default with the default limit.

**Loaded in:** Phase 1 (always) — built as the `root-protection-module` basic
module before either `completeBootstrap()` call site.

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-17
