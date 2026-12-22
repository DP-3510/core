# CUSTOM_HTTP_CLIENT_TLS_VERSION

## Name

`CUSTOM_HTTP_CLIENT_TLS_VERSION`

## Type

**String** — a protocol name the JVM accepts, e.g. `TLSv1.3`.

## Category

Clients configuration

## Required when

Required only when `BUILD_CUSTOM_HTTP_CLIENT=true`. Supported values: `TLSv1.2`, `TLSv1.3`.

## Default

`TLSv1.3`

## Purpose

Parsed, stored and shown by `$ cli-stats`, but **not consumed** by any builder — the custom
mTLS client takes its protocols from network `NETWORK_MODULE_TLS_VERSION`. Still mandatory: omitting it
discards the whole `ClientsModule` module (see [known-issues](../../../../operations/known-issues.md)).

## Example

```bash
export CUSTOM_HTTP_CLIENT_TLS_VERSION=TLSv1.3
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsModuleBuilder` | `build()` — through `LxEnvironmentInt.parseString()` |
| `ClientsStatusCommand` | displays in `$ cli-stats` |

## Stored in

`ClientsModule.CUSTOM_HTTP_CLIENT_TLS_VERSION`

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
