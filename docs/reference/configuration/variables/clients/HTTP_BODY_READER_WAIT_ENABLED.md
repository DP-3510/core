# HTTP_BODY_READER_WAIT_ENABLED

## Name

`HTTP_BODY_READER_WAIT_ENABLED`

## Type

**Boolean** — `true` or `false`.

## Category

Clients configuration

## Required when

Optional.

## Default

`false`

## Purpose

Opt-in bounded backpressure for the shared streaming-body reader executor
(added by audit F-28). When `false` (default), a send whose body-reader task
cannot be queued immediately — pool saturated and
`HTTP_BODY_READER_QUEUE_CAPACITY` queue slots full — is rejected at
`[body-read]` with a WARNING result (`body-reader-queue-full`).

When `true`, the send first waits up to `HTTP_BODY_READER_WAIT_MILLIS` for a
queue slot to free up; only after the wait expires is it rejected with the
same WARNING result. The wait is bounded, so a saturated queue delays but
never hangs the caller.

## Example

```bash
export HTTP_BODY_READER_WAIT_ENABLED=true
export HTTP_BODY_READER_WAIT_MILLIS=500
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsModuleBuilder` | `build()` — via `LxEnvironmentInt.parseBoolean()` |
| `NetworkRequestSenderModule` | `readStreamBody()` — bounded `Semaphore.tryAcquire()` before submit |

## Stored in

`ClientsModule.HTTP_BODY_READER_WAIT_ENABLED`

## Related variables

- [HTTP_BODY_READER_QUEUE_CAPACITY.md](HTTP_BODY_READER_QUEUE_CAPACITY.md) — queue bound the wait applies to
- [HTTP_BODY_READER_WAIT_MILLIS.md](HTTP_BODY_READER_WAIT_MILLIS.md) — wait timeout
- [HTTP_BODY_READER_POOL_SIZE.md](HTTP_BODY_READER_POOL_SIZE.md) — reader pool size

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-18
