# TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE

## Name

`TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE`

## Type

**Boolean** — `true` or `false` (case-insensitive).

## Category

Clients configuration

## Required when

Optional in Phase 2. Second explicit opt-in required on top of
`BUILD_TRUST_EVERY_ONE_HTTP_CLIENT=true` before the trust-everything client may be
built. Core has no production-environment indicator, so the build refuses in every
environment unless **both** flags are `true`.

## Default

`false` (secure default — the trust-all build is refused without it)

## Purpose

`TrustEveryOneHttpClientBuilder` builds an `HttpClient` that disables certificate
and hostname verification — implemented as `TrustEveryOneHttpClientImpl`, an
OkHttp-backed `java.net.http.HttpClient` adapter (`tools/network`) whose
trust-all `X509TrustManager` and always-true `HostnameVerifier` bypass **both**
checks (the stock JDK client always enforced SAN/hostname verification, so the
previous build was never actually trust-all). Because a single flag is too easy
to enable by accident,
the build is a double opt-in: `BUILD_TRUST_EVERY_ONE_HTTP_CLIENT=true` alone is not
sufficient — `TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE=true` must also be set. When the
override is missing, the builder returns a `SECURITY` error explaining that both
environment variables are required.

Set it only for controlled local development or tightly isolated networks. It must
never be enabled in production; prefer adding a custom Vault CA/certificate to the
truststore instead.

## Example

```bash
export BUILD_TRUST_EVERY_ONE_HTTP_CLIENT=true
export TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE=true
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsModuleBuilder` | `build()` — via `LxEnvironmentInt.parseBoolean()` |
| `TrustEveryOneHttpClientBuilder` | `build()` — refuses the insecure build unless this flag is `true` |

## Stored in

`ClientsModule.TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE`

## Related variables

- [BUILD_TRUST_EVERY_ONE_HTTP_CLIENT.md](BUILD_TRUST_EVERY_ONE_HTTP_CLIENT.md) — first opt-in flag that enables the trust-everything client
- [TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED.md](TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED.md) — opt-in inclusion of the client in the Vault fallback chain

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-19
