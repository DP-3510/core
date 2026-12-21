# Log channel inventory — canonical catalog (ur-10)

Canonicalized from `stage1-inventory.md` §2 (audited @ dev). This is the
authoritative channel catalog for the logging-interception steps
(ur-10..ur-13). Every channel lists its interception verdict:

- **INTERCEPTABLE-NOW** — a structured-event interception point exists
  today (or can be added without rewiring).
- **NEEDS-UR-11** — interception requires the LogOutputModule rewire
  through the event pipeline.
- **STREAM-LEVEL-ONLY** — only interceptable at the `System.out`/`err`
  stream layer (session capture); never becomes a structured event.
- **FORBIDDEN** — must NOT be intercepted; bypass is a correctness or
  deadlock-avoidance requirement.

> **Status note (ur-11, 2026-12-16):** the NEEDS-UR-11 rewire landed —
> `ProcessingResult` now feeds a `LogEvent` through
> `LogEventPipelineModule` (generation → interception → processing →
> routing) inside `LogOutputModule`; §1.1/§1.2 and the sink rows of §1.3
> are implemented as described below (verdicts kept for traceability;
> §1.4 `printCommandOutput` intentionally stays a flattened console-only
> path — it is not a log event). FORBIDDEN and STREAM-LEVEL-ONLY
> verdicts unchanged.
>
> **Status note (ur-12, 2026-12-16):** all 29 emission sites are
> dispositioned — see §2.3. Zero sites migrated (no site was a log
> event): 24 confirmed STREAM-LEVEL-ONLY, 3 SINK-INTERNAL (ur-11 route
> targets / deliberate console-only channel), 2 FORBIDDEN
> (RuntimeDegradedModeModule OOM + LogOutputModule stream-failure
> reporter).

## 1. Event channels

### 1.1 ProcessingResult → LogOutputModule (primary channel)

- Path (post-ur-11): `ProcessingResult` constructor → `emitLogEvent()` →
  `LogOutputModule.emitEvent(LogEvent)` → `LogEventPipelineModule`
  (interception → processing → routing) → `LogEventRouterModule.route`
  → `LogOutputModule.dispatchLocked` → console/file sinks. Pre-ur-11 the
  path was `tryOutPut()`/`tryOutPutWithStackTrace()` → `printOutput` →
  flattened `LogOutputModule.print`.
- Gating: per-status `DebuggingModule.*_OUT_PUT` (console) and
  `FileLoggingModule.FILE_LOGGING_*` (file); `WARNING_OUT_PUT` is the
  WARNING gate required by the spec's WARNING-via-ProcessingResult rule.
- Scale: ~2,218 `ProcessingResult.success|error` call sites / 140 files.
- **Verdict: NEEDS-UR-11.** Today the event is flattened to a `String`
  BEFORE `LogOutputModule.print`, so sinks see only text — status,
  success, timestamp and data refs are lost. ur-11 feeds a `LogEvent`
  into generation → interception → processing → routing instead.

### 1.2 LogOutputModule — `tools/debugging/LogOutputModule.java`

- Singleton DCL; `OUTPUT_LOCK` serializes ALL sink writes (:33,:163,:192);
  volatile `SINK`/`FILE_SINK`; `print` fans out console + file under the
  lock; file-sink failure → `printStreamFailure`.
- **Verdict: NEEDS-UR-11.** Becomes the pipeline anchor (router +
  sink fan-out); the `OUTPUT_LOCK` serialization discipline and the
  lock-order comment (:15-23) MUST be preserved.

### 1.3 Sinks / stream wrappers

| channel | file | verdict |
|---|---|---|
| Console sink | `ConsoleLogSinkModule` (`System.out/err.println`) | NEEDS-UR-11 — becomes a route target behind the router; keeps stream-level writes |
| File sink | `FileLogSinkModule` (`synchronized(this)` per write) | NEEDS-UR-11 — route target; per-write monitor preserved |
| Async file sink | `AsyncFileLogSinkModule` | NEEDS-UR-11 — route target |
| File sink lifecycle | `FileLoggingControllerModule` (`ACTIVE_CONTROLLER`, `LIFECYCLE_LOCK`, shutdown hook) | FORBIDDEN — lifecycle controller, not an event channel; must not be intercepted or bypassed |
| Task log sessions | `TaskLogSessionControllerModule` (`TASK_LOG_LOCK`) | NEEDS-UR-11 — task-scoped sink family; interception at event level after rewire |
| Stream capture | `TerminalSessionCaptureControllerModule` (`CAPTURE_LOCK`, `System.setOut/setErr` wrap) | STREAM-LEVEL-ONLY — IS the stream-level interception mechanism; captures everything on the streams incl. direct `System.*` sites |

### 1.4 `printCommandOutput` — command output channel

- `LogOutputModule.printCommandOutput` (:160-166): `System.out.print`
  under `OUTPUT_LOCK`; console-only BY DESIGN — never reaches the file
  sink or `LxLogSinkInt` sinks.
- **Verdict: NEEDS-UR-11** — ur-11 decides whether it stays a
  console-only route or becomes a routed channel; until then it is a
  deliberate sink bypass, not an interception gap.

