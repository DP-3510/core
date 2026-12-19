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

`LogStatus.CORE` sits above the routine scale: it marks **core milestone** events —
irreversible lifecycle boundaries of the core runtime itself (bootstrap start/completion,
shutdown begin/completion, the terminal `FAILED` lifecycle transition, registry bootstrap
completion, first OOM degraded-mode detection). `CORE` **supersedes `WARNING` at these
boundaries**: an outcome that is boundary-grade for the core lifecycle is promoted to
`CORE` even though it would otherwise qualify as expected-but-unusual. `WARNING` stays
correct for boundary-*adjacent* guards and re-entrant calls (for example a second
`shutdown()` while one is in progress, or a root-registry lock transition reported as a
security event) — those are not milestones. `CORE` is deliberately rare: never use it
for per-module or per-request outcomes, and never spam it — "not spammed" is enforced by
call-site discipline, not by hiding the status (both `*_OUT_PUT` toggles default `true`).

### Category vs severity — `LogEventCategory` is a separate dimension

`LogStatus` is **severity only**. Since `2.0.0-beta`, every `LogEvent` also carries a
`LogEventCategory` (`tools/debugging/LogEventCategory.java`): `ROUTINE` (default) or `CORE`.
Category decides **which channel policy applies**, never how severe the outcome is:

- `ROUTINE` events are gated by the per-status `*_OUT_PUT` toggles (console) and
  `FILE_LOGGING_*` toggles (file), exactly as before.
- `CORE`-category events are core-infrastructure management/security audit events
  (registry operations, protection-mode selection, module-registry management ops,
  lifecycle state changes, shutdown steps, token lifecycle). They are created
  regardless of display config, bypass the all-channels-off processor suppression,
  and are gated on the console by **both** the dedicated CORE-event toggle
  (`DEBUGGING_MODULE_CORE_EVENT_OUT_PUT`) **and** the per-status `*_OUT_PUT`
  toggle for their `LogStatus` — a CORE-category `INFO` line honors
  `INFO_OUT_PUT`. On file they keep the dedicated channel
  (`FILE_LOGGING_CORE_EVENT_OUT_PUT` / `FILE_LOGGING_CORE_EVENT_FILE_NAME` →
  `core-events.log`), never mixed into the per-status files.

The two `CORE` names are deliberately orthogonal: a `LogStatus.CORE` severity marks a
lifecycle *milestone* and stays `ROUTINE` category (it keeps the per-status toggles),
while a `LogEventCategory.CORE` event keeps its real severity (`WARNING`, `SECURITY`,
…) for stream selection and the severity prefix — a denied root mutation is a
`WARNING`-grade security event, not a milestone. Do not retag management operations to
`LogStatus.CORE` to get them into the CORE channel; emit them with category `CORE`
through the event emitters (`RegistryOperationEventEmitter`,
`CoreOperationEventEmitter`, `TokenOperationEventEmitter`).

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

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-17
