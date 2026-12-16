# LifecycleControllerModule

`io.github.dp3510.core.execution.LifecycleControllerModule` — per-run lifecycle state machine.
Implements the `LifecycleControllerInt` SPI (`execution/spi/`).

## Contract highlights

- `getRunId()`, `getState()`, `getStateReason()`, `getCreatedAtNanos()`,
  `getStateChangedAtNanos()`, `getFinishedAtNanos()` — run bookkeeping.
- `transition(...)` → `ProcessingResult<ExecutionLifecycleState>` — guarded by the
  `ALLOWED_TRANSITIONS` table (`REGISTERED → READY → RUNNING → COMPLETED | STOP_REQUESTED →
  STOPPING → STOPPED | FAILED`; `FAILED` is reachable from every non-terminal state).
- `subscribe(...)` / `unsubscribe(...)` — `LifecycleListenerInt` notifications.
- `fetchSnapshot()` → `WorkloadStateSnapshot`, `isTerminal()`.

The state diagram and transition rules are documented in
[execution/multi-task-and-cancellation.md](../execution/multi-task-and-cancellation.md).

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
