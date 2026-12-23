# LifecycleControllerModule

`io.github.dp3510.core.execution.LifecycleControllerModule` — per-run lifecycle state machine.
Implements the `LifecycleControllerInt` SPI (`execution/spi/`).

## Contract highlights

- `getRunId()`, `getState()`, `getStateReason()`, `getCreatedAtNanos()`,
  `getStateChangedAtNanos()`, `getFinishedAtNanos()` — run bookkeeping.
- `transition(...)` → `ProcessingResult<ExecutionLifecycleState>` — guarded by the
  `ALLOWED_TRANSITIONS` table (`REGISTERED → READY → RUNNING → COMPLETED | STOP_REQUESTED →
  STOPPING → STOPPED | FAILED | ABANDONED`; `FAILED` and `ABANDONED` are reachable from every
  non-terminal state — `ABANDONED` is the force-finalize-only "declared terminal while the
  worker may still run" outcome).
- `subscribe(...)` / `unsubscribe(...)` — `LifecycleListenerInt` notifications.
- `recordCancellationObservation(requestedAtNanos, acknowledgedAtNanos,
  lastCheckpointLocation)` — `LifecycleControllerInt` **default** method (no-op success for
  foreign controllers) that stamps the first cooperative cancel request, the first
  engine-observed checkpoint acknowledgement, and the last checkpoint location onto the run;
  the first acknowledgement hops `STOP_REQUESTED → STOPPING` (`cancel-acknowledged`). The
  stamps surface through `fetchSnapshot()`/`fetchWorkloadStates()`.
- `fetchSnapshot()` → `WorkloadStateSnapshot`, `isTerminal()`.

The state diagram and transition rules are documented in
[../execution/multi-task-and-cancellation.md](../execution/multi-task-and-cancellation.md).

**Last verified:** 2.0.0 — 2026-12-23
