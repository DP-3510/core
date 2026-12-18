# Security variables (`SECURITY_*`)

One file per environment variable consumed by `SecurityModuleBuilder` —
process-wide settings for the core token infrastructure: the manager-default
token secret length and the token-id collision-retry budget. All variables are
optional; an absent `SecurityModule` (bare/test bootstrap) reproduces the
previous hardcoded defaults exactly.

The canonical index with types, defaults, and validation gates is the
[consolidated configuration reference](../../README.md); the
per-variable directory index is [../README.md](../README.md). Consumers:
`TokenSecretModule.resolveDefaultSecretLengthChars()` and
`TokenManagerModule`'s lock-free issuance phase.

Controls the fallback secret length used when a registered
`LxTokenTypeInt` reports a non-positive `getSecretLengthChars()`, and the
collision-retry budget for public token id generation during `issueToken`.

| Variable | Default | File |
|----------|---------|------|
| `SECURITY_MODULE_IS_CUSTOM` | `true` | [SECURITY_MODULE_IS_CUSTOM.md](SECURITY_MODULE_IS_CUSTOM.md) |
| `SECURITY_TOKEN_SECRET_LENGTH_CHARS` | `32` | [SECURITY_TOKEN_SECRET_LENGTH_CHARS.md](SECURITY_TOKEN_SECRET_LENGTH_CHARS.md) |
| `SECURITY_TOKEN_ID_GENERATION_ATTEMPTS` | `16` | [SECURITY_TOKEN_ID_GENERATION_ATTEMPTS.md](SECURITY_TOKEN_ID_GENERATION_ATTEMPTS.md) |

Validation gates: `SECURITY_TOKEN_SECRET_LENGTH_CHARS` must be `>= 16`;
`SECURITY_TOKEN_ID_GENERATION_ATTEMPTS` must be `>= 1`. Invalid non-empty
values fail the security module build, which fails the Phase-1 bootstrap.

**Loaded in:** Phase 1 (always) — built as the `security-module` basic module.

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-18
