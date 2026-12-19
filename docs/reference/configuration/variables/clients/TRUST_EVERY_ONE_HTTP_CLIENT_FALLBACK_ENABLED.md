# TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED

## Name

`TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED`

## Type

**Boolean** — `true` or `false` (case-insensitive).

## Category

Clients configuration

## Required when

Optional in Phase 2. Defaults to `false` — the insecure trust-everything client is
never used as a Vault fallback unless this variable is explicitly set to `true`.

## Default

`false` (secure default — opt-in)

## Purpose

Whether the trust-everything `HttpClient` (`ModuleManager.getTrustEveryOneHttpClient()`)
is included in the ordered fallback chain used by
`NetworkSecretsLoaderModule.fetchSecrets` when loading remote Vault secrets. The
chain order is custom → default → trust-every-one; disabling an entry removes only
that client from the chain — the remaining clients are still tried in order. When
every enabled client fails, the load fails with a clean error. A successful fetch
through this client still emits the `SECURITY` log noting the insecure fallback was
used.

Because this client accepts any certificate from any host (chain and hostname/SAN
verification are both bypassed), the fallback is disabled
by default: an unconfigured deployment (missing `CLIENTS_MODULE` or a module built
without environment variables) applies the same secure defaults — custom and default
clients stay enabled, trust-every-one is excluded. Set the variable to `true` only on
trusted networks where the insecure fallback is genuinely required.

## Example

```bash
export TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED=true
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsModuleBuilder` | `build()` — via `LxEnvironmentInt.parseBoolean()` |
| `NetworkSecretsLoaderModule` | `fetchSecrets()` — gates the trust-every-one client entry in the fallback chain |

## Stored in

`ClientsModule.TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED`

## Related variables

- [BUILD_TRUST_EVERY_ONE_HTTP_CLIENT.md](BUILD_TRUST_EVERY_ONE_HTTP_CLIENT.md) — whether the trust-everything client is built at all
- [CUSTOM_HTTP_CLIENT_FALLBACK_ENABLED.md](CUSTOM_HTTP_CLIENT_FALLBACK_ENABLED.md)
- [DEFAULT_HTTP_CLIENT_FALLBACK_ENABLED.md](DEFAULT_HTTP_CLIENT_FALLBACK_ENABLED.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-19
