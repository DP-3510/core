# HTTP_REQUESTS_TIME_OUT_MS

## Name

`HTTP_REQUESTS_TIME_OUT_MS`

## Type

**Long** — milliseconds, greater than 0.

## Category

Clients configuration

## Required when

Optional in Phase 2. Must be greater than zero.

## Default

`30000`

## Purpose

Default request timeout for `NetworkRequestSenderModule.trySend(request, bodyHandler)` (the
`LxNetworkClientInt` contract, accessed via `ModuleManager.getNetworkClient()`) — the overload
without an explicit timeout reads it from
`ModuleManager.getClientsModule().HTTP_REQUESTS_TIME_OUT_MS`. It covers the response
headers (request timeout) and the full response future, including stream body buffering.

## Example

```bash
export HTTP_REQUESTS_TIME_OUT_MS=30000
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsModuleBuilder` | `build()` — through `LxEnvironmentInt.parseLong()` |
| `NetworkRequestSenderModule` | `trySend(request, bodyHandler)` |
| `ClientsStatusCommand` | displays in `$ cli-stats` |

## Stored in

`ClientsModule.HTTP_REQUESTS_TIME_OUT_MS`

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
