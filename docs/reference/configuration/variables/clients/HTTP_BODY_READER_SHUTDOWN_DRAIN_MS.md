# HTTP_BODY_READER_SHUTDOWN_DRAIN_MS

## Name

`HTTP_BODY_READER_SHUTDOWN_DRAIN_MS`

## Type

**Long** — non-negative integer (`>= 0`).

## Category

Clients configuration

## Required when

Optional.

## Default

`5000`

## Purpose

Bounded drain budget in milliseconds awaited when
`NetworkRequestSenderModule.stop()` shuts the shared body-reader executor
down during the shutdown teardown walk — added by lifecycle-hardening b-03.

On `stop()` the sender calls `executor.shutdown()` and waits up to this
budget for in-flight streaming-body readers to finish; on timeout it calls
`shutdownNow()` (interrupting the daemon readers) followed by a short
second await. An interrupted mid-read stream surfaces as a `[body-read]`
failure to its sender's caller — acceptable at shutdown and reported as a
WARNING, never silent.

Values `<= 0` (including the unset-module `0` placeholder) fall back to the
`5000` ms framework default at stop time, matching the sibling
`HTTP_BODY_READER_*` knob resolution contract.

## Example

```bash
export HTTP_BODY_READER_SHUTDOWN_DRAIN_MS=10000
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsModuleBuilder` | `build()` — via `LxEnvironmentInt.parseLong()` |
| `NetworkRequestSenderModule` | `stop()` — `resolveBodyReaderShutdownDrainMillis()` → `awaitTermination()` |

## Stored in

`ClientsModule.HTTP_BODY_READER_SHUTDOWN_DRAIN_MS`

## Related variables

- [HTTP_BODY_READER_POOL_SIZE.md](HTTP_BODY_READER_POOL_SIZE.md) — reader pool size
- [HTTP_BODY_READER_QUEUE_CAPACITY.md](HTTP_BODY_READER_QUEUE_CAPACITY.md) — queue bound
- [HTTP_BODY_READER_WAIT_ENABLED.md](HTTP_BODY_READER_WAIT_ENABLED.md) — opt-in backpressure switch
- [HTTP_BODY_READER_WAIT_MILLIS.md](HTTP_BODY_READER_WAIT_MILLIS.md) — backpressure wait budget

**Last verified:** 2.0.0 — 2026-12-23
