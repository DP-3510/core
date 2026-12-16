# ExecutionCancellationTokenModule

`io.github.dp3510.core.execution.ExecutionCancellationTokenModule` — factory for the engine's
cancellation tokens. Exposed as `ModuleManager.getExecutionCancellationToken()` /
`initExecutionCancellationToken()` and returns the `LxCancellationTokenInt` contract.

## Token model

`ExecutionCancellationToken` (same package, concrete base class) implements
`LxCancellationTokenInt`:

- `checkpoint(location)` — hot-path cooperative check; cheap when not cancelled.
- `awaitCheckpoint(location)` — blocking wait with pinned semantics.
- `requestCancellation(reason)` — local cancel; gated globally by
  `EXECUTION_MODULE_CANCELLATION_ENABLED`.
- `createChildToken(...)` — parent chain; cancelling a parent cascades to children.
- `registerCheckpoint`, `trackCurrentThread` / `untrackCurrentThread`,
  `isCancellationRequested`, `getCancellationReason`, `getParentToken`.

`ExecutionCancellationTokenModule` adds `createToken(...)` and `createChildToken(...)` factory
methods returning `ProcessingResult<ExecutionCancellationToken>`.

Cancellation entry points, the `IS_APP_ACTIVE` propagation path, and drain behavior are documented
in [multi-task-and-cancellation.md](multi-task-and-cancellation.md).

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
