# DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS

## Name

`DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS`

## Type

**Long** — milliseconds, > 0.

## Category

Clients configuration

## Required when

Required only when `BUILD_DEFAULT_HTTP_CLIENT=true`. Must be greater than zero.

## Default

`5000`

## Purpose

Connect timeout of the default `HttpClient`.

## Example

```bash
export DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS=5000
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsModuleBuilder` | `build()` — via `Parse` |
| `ClientsStatusCommand` | displays in `$ cli-stats` |

## Stored in

`ClientsModule.DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS`

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