### 1.5 Stream-failure reporter — `printStreamFailure`

- Queues to `STREAM_FAILURE_QUEUE`, drained by daemon
  `log-output-stream-failure-reporter` → `System.err`; `ThreadLocal`
  reentrancy guard; explicitly bypasses ProcessingResult/LogOutputModule
  to avoid OUTPUT_LOCK↔caller-lock deadlock (:15-23).
- **Verdict: FORBIDDEN.** Intercepting or re-routing stream-failure
  reports reintroduces the documented deadlock; they must keep bypassing
  the pipeline entirely.

## 2. Direct `System.out`/`System.err` sites

BYPASSES all sinks; reaches file only through session capture.

**Canonical enumeration (ur-10 fix-cycle, re-run on current dev):** the
stage1 grep `System\.out\.|System\.err` was inconsistent (trailing dot on
`out` only) and counted stream-wrap machinery plus comments — it is NOT
reproducible. Use these two patterns instead, over `core/src/main/java`:

- **Emission sites** (real print/write calls):
  `grep -rnE "System\.(out|err)\.(print|println|printf|write|flush|append)"`
  → **29 sites across 10 files** (all matches verified as code, not
  comments).
- **Stream references / wrap machinery** (streams passed as values,
  compared, or swapped via `System.setOut/setErr`; NOT emission sites —
  dispositioned separately in §2.2):
  `grep -rnE "System\.(out|err)\b|System\.set(Out|Err)|System\.in\b"`
  minus the emission-site matches above.

### 2.1 Emission sites — 29 sites / 10 files

| count | file | category | verdict |
|---|---|---|---|
| 10 | `terminal/available_commands/modules_secrets_management/EditEnvironmentVariableCommand.java` | interactive editor prompts | STREAM-LEVEL-ONLY (style rule: Scanner prompts stay on System.out; ur-12 confirms) |
| 4 | `terminal/TerminalModule.java` (:351,:365,:422,:424) | terminal lifecycle + input prompt | STREAM-LEVEL-ONLY (interactive terminal display; ur-12 confirms none are log events) |
| 4 | `terminal/available_commands/modules_secrets_management/EnvVarInspectCommand.java` | interactive prompts | STREAM-LEVEL-ONLY (ur-12 confirms) |
| 2 | `tools/debugging/LogOutputModule.java` (:149 reporter `System.err`, :166 `printCommandOutput` `System.out`) | reporter + command output internals | :149 FORBIDDEN (§1.5 deadlock bypass); :166 NEEDS-UR-11 (§1.4) |
| 2 | `tools/debugging/ConsoleLogSinkModule.java` (:15,:17) | sink internals | NEEDS-UR-11 (sink becomes route target) |
| 2 | `terminal/available_commands/status/LogsAuditCommand.java` | interactive selection prompt | STREAM-LEVEL-ONLY (ur-12 confirms) |
| 2 | `terminal/available_commands/main/ClearCommand.java` (:24 ANSI clear, :25 flush) | terminal clear | STREAM-LEVEL-ONLY |
| 1 | `tools/debugging/RuntimeDegradedModeModule.java` (:75 emergency OOM `System.err.println(EMERGENCY_OUT_OF_MEMORY_LINE)`) | ki-10 degraded-mode last-resort reporter | **FORBIDDEN** — deliberate emergency fallback: fires only when the OOM report itself failed; must allocate nothing (preallocated constant) and bypass every pipeline stage that could allocate/lock/recurse. Documented exception to the no-System.* rule |
| 1 | `tools/progress/TerminalProgressModule.java` (:486 final colored line) | progress render | STREAM-LEVEL-ONLY (ANSI render; must not be escaped by `Output.format`) |
| 1 | `terminal/available_commands/modules_secrets_management/LoadNetworkSecretsCommand.java` | interactive banner/prompt | STREAM-LEVEL-ONLY (ur-12 confirms) |

### 2.2 Stream references / wrap machinery — not emission sites

These files reference `System.out`/`System.err` as stream VALUES (wrap,
compare, restore, hand off) or call `System.setOut/setErr`; none contain
a direct `System.*.print*` call in this category. All are the stream
layer itself → **STREAM-LEVEL-ONLY**; ur-12 verifies no emission site
hides behind them.

| refs | file | role |
|---|---|---|
| 4 stream refs + 4 `setOut/setErr` (:199-205,:278-282) | `tools/debugging/TerminalSessionCaptureControllerModule.java` | session capture wrap/restore/compare — IS the stream-level interception mechanism (§1.3) |
| 5 stream refs + 4 `setOut/setErr` (:364-426) | `tools/progress/TransientProgressFooterControllerModule.java` | footer stream wrap/restore; renders via wrapped stream fields, not `System.*` calls |
| 1 ctor hand-off (:97 `this(System.out, System.err, System.in)`) + 4 `setOut/setErr` (:183-219) | `terminal/tools/ConsoleControllerModule.java` | console stream wrapper |
| 1 bare `System.out` ctor arg (:59 → `PreTerminalProgressRendererModule`) | `tools/progress/TerminalProgressRendererResolverModule.java` | stream hand-off to pre-terminal renderer |

