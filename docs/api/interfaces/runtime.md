# Runtime resilience contracts

**Source:** `io.github.dp3510.core.interfaces.runtime` (+ `io.github.dp3510.core.core.RuntimeDegradedState`)
**Audience:** L1/L2 layer authors substituting runtime policies, operators reading degraded state
**Built-in implementations:** `RuntimeDegradedModeControllerModule`
(`tools/debugging`), `DefaultAdmissionPolicyModule` (`execution`, documented
on [interfaces/execution.md](execution.md#admission-control-c-03)), seeded as
typed modules by `ModuleManagerModule`

These contracts carry the lifecycle-hardening c-01..c-03 runtime-resilience
surface: the degraded-mode state machine every shed guard reads, and the
admission policy consulted before new work is accepted. Both are reachable
through `ModuleManager` and substitutable through the standard typed-module
replace path (`ModuleManager.replaceModule`).

## `LxDegradedModeInt`

```java
public interface LxDegradedModeInt {
    public RuntimeDegradedState getState();
    public boolean isDegraded();
    public ProcessingResult<Boolean> reportMemoryPressure(String context);
    public ProcessingResult<Boolean> reportOutOfMemory(String context, OutOfMemoryError error);
    public ProcessingResult<Boolean> requestRecoveryEvaluation();
    public ProcessingResult<RuntimeDegradedState> transitionTo(RuntimeDegradedState target, String reason);
}
```

Observation and control surface behind `ModuleManager.getDegradedMode()`.
`getState()`/`isDegraded()` MUST be allocation-free volatile reads — shed
guards call them on hot paths under real heap exhaustion. `isDegraded()` is
`state != NORMAL`, which is exactly what `ModuleManager.isOutOfMemoryDetected()`
now derives once the controller module is registered (the legacy boolean
remains the pre-registration fallback).

**Trust bound (pinned in the interface javadoc):** `reportMemoryPressure`,
`reportOutOfMemory` and upward `transitionTo` targets are intentionally
UNAUTHENTICATED — any in-JVM caller can force degradation (degradation is the
safe direction: it only sheds work). DOWNGRADES are controller-only, reachable
solely through the probe's epoch-guarded recovery path; `transitionTo` rejects
every downward target, and `requestRecoveryEvaluation()` can only step down
after `RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT` consecutive qualifying heap
samples inside an unchanged epoch. Recovery evaluations are refused while the
core lifecycle reports `SHUTTING_DOWN`/`TERMINATED`/`FAILED` — degraded state
never clears automatically during shutdown.

**Usage** — reading state in consumer code:

```java
LxDegradedModeInt degraded = ModuleManager.getDegradedMode();
if (degraded != null && degraded.isDegraded()) {
    // shed optional work; state is PRESSURE or EMERGENCY
    RuntimeDegradedState state = degraded.getState();
}
```

**Substitution (L1/L2):** register a replacement through the typed-module
registry — `ModuleManager.replaceModule(LxDegradedModeInt.class, myPolicy)` —
before consumers read `getDegradedMode()`. A broken substitute degrades
safely: `AdmissionContext.snapshot` maps an absent module to the legacy
`isOutOfMemoryDetected()` fallback and a throwing `getState()` to EMERGENCY
(fail toward shedding, never toward silent admit).

## `RuntimeDegradedState`

```java
public enum RuntimeDegradedState { NORMAL, PRESSURE, EMERGENCY; }
```

Lives in `io.github.dp3510.core.core` (alongside `CoreLifecycleState`).
`isDegraded()` returns `true` for every state except `NORMAL` — allocation-free
ordinal comparison. Transitions are monotonic upward
(`NORMAL < PRESSURE < EMERGENCY`); recovery steps down exactly one level per
completed probe streak (`EMERGENCY → PRESSURE → NORMAL`).

| Producer | Path |
|----------|------|
| Heap probe daemon | sole AUTOMATIC PRESSURE producer — heap-used % ≥ `RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT` (default 85) |
| `reportMemoryPressure(context)` | documented MANUAL hook for non-heap signals (worker rejection storms, sink stalls) |
| `reportOutOfMemory(context, error)` | the only path to EMERGENCY; keeps the hot-path signature used by the ~16 OOM catch sites |
| `requestRecoveryEvaluation()` | one probe step; the controller's daemon is the production driver |

```mermaid
stateDiagram-v2
    [*] --> NORMAL
    NORMAL --> PRESSURE : heap probe ≥ PRESSURE_HEAP_PERCENT<br/>or reportMemoryPressure (epoch++)
    PRESSURE --> EMERGENCY : reportOutOfMemory (epoch++)
    EMERGENCY --> PRESSURE : RECOVERY_PROBE_COUNT consecutive<br/>samples < RECOVERY_HEAP_THRESHOLD_PERCENT
    PRESSURE --> NORMAL : RECOVERY_PROBE_COUNT consecutive<br/>samples < RECOVERY_HEAP_THRESHOLD_PERCENT
    note right of EMERGENCY
        Downward moves are controller-only (epoch-guarded CAS);
        refused while SHUTTING_DOWN/TERMINATED/FAILED —
        degraded state never clears automatically during shutdown.
        Every upward move bumps the epoch, voiding in-flight streaks.
    end note
```

Knobs and the `$ res-stats` surface are documented under
[reference/configuration/variables/runtime-resilience/](../../reference/configuration/variables/runtime-resilience/);
the operator-facing model is in
[core/module-security.md](../../core/module-security.md) "Degraded runtime
state" and [operations/known-issues.md](../../operations/known-issues.md)
"Runtime resilience".

**Operator guidance:** under PRESSURE/EMERGENCY the admission policy sheds new
work but the control-plane allowlist stays reachable — `$ gc`, `$ res-stats`
(live degraded state + every effective knob + admission/log-saturation
counters), other `*-stats` commands, and shutdown/help commands keep working.
PRESSURE is usually transient heap pressure the probe recovers from; EMERGENCY
means a real `OutOfMemoryError` was caught — investigate the workload and
consider JVM-level fail-fast (`-XX:+ExitOnOutOfMemoryError`,
`-XX:+HeapDumpOnOutOfMemoryError`; see
[operations/platform-support.md](../../operations/platform-support.md)).

---

**Last verified:** 2.0.0 — 2026-12-23
