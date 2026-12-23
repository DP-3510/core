# BUILD_DEFAULT_HTTP_CLIENT

## Name

`BUILD_DEFAULT_HTTP_CLIENT`

## Type

**Boolean** — `true` or `false` (case-insensitive).

## Category

Clients configuration

## Required when

Optional in Phase 2.

## Default

`true`

## Purpose

Whether the standard secure `HttpClient` (OkHttp transport, platform trust material, no custom TLS settings) is built.

## Example

```bash
export BUILD_DEFAULT_HTTP_CLIENT=true
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsModuleBuilder` | `build()` — via `LxEnvironmentInt.parseBoolean()` |
| `ClientsStatusCommand` | displays in `$ cli-stats` |

## Stored in

`ClientsModule.BUILD_DEFAULT_HTTP_CLIENT`

**Last verified:** 2.0.0 — 2026-12-23
