# EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS

## Name

`EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS`

## Type

**Long** — milliseconds. `<= 0` means block until queue space frees.

## Category

Execution engine configuration — batch hand-off overflow policy.

## Required when

Optional.

## Default

`30000` (30 s)

## Purpose

Upper bound (ms) on one `offerBatch` wait when the per-run
`WorkloadBatchDistributor` queue
(`EXECUTION_MODULE_BATCH_QUEUE_CAPACITY`) is full. Together with the capacity
knob it implements the declared overflow policy: **block-with-timeout, then
fail-fast** — the producer waits for a worker to drain instead of dropping
data or failing the run outright, and a still-full queue after the timeout
makes `offerBatch` return an error `ProcessingResult` the caller can act on.

`<= 0` disables the timeout: `offerBatch` blocks until space frees (still
memory-bounded by the queue capacity — only the wait is unbounded).

Like the capacity knob, this value **is** an `ExecutionModule` field:
`ExecutionModuleBuilder` parses it once at module build and the value is
latched on the module POJO — an `$ env-edit` takes effect only after a
`$ rb-modules` rebuild (or a fresh bootstrap), consistent with every sibling
`EXECUTION_MODULE_*` knob. `BatchDistributionStrategyModule.
createBatchDistributor()` resolves the latched module per run through
`ModuleManager.getExecutionModule()` (absent module → documented default),
never a live env read.

## Example

```bash
export EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS=60000
# block indefinitely on a full queue:
export EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS=0
```

## Used by

| Class | Method |
|-------|--------|
| `ExecutionModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parseLong()`; any long accepted (`<= 0` = block until space frees) |
| `BatchDistributionStrategyModule` | `createBatchDistributor()` — resolves the latched `ExecutionModule` via `ModuleManager.getExecutionModule()` (absent module → default `30000`) |
| `WorkloadBatchDistributor` (inner class) | `offerBatch` `BlockingQueue.offer(batch, timeout, unit)` |

## Stored in

`ExecutionModule.EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS`

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-22
