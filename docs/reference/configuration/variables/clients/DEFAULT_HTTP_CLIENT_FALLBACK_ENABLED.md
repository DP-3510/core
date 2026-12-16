# DEFAULT_HTTP_CLIENT_FALLBACK_ENABLED

## Name

`DEFAULT_HTTP_CLIENT_FALLBACK_ENABLED`

## Type

**Boolean** — `true` or `false` (case-insensitive).

## Category

Clients configuration

## Required when

Optional in Phase 2.

## Default

`true`

## Purpose

Whether the default `HttpClient` (`ModuleManager.getDefaultHttpClient()`) is included
in the ordered fallback chain used by `NetworkSecretsLoaderModule.fetchSecrets` when
loading remote Vault secrets. The chain order is custom → default → trust-every-one;
disabling an entry removes only that client from the chain — the remaining clients
are still tried in order. When every enabled client fails, the load fails with a
clean error. The trust-every-one entry is a separate opt-in flag — see
[TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED.md](TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED.md).

## Example

```bash
export DEFAULT_HTTP_CLIENT_FALLBACK_ENABLED=false
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsModuleBuilder` | `build()` — via `LxEnvironmentInt.parseBoolean()` |
| `NetworkSecretsLoaderModule` | `fetchSecrets()` — gates the default client entry in the fallback chain |

## Stored in

`ClientsModule.DEFAULT_HTTP_CLIENT_FALLBACK_ENABLED`

## Related variables

- [BUILD_DEFAULT_HTTP_CLIENT.md](BUILD_DEFAULT_HTTP_CLIENT.md) — whether the default client is built at all
- [CUSTOM_HTTP_CLIENT_FALLBACK_ENABLED.md](CUSTOM_HTTP_CLIENT_FALLBACK_ENABLED.md)
- [TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED.md](TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