Comment-only mentions (documentation, no site): `LogOutputModule.java`
:23,:128; `RuntimeDegradedModeModule.java` :18;
`TerminalSessionCaptureControllerModule.java` :21,:623;
`FileLogSinkModule.java` :224; `TransientProgressFooterControllerModule.java`
:367,:421.

ur-12 applies these verdicts: prompt/ANSI/clear/progress sites stay
stream-level (documented); the RuntimeDegradedModeModule OOM fallback
stays a documented FORBIDDEN exception; sink/reporter internals follow
§1.4/§1.5; any site that is actually a log event migrates to
`ProcessingResult`/the event pipeline.

### 2.3 Final dispositions (ur-12, 2026-12-16)

Every §2.1 emission site re-verified on current dev (`grep -rnE
"System\.(out|err)\.(print|println|printf|write|flush|append)"` over
`core/src/main/java` — still exactly 29 sites / 10 files). Dispositions:

| sites | file | final disposition |
|---|---|---|
| 10 | `EditEnvironmentVariableCommand.java` | STREAM-LEVEL-ONLY — interactive Scanner prompts/editor feedback; in-code `ur-12` comment added at the banner site |
| 4 | `TerminalModule.java` (:351,:365,:422,:424 post-edit) | STREAM-LEVEL-ONLY — terminal lifecycle line, `INPUT_PROMPT`, invalid-input feedback; `ur-12` comments added at both regions; none is a log event (real failures already go through ProcessingResult in the same methods) |
| 4 | `EnvVarInspectCommand.java` | STREAM-LEVEL-ONLY — interactive prompts; `ur-12` comment added |
| 1 | `LogOutputModule.java` reporter `System.err` (:162 post-edit) | FORBIDDEN — stream-failure reporter bypass (§1.5 deadlock rule); already covered by the reporter comment block |
| 1 | `LogOutputModule.java` `printCommandOutput` `System.out` (:182 post-edit) | SINK-INTERNAL / STREAM-LEVEL-ONLY — deliberate console-only command-output channel (§1.4); `ur-12` comment added documenting it never reaches file sink or LxLogSinkInt sinks |
| 2 | `ConsoleLogSinkModule.java` (:15,:17) | SINK-INTERNAL — the console sink IS the pipeline's stream write target (ur-11 route target); `ur-12` comment added; not a bypass |
| 2 | `LogsAuditCommand.java` (:282,:296 post-edit) | STREAM-LEVEL-ONLY — interactive selection prompt/feedback; `ur-12` comment added |
| 2 | `ClearCommand.java` (:24,:25 post-edit) | STREAM-LEVEL-ONLY — ANSI clear + flush is terminal control; `ur-12` comment added |
| 1 | `RuntimeDegradedModeModule.java` (:75) | FORBIDDEN — ki-10 OOM last-resort; preallocated constant, allocates/locks nothing; documented exception in the class header |
| 1 | `TerminalProgressModule.java` (:488 post-edit) | STREAM-LEVEL-ONLY — ANSI final render must not be escaped by `Output.format`; paired flattened `print(...)` feeds the file route; `ur-12` comment added |
| 1 | `LoadNetworkSecretsCommand.java` (:19 post-edit) | STREAM-LEVEL-ONLY — command banner; `ur-12` comment added |

Totals: **0 MIGRATED** (no site was a log event — every prompt/ANSI site
is interactive terminal I/O per the Scanner-prompt style rule, and the
sink/reporter sites are pipeline internals), **24 STREAM-LEVEL-ONLY**,
**3 SINK-INTERNAL** (LogOutputModule:182 `printCommandOutput` +
ConsoleLogSinkModule:15,17), **2 FORBIDDEN** (RuntimeDegradedModeModule:75
OOM last-resort + LogOutputModule reporter `System.err` — §1.5 deadlock
bypass). Stream-level interception remains the
`TerminalSessionCaptureControllerModule` wrap documented in §1.3/§2.2 —
it captures all 24 stream-level sites while a session capture is active.
No new direct `System.*` usage introduced; interactive prompt behavior
unchanged.

## 3. External logging frameworks

- pom has spring-boot-starter-webmvc (optional), jackson, junit; ZERO
  slf4j/jul/log4j imports; logback may sit transitively but is unused.
- **Verdict: FORBIDDEN to introduce** — no facade to intercept; do not
  add one (spec keeps `ProcessingResult` as the only WARNING path).

## 4. Interceptability summary (stage1-inventory §2.6, updated)

- Structured-event interception: **NEEDS-UR-11** for all
  ProcessingResult traffic (single funnel exists but carries flattened
  strings only).
- Sink-level swap (`setSink`/`setFileSink`/`resetSink` on
  `LxLoggerInt`): possible today but sees text only — superseded by
  ur-11 route bindings.
- Direct `System.*` sites: **STREAM-LEVEL-ONLY** via
  `TerminalSessionCaptureControllerModule` while capture is active;
  otherwise not interceptable without call-site edits.
- Stream-failure reports: **FORBIDDEN** by design.
