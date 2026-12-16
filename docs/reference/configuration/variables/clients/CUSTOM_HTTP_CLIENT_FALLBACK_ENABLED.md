# CUSTOM_HTTP_CLIENT_FALLBACK_ENABLED

## Name

`CUSTOM_HTTP_CLIENT_FALLBACK_ENABLED`

## Type

**Boolean** — `true` or `false` (case-insensitive).

## Category

Clients configuration

## Required when

Optional in Phase 2.

## Default

`true`

## Purpose

Whether the custom `HttpClient` (`ModuleManager.getCustomHttpClient()`) is included in
the ordered fallback chain used by `NetworkSecretsLoaderModule.fetchSecrets` when
loading remote Vault secrets. The chain order is custom → default → trust-every-one;
disabling an entry removes only that client from the chain — the remaining clients
are still tried in order. When every enabled client fails, the load fails with a
clean error. Set to `false` to exclude the custom client from remote-secret fetches
(for example when it targets a different trust domain than the Vault server). The
trust-every-one entry is a separate opt-in flag — see
[TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED.md](TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED.md).

## Example

```bash
export CUSTOM_HTTP_CLIENT_FALLBACK_ENABLED=false
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsModuleBuilder` | `build()` — via `LxEnvironmentInt.parseBoolean()` |
| `NetworkSecretsLoaderModule` | `fetchSecrets()` — gates the custom client entry in the fallback chain |

## Stored in

`ClientsModule.CUSTOM_HTTP_CLIENT_FALLBACK_ENABLED`

## Related variables

- [BUILD_CUSTOM_HTTP_CLIENT.md](BUILD_CUSTOM_HTTP_CLIENT.md) — whether the custom client is built at all
- [DEFAULT_HTTP_CLIENT_FALLBACK_ENABLED.md](DEFAULT_HTTP_CLIENT_FALLBACK_ENABLED.md)
- [TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED.md](TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
