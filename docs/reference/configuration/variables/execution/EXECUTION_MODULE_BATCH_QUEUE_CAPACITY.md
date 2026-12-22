# EXECUTION_MODULE_BATCH_QUEUE_CAPACITY

## Name

`EXECUTION_MODULE_BATCH_QUEUE_CAPACITY`

## Type

**Integer** — must be greater than or equal to `1`; invalid or unparseable
non-empty values fail the `ExecutionModuleBuilder` (the module build, and
with it the Phase-1 bootstrap).

## Category

Execution engine configuration — batch hand-off residency bound.

## Required when

Optional.

## Default

`1024`

## Purpose

Capacity of the bounded `LinkedBlockingQueue` inside the per-run
`WorkloadBatchDistributor` (`BatchDistributionStrategyModule`). It caps the
producer→worker backlog so a fast `LxBatchGeneratorInt` can never grow the
queue to O(dataset); the distributor's residency stays O(batch × in-flight).

This knob **is** an `ExecutionModule`
field: `ExecutionModuleBuilder` parses it once at module build and the value
is latched on the module POJO — like every sibling `EXECUTION_MODULE_*`
knob, an `$ env-edit` takes effect only after a `$ rb-modules` rebuild (or a
fresh bootstrap). `BatchDistributionStrategyModule.createBatchDistributor()`
then resolves the latched module per run through
`ModuleManager.getExecutionModule()` (absent module → documented defaults),
never a live env read.

## Overflow policy

**Block-with-timeout, then fail-fast.** A full queue makes `offerBatch` wait
up to `EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS`; on timeout `offerBatch`
returns an error `ProcessingResult` so the producer can abort or retry
explicitly — batches are never dropped silently and the run never fails on a
speculative offer.

## Example

```bash
export EXECUTION_MODULE_BATCH_QUEUE_CAPACITY=4096
```

## Used by

| Class | Method |
|-------|--------|
| `ExecutionModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parseInt()`; rejects values `< 1` (fails the module build) |
| `BatchDistributionStrategyModule` | `createBatchDistributor()` — resolves the latched `ExecutionModule` via `ModuleManager.getExecutionModule()` (absent module → default `1024`) |
| `WorkloadBatchDistributor` (inner class) | bounded `LinkedBlockingQueue` construction (`Math.max(1, capacity)`) |

## Stored in

`ExecutionModule.EXECUTION_MODULE_BATCH_QUEUE_CAPACITY`

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-22
