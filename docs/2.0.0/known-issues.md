# Known design constraints and migration notes

This file describes intentional constraints and remaining limitations in the current `2.0.x` line.

## Compatibility API shape

`2.0.0` is a breaking release: the `1.5.x` compatibility surface (`Command_Setter`,
`VaultServerAddapter`, the deprecated `void` builder/loader entry points, and the plural
`ModuleManager` additional-module methods) was **removed**, not deprecated. Only the corrected
`*Module` names and the result-returning `ProcessingResult<Boolean>` API remain — see
[migration](migration.md) for the full old-to-new tables. There are no `@Deprecated` members left in
the codebase.

Java does not allow two methods that differ only by return type, so programmatic status is exposed
exclusively through `ProcessingResult`-returning methods (`processingWithResult()`,
`buildLxModules()`, `loadEnvData()`, and the `...WithResult` builder overloads). New code must use
those forms.

## Process-wide runtime registry

`ModuleManager` is still a static process-scoped runtime registry. It now uses volatile references
and concurrent module maps, and supports type-safe module registration, but it does not provide
multiple isolated core contexts inside one JVM. A future major redesign can introduce fully
instance-scoped runtime contexts, but doing so safely also requires redesigning terminal ownership,
process logging, and Spring integration.

## Orphaned pre-change flat-layout log folders

Since `2.0.0-beta-01` file logging writes into a two-level tree — `<base>/<app-session>/current-run`
renamed on finish to `<base>/<app-session>/yyyy.MM.dd-NN` (or `!yyyy.MM.dd-NN` when recovered).
Runs created by earlier builds used the flat layout (`current-run` and `yyyy.MM.dd-NN` directly
below the base directory). Those folders are intentionally **not** recovered or migrated by this
version: the interrupted-run scan only looks inside app-session directories, so flat-layout folders
are left in place and untouched. Delete them manually when they are no longer needed; new sessions
never write into them. See [components/FileLogging.md](components/FileLogging.md) for the current
layout.

## Process-wide console and logging

`ProcessingResult` output is process-wide by design. `LogOutputModule` synchronizes entries and supports a
custom sink, but it is not a per-application logging framework. The interactive terminal redirects
process streams and owns console input while running.

Platform-specific terminal and file-logging constraints, including the verified Linux CI baseline and
the absence of Windows/macOS parity claims, are documented in [platform support](platform-support.md).

## Terminal stop and daemon mode

`TerminalModule.stop()` closes the session input stream — `terminal/tools/InterruptibleInputStreamModule`, which
`TerminalInputStreamModule` also delegates to — so the blocked console read wakes, the read loop exits,
and the `terminal-thread` terminates; `stopAndWait(timeoutMs)` joins it within the timeout. The
terminal thread is non-daemon by default, so the JVM stays alive while the terminal runs;
daemon-terminal creation is available through `ModuleManager.initTerminal(true)`.

## Command interruption is cooperative

Since 1.5.0 `$ interrupt` interrupts the active terminal command thread, but Java interruption is
cooperative. Long-running commands must respond to `InterruptedException` and check the interrupted
status in loops. Commands that ignore interruption cannot be stopped safely; core intentionally does
not use the unsafe deprecated `Thread.stop()` operation.

## Terminal progress limitations

Since `2.0.0-beta-01-SNAPSHOT` core provides reusable terminal progress output. Its documented
constraints:

- sessions nest as a stack rendered as stacked strict rows in one footer block; only the display
  caps visible rows at 8 with a `… +N more` summary, while the model itself has no depth limit —
  very deep stacks hide ancestor bars;
- the enhanced-mode "bottom" position is a continuously recomposed footer block adjacent to the input
  row, not a permanently fixed scroll-region row;
- pre-terminal bootstrap frames are best-effort transient output and can interleave with ordinary
  bootstrap logs because no console footer ownership exists before terminal startup;
- simple/non-interactive mode has no live frames — the final bar is printed directly to standard output
  as a single colored line while the `ProcessingResult` message carries only the stats;
- terminal width is read once when the session starts; resize during a session is unsupported;
- the final line is file-logged in plain text after ANSI stripping; when file logging is enabled the
  session mirror (`terminal-session.log`) records console output — including live footer frames — and
  submitted user input, while the authoritative capture contract lives in
  [components/FileLogging.md](components/FileLogging.md) and
  [components/TerminalProgress.md](components/TerminalProgress.md);
- legacy commands do not gain progress automatically — they must compose through
  `TerminalProgressCommandAdapter` or drive an `LxProgressSessionInt` session with exactly-once
  finalization and cooperative interruption.

## Trust-all Vault fallback is dangerous

`BUILD_TRUST_EVERY_ONE_HTTP_CLIENT=true` disables certificate and hostname verification. Core uses
it only as a final explicit Vault fallback after custom and default secure clients fail. It emits a
`SECURITY` log when used. Prefer adding the Vault CA/certificate to the truststore.

## Secret material in immutable strings

Core stores secrets as `char[]` and clears mutable copies it controls. Strings created by Vault JSON
parsing, TLS APIs, or external systems cannot always be erased reliably on the JVM.

## Output redaction is heuristic plus annotation-based

`Output` redacts fields annotated with `@Sensitive` and names that look secret-like. This reduces
accidental disclosure but cannot prove that every application-specific value is safe. Do not print
raw secret managers, Vault responses, or security configuration objects.

## Spring SSL wiring remains in core

`SslSetterModule` is Spring Boot-specific and remains in the core artifact for this line. The dependency
is optional so non-Spring consumers do not inherit the web stack. A future modular release can move
this integration into a separate artifact.

