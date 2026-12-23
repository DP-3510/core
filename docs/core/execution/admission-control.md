# Admission control

Core ships a built-in **admission-control policy** (lifecycle-hardening c-03): before any
queue slot, thread, or dispatch is allocated, every new-work entry point consults an
`LxAdmissionPolicyInt` so the runtime stops *accepting* work while it is degraded or
shutting down — instead of every producer discovering exhaustion inside the worker pool.
The default implementation is `DefaultAdmissionPolicyModule`, registered as a typed module
and reachable through `ModuleManager.getAdmissionPolicy()`; L1/L2 layers may substitute
their own policy through the standard typed-module replace path.

## Contract

```java
public interface LxAdmissionPolicyInt {
    String getPolicyId();
    AdmissionDecision evaluate(AdmissionContext context);
    AdmissionDecision evaluateWithDefer(AdmissionContext context);
    ProcessingResult<Boolean> getLastPolicyFailure(); // throttled failure surface
}
```

- **`AdmissionContext`** — immutable point-in-time snapshot built via
  `AdmissionContext.snapshot(workKind, callerId, controlPlane)`. `workKind` is one of
  `WORK_KIND_WORKLOAD`, `WORK_KIND_TERMINAL_COMMAND`, `WORK_KIND_NETWORK_REQUEST`,
  `WORK_KIND_INTERNAL`; `controlPlane` marks work that must stay reachable during an
  outage (see below).
- **`AdmissionDecision`** — allocation-free verdict. `ADMIT` is a shared singleton;
  every rejection is a per-kind preallocated `AdmissionRejection` singleton whose
  `RejectionKind` is one of `DEGRADED`, `SHUTTING_DOWN`, `POLICY`, `DEFER_TIMEOUT`,
  `INTERRUPTED`. `evaluate`/`evaluateWithDefer` **never allocate, never log, never do
  I/O, and never throw into the caller** — they are safe to call under heap exhaustion
  on every submit/dispatch. Callers that must surface a `ProcessingResult` error build
  it at their own boundary (the rare path).
- **`evaluateWithDefer`** — identical to `evaluate` except that a PRESSURE verdict may
  wait up to `RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS` for recovery. The wait
  sleeps on the *calling* thread with **no lock held**; every poll tick (≤ 100 ms)
  re-reads the degraded state, the core lifecycle state, and the thread interrupt flag —
  all volatile reads — so a lifecycle flip or interrupt wakes the defer instead of
  sleeping out the timeout.

## Default policy behavior

`DefaultAdmissionPolicyModule` resolves state live on every call (no caching):

| State | Non-control-plane work | Control-plane work |
|-------|------------------------|--------------------|
| `NORMAL` degraded, lifecycle accepting | ADMIT | ADMIT |
| `PRESSURE` | bounded defer up to `…_ADMISSION_DEFER_TIMEOUT_MS`, then reject (`0` = reject immediately) | ADMIT |
| `EMERGENCY` | REJECT (`DEGRADED`) | ADMIT |
| lifecycle `SHUTTING_DOWN` / `TERMINATED` / `FAILED` | REJECT (`SHUTTING_DOWN`) | REJECT |
| caller interrupted while deferring | REJECT (`INTERRUPTED`) | — |
| internal policy failure | REJECT (`POLICY`, fail-closed) | ADMIT |

`RUNTIME_RESILIENCE_ADMISSION_ENABLED=false` short-circuits every evaluation to ADMIT —
the documented escape hatch. Every decision is counted (`AtomicLong` admit total,
defer-wait total, and one counter per `RejectionKind` —
`DefaultAdmissionPolicyModule.getRejectionCount(kind)`) and surfaced by `res-stats`
(`ADMISSION_*` rows); there is no per-reject log flood.

## Gates (where admission is consulted)

| Entry point | Work kind | Defer? |
|-------------|-----------|--------|
| `ExecutionWorkerPoolModule.submit` | `WORKLOAD` | yes — evaluated **before** queue acceptance and outside the acceptance monitor, preserving the AUD-001 atomic accept-or-reject contract (a rejection returns before anything is enqueued) |
| `ExecutionManagerModule` run entry (`runWorkload`) | `WORKLOAD` | yes |
| `TerminalCommandControllerModule.startCommand` | `TERMINAL_COMMAND` | no — `controlPlane` is resolved from the registered command id via `ControlPlaneCommandIds` |
| `CommandInputStreamModule.writeLine` | `TERMINAL_COMMAND` (input lane) | no — the caller passes whether the *pending* command is control-plane; `writeSecret` bypasses per the c-05 ruling but still rejects under `TERMINATED`/`FAILED` |
| `NetworkRequestSenderModule` | optional consult | exempt by design — bootstrap-time fetches run while lifecycle is `BASIC_STARTED` (see the module javadoc) |

ADMIT-then-state-flip is **legal**: admission is a point-in-time snapshot, not a lease.
Policy implementations must not call back into `WorkerPoolInt`, `ModuleManager`
mutation paths, or logging while evaluating — read-only volatile/field access only
(same discipline as `LxRegistryMutationGateInt`).

## Control-plane exemption list

`ControlPlaneCommandIds` classifies terminal commands that must stay reachable during
degradation: `gc`, `*-stats` status commands, `shutdown`/`stop`/`help`/`usage`-family
ids, and similar operator surfaces. Read-only `*-status` ids are **deliberately not**
control-plane by default. Embedders extend the allowlist with the comma-separated
`RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS` knob (ids are trimmed,
lowercased, an optional leading `$` is stripped; malformed segments are ignored and
counted via `ControlPlaneCommandIds.getUnknownExtraIdCount()`).

## Configuration

| Variable | Default | Effect |
|----------|---------|--------|
| `RUNTIME_RESILIENCE_ADMISSION_ENABLED` | `true` | `false` disables the policy entirely (all work admits) |
| `RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS` | `0` | PRESSURE defer budget in ms; `0` rejects immediately |
| `RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS` | *(empty)* | comma-separated extra control-plane command ids |

Effective values are printed by the `$ res-stats` terminal command
(`RuntimeResilienceStatsCommand`). See
[reference/configuration/variables/runtime-resilience/](../../reference/configuration/variables/runtime-resilience/).

**Last verified:** 2.0.0 — 2026-12-23
