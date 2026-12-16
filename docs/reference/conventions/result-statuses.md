# ProcessingResult status conventions

Canonical rule for pairing `ProcessingResult.getSuccess()` with `LogStatus` in core
(`io.github.dp3510.core.tools.debugging.ProcessingResult`). This page is the **single owner**
of the `success(...)` vs `error(...)` choice under `LogStatus.WARNING`; component pages link
here instead of restating the rule.

## The WARNING rule

`LogStatus.WARNING` marks an expected-but-unusual outcome. Which fabric to use is decided by
what the operation did, not by how severe the situation feels:

- **`ProcessingResult.error(LogStatus.WARNING, msg, data)`** — the requested operation was
  **refused, failed, or its target does not exist**. The operation did not reach its
  end-state: nothing was subscribed/unsubscribed, no session started, the pool could not
  drain. `getSuccess()` is `false`; consumers branching on success see the refusal.
- **`ProcessingResult.success(LogStatus.WARNING, msg, data)`** — the operation **reached its
  end-state but the result is degraded, partial, or negative**. Examples: a shutdown that
  completed while work was still in flight, a partial audit that produced stats, a retry
  notice whose return value is discarded. `getSuccess()` is `true`; branch on `getData()`
  or `getLogStatus()` when the degradation matters.

Other statuses follow the same outcome-based split: `success(INFO/MESSAGE)` for routine and
milestone outcomes, `error(ERROR)` for failed preconditions, `error(EXCEPTION, …, throwable)`
for caught exceptions, `error(SECURITY)`-style denials via the matching status. Reserve
`success(WARNING)` for genuine end-state-with-degradation — it is the rare case, not the
default for "something went wrong quietly".

## Caller guidance

- Branch on `getSuccess()` for "did the operation happen".
- Branch on `getLogStatus()`/`getData()` when a degraded success needs different handling
  than a clean one.
- When a callee already reports its own refusal through the returned `ProcessingResult`
  (every factory logs on construction), the caller must not emit a second line for the same
  failure — check the payload (`getData()`) or the status before adding an escalation, so
  the failure stays single-report.

## Known `success(WARNING)` keeps

The remaining `success(WARNING)` sites are justified under the rule above:

- `ShutdownControllerModule.shutdown` — the shutdown end-state is being achieved by the
  in-progress caller; the WARNING marks in-flight work, not a refused operation.
- `LogsAuditCommand` — a partial audit completed and its stats are carried in `data`.
- `NetworkRequestSenderModule` — a log-only retry notice whose return value is discarded.

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