## Audit-recorded limitations and conventions (2.0.0-beta-01)

The following items were surfaced by the external engineering audit and recorded as **open
decisions** — they are documented conventions/limitations, not silently changed behavior. Each
may become a future change; until then the behavior described here is the contract.

### Execution engine

- **Task-run outcome overwrite race.** `TaskRun` terminal outcome writes are last-writer-wins:
  in a rare interleaving a slot notified `FAILED` can later record `COMPLETED`, so the recorded
  outcome can diverge from the notified result and from workload aggregate counts. Notification
  itself stays exactly-once.
- **Straggler notification after shutdown force-finalize.** A worker that finishes after
  `forceFinalizeRun` can still deliver `onTaskRunFinished`; counts stay correct. Conversely,
  force-finalized runs emit **no** `onWorkloadFinished` — the finished notification is claimed
  without firing, deliberately.
- **Cooperative-only cancellation.** A task that never calls `checkpoint()`/`awaitCheckpoint()`
  and ignores `Thread.interrupt()` runs to completion; there is no abandon-on-timeout or executor
  isolation. Interrupt escalation covers engine task-run worker threads (they are tracked on
  their cancellation token); foreign `LxCancellationTokenInt` implementations and interrupt-blind
  consumer code stay cooperative-only.
- **Divergent state tracks.** Three state tracks exist: the `LifecycleControllerModule`
  transition table (authoritative — read it through `fetchWorkloadStates()`), the volatile
  `WorkloadRun.state`/`TaskRun.state` fields with public setters (diagnostic, can diverge), and
  the scheduler's internal `taskRunStates` bookkeeping. Consumers must use
  `fetchWorkloadStates()`/listeners for lifecycle truth.
- **`EXECUTION_MODULE_MAX_WORKLOADS` env cannot express unlimited.** `<= 0` means unlimited only
  for a programmatically constructed `ExecutionModule`; `ExecutionModuleBuilder` rejects env
  values below `1`.

### Registry and lifecycle

- **Seeded modules are removable.** `MainModule`, `DebuggingModule`,
  `FileLoggingModule`, `PerformanceModule`, `ExecutionModule`,
  `CoreLifecycleStatus`, `LxSecretStoreInt`, `LxEnvironmentInt`, and
  `HttpClientModules` (the seeded holder for the three `HttpClient`s) are
  seeded but are **not** fixed roots — a consumer `removeModule`/`replaceModule` can remove them
  and break bootstrap (`CoreStarterModule` then fails). Treat as consumer misuse.
- **No core-level lifecycle gating.** `CoreLifecycleState` has no
  `INITIALIZING`/`SHUTTING_DOWN`/`TERMINATED`; the status object is write-only telemetry that
  gates nothing. Registry mutations stay legal during bootstrap and shutdown, `shutdown()` has
  no in-progress guard, a failed bootstrap leaves partially registered modules (no rollback),
  and concurrent bootstrap is unguarded.
- **Static registry retention after shutdown.** With a custom `ShutdownHandler` (embedded/test
  hosts) the module registries are never cleared — every module and class stays reachable for
  the JVM lifetime. There is no test reset hook; tests isolate state by manual save/restore.

### Network, secrets, and logging

- **Retry policy is fixed.** `retryDelayMs` is a constant (default `0`) with no exponential
  backoff or jitter, and every failure class — connect, timeout, TLS, body stall, and now
  body-size-limit — is retried uniformly, including non-idempotent requests.
- **Vault trust-all fallback.** See [Trust-all Vault fallback](#trust-all-vault-fallback-is-dangerous):
  the trust-everything client remains a last-resort fallback for Vault fetches when secure
  clients fail (with a `SECURITY` log). Whether it should become opt-in is an open decision.
- **Secret material in immutable strings.** See
  [Secret material in immutable strings](#secret-material-in-immutable-strings): `char[]`
  hygiene is defeated downstream by unavoidable `String` escapes (Spring `Ssl` API, Vault URI/
  header construction, Jackson parsing, env parsing). Strings cannot be cleared on the JVM.
- **`OUTPUT_LOCK` covers blocking I/O.** `LogOutputModule.print` holds the output lock across
  console and file-sink writes, so every log line serializes including blocking file I/O.
  Accepted design — async/batched sinks would be a logging-path redesign.
- **`success(WARNING)` vs `error(WARNING)` inconsistency.** Similar expected-but-unusual
  conditions are reported with `success(WARNING)` in some places (e.g.
  `AppActivityControllerModule.unsubscribe`) and `error(WARNING)` in others (e.g.
  `ExecutionManagerModule`). Consumers branching on `getSuccess()` see different outcomes;
  branch on `getLogStatus()`/message when the distinction matters.
- **No API-compatibility gate in CI.** CI runs compile + unit tests only; there is no
  japicmp/revapi check. API breaks are caught by manual review — acceptable while the line is
  beta-to-beta, but a gate is an open decision.

### Runtime resilience

- **No OOM-specific degraded mode.** There is no `OutOfMemoryError` catch, memory reserve, or
  degraded state anywhere in core. Under true heap exhaustion even the `catch (Throwable)`
  reporting paths can fail while constructing their `ProcessingResult`/log strings — the
  report itself can throw. Mitigations are the terminal/command-thread `Error` survival
  (an `Error` no longer kills the dispatch path unlogged) and `finally`-based counter
  restoration; a dedicated degraded-mode design (preallocated emergency results, OOM flag,
  shed non-essential work) is a separate future initiative.

## Release publication is not yet complete

The Maven build is prepared for open-source release quality, but publication still requires external
namespace verification, credentials/signing setup, repository visibility decisions, and a release
workflow execution.
