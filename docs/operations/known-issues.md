# Known design constraints and migration notes

This file is the closed registry for the `2.0.x` published line and the `2.1.x` development line:
intentional constraints and
accepted API-forced residuals first, then explicitly deferred work, then the resolved-findings
appendix. The `2.0.0` published-release status is recorded at the end.

## Compatibility API shape

`2.0.0` is a breaking release: the `1.5.x` compatibility surface (`Command_Setter`,
`VaultServerAddapter`, the deprecated `void` builder/loader entry points, and the plural
`ModuleManager` additional-module methods) was **removed**, not deprecated. Only the corrected
`*Module` names and the result-returning `ProcessingResult<Boolean>` API remain — see
[migration](../guides/migration.md) for the full old-to-new tables. There are no `@Deprecated` members left in
the codebase.

Java does not allow two methods that differ only by return type, so programmatic status is exposed
exclusively through `ProcessingResult`-returning methods (`processingWithResult()`,
`buildLxModules()`, `loadVarData()`, and the `...WithResult` builder overloads). New code must use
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
below the base directory). Those folders are **quarantined, never deleted or migrated into the
live tree**: at `FileLoggingControllerModule` start a one-shot pass moves every level-1 directory
whose name has date-session shape into `<base>/orphaned-flat-layout/` (created lazily, name
collisions resolved by suffix). The quarantine directory is itself a valid app-session name, so a
still-active `current-run` inside it is archived by the regular `!yyyy.MM.dd-NN` recovery on a
later start, and `$ log-sessions`/`$ log-audit` keep the quarantined logs reachable. The pass is
best-effort — per-item failures are logged and never fail file-logging start. See
[core/logging/FileLogging.md](../core/logging/FileLogging.md) for the current layout.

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
terminal thread is a daemon by default, so it never pins JVM exit on its own;
hosts that want the terminal to keep the JVM alive create it through
`ModuleManager.initTerminal(false)` or `new TerminalModule(false)`.

## Command interruption is cooperative

Since 1.5.0 `$ interrupt` interrupts the active terminal command thread, but Java interruption is
cooperative. Long-running commands must respond to `InterruptedException` and check the interrupted
status in loops. Commands that ignore interruption cannot be stopped safely; core intentionally does
not use the unsafe deprecated `Thread.stop()` operation.

## Terminal command engine edge cases

The `terminal/engine/` parser and approval flow have a few documented quirks (full rules in
[Terminal usage](terminal.md)):

- approval answers are masked in the session log, and `--change-args` answers are masked before
  they reach the log;
- `--change-args` on the command line with no patch pairs is inert, but at the approval
  prompt a bare `--change-args` answer is rejected — at least one pair is required;
- `--help` suppresses argument validation, so a malformed line can still render help;
- a programmatic `TerminalChainExecutorModule.execute(chain)` call without collected
  approvals never prompts — unapproved arg-bearing segments are silently marked
  NOT-RUN (see [Terminal usage](terminal.md) "Command chains");
- undeclared arguments are rejected at parse time (declare them via `fetchCommandDocs()`);
- `--value=-y`-style `=` bindings bypass the `-y` meta-flag interpretation;
- a `\` continuation behaves differently per mode: in enhanced mode the `\` must
  be the last character of the buffer and joining removes it **without** adding a
  space (`loa\`⏎`d-data` → `load-data`), while simple mode joins fragments **with**
  a space (`loa d-data`) — keep `\` at a whitespace boundary for predictable
  tokenization. One documented exception: when the accumulated line ends in a
  bare `&&`/`&&*` operator the join inserts one space so the next fragment cannot
  glue onto the operator (`ping &&\`⏎`deploy` → `ping && deploy`);
- modified arrow keys are supported for the xterm `ESC[1;<mod><A-D>` parameterization
  (word-wise `←`/`→`, history-boundary `↑`/`↓`, word-wise modified `Delete`); other
  modified-key combinations are consumed and ignored — see [terminal.md](terminal.md)
  "Line editing";
- progress bars default to a 240-column design width capped at 360 (`MIN_LINE_WIDTH` 71) with a
  shared blink cadence; `ConsoleControllerModule` still falls back to 80 columns when width
  detection fails;
- `$ term-stats` prints effective `TERMINAL_*` values with token-like values cosmetically
  redacted.

## Terminal progress limitations

Since `2.0.0` core provides reusable terminal progress output. Its documented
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
- terminal width is probed when the session starts; an opt-in built-in watcher
  (`TERMINAL_WIDTH_WATCH_ENABLED=true`, poll cadence `TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS`,
  default 2000 ms) polls `stty size` on a daemon thread and calls
  `ConsoleControllerModule.refreshTerminalWidth()` on change — host-driven refresh through the
  same hook remains available when the watcher is off;
- the final line is file-logged in plain text after ANSI stripping; when file logging is enabled the
  session mirror (`terminal-session.log`) records console output — including live footer frames — and
  submitted user input, while the authoritative capture contract lives in
  [core/logging/FileLogging.md](../core/logging/FileLogging.md) and
  [core/terminal/TerminalProgress.md](../core/terminal/TerminalProgress.md);
- legacy commands do not gain progress automatically — they must compose through
  `TerminalProgressCommandAdapter` or drive an `LxProgressSessionInt` session with exactly-once
  finalization and cooperative interruption.

## Trust-all Vault fallback is dangerous

`BUILD_TRUST_EVERY_ONE_HTTP_CLIENT=true` builds an `HttpClient` that disables
certificate and hostname verification — the builder now produces
`TrustEveryOneHttpClientImpl`, an OkHttp-backed `java.net.http.HttpClient`
adapter whose trust-all `X509TrustManager` **and** always-true
`HostnameVerifier` genuinely bypass both checks (the stock JDK client always
enforced SAN/hostname verification, so the previous build was never actually
trust-all; the `DEFAULT`/`CUSTOM` clients are unaffected — they run the same
OkHttp transport with normal verification) —
but only when the second explicit opt-in
`TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE=true` is also set (SEC-001 double opt-in; the
build is refused in every variables without both flags), and
`TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED=true` opts that client into the Vault
secret fallback chain — **both are off by default**, so an unconfigured or
secure-by-default deployment never uses it (see
[reference/configuration/variables/clients/TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED.md](../reference/configuration/variables/clients/TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED.md)
and the sibling `CUSTOM_HTTP_CLIENT_FALLBACK_ENABLED` /
`DEFAULT_HTTP_CLIENT_FALLBACK_ENABLED` pages for the other two chain entries).
When enabled it remains a last-resort fallback after the custom and default
clients and emits a `SECURITY` log when used. Prefer adding the Vault
CA/certificate to the truststore.

## Secret material in immutable strings

Core stores secrets as `char[]` and clears every mutable copy it controls:

- keystore/truststore passwords are zeroed with `Arrays.fill` in the
  `CustomHttpClientBuilder` `finally` block after the SSL context is built;
- the var secret loaders (`NetworkSecretsVarLoaderModule`,
  `VaultSecretsVarLoaderModule`) wipe every `readSecretCharArray` intermediate in
  `finally` on all paths since lifecycle-hardening c-07 — `put` stores a
  defensive copy, so the stored secret survives the source-array wipe;
- the Vault coordinate `char[]`s (`NTW_VAULT_SECRET_PATH`, `NTW_VAULT_SECRET_TOKEN`)
  are zeroed in the `VaultServerAdapterModule` `finally` block after the request
  is built — since c-07 the coordinates cross the module boundary as
  `LxSecretHandleInt` handles (`LxSecretStoreInt.openHandle`), destroyed in the
  same `finally`;
- `SecretManagerModule` copies secrets defensively inside its monitor and zeroes
  replaced/removed arrays (see
  [core/SecretManagerModule.md](../core/SecretManagerModule.md));
- `NetworkSecretsLoaderModule` keeps the fetched Vault entries strictly
  method-local — the `List<RemoteSecretEntry>` never survives `execute()`,
  and every entry's `char[]` (used, unused and extra) is wiped in `finally`
  after `put`'s defensive copies land in the store;
- requests carrying the `X-Vault-Token` header have their URI **path** replaced
  by a `/***` marker in every sanitized log target (`NetworkRequestSenderModule`),
  so the secret-store coordinate never reaches INFO logs; scheme, host and port
  are kept for diagnostics;
- exception text from custom `HttpClient` implementations, TLS peers, or
  `BodyHandler`s passes through `SecretScrubber` before reaching
  console/file sinks — credential-bearing `key=value`/`key: value` pairs
  (including session/cookie/JWT-style keys), `Authorization`-family scheme
  credentials, bracket/quoted values, and URI userinfo are replaced with
  `<redacted>` — but a secret embedded without a recognizable key name
  cannot be detected, so echoed cause messages remain untrusted log content
  (see [core/secrets-management.md](../core/secrets-management.md) trust
  boundary). Since lifecycle-hardening c-06 the same scrubber also runs as
  the built-in FIRST stage of the `LogEvent` pipeline
  (`SecretRedactionInterceptor`) plus the flattened `print()` entry and
  stream-failure reports, so heuristic coverage is pipeline-wide, not just
  call-site — still heuristic-only, never a proof of absence.

Strings created by Vault JSON parsing, TLS APIs, or external systems cannot always
be erased reliably on the JVM — immutable `String`s cannot be cleared. These
escapes are unavoidable and documented, not bugs. The canonical per-area
treatment (representation, wipe guarantee, residual for var loading, Vault,
terminal input, token management, and network/SSL) lives in
[core/secret-lifecycle.md](../core/secret-lifecycle.md):

- `HttpRequest` construction in `VaultServerAdapterModule` requires `String`
  URI and header values — the only accepted residual. Since secret-zero s1
  the response body travels as `byte[]` (`BodyHandlers.ofByteArray()`, wiped
  on every path after parsing) and `VaultSecretEntriesParser` copies secret
  values out of the streaming Jackson parser directly into `char[]` — no
  `JsonNode`/`asString()`/`ofString` on the core path. The `String` copies
  (secret path + token) are created at the last moment inside
  `buildVaultRequest`, nulled immediately, and live only inside the
  immutable `HttpRequest` until GC;
- the legacy `LxRemoteSecretsSourceInt.fetchSecrets → JsonNode` contract is
  `String`-valued by definition — kept unchanged for backward
  compatibility and reserved for EXTERNAL callers; core's internal path
  uses `LxRemoteSecretsEntriesInt.fetchSecretEntries` and never builds the
  tree;
- `System.getenv` values are the JVM floor: `ProcessEnvironment` holds
  `String` copies for the process lifetime and cannot be erased. Since
  secret-zero s4 the four declared secret var keys
  (`VAULT_MODULE_SECRET_PATH`, `VAULT_MODULE_SECRET_TOKEN`,
  `NETWORK_MODULE_KEY_STORE_PWD`, `NETWORK_MODULE_TRUST_STORE_PWD`) are
  excluded from the `VariablesModule.system()` snapshot — core retains no
  second `String` copy — and are read live through
  `LxVariablesInt.readSecretCharArray`/`SecretVarProbe` as `char[]`
  (one-shot `/proc/self/environ` byte-parse, wiped in `finally`). Runtime
  overrides of declared keys via `with`/`withAll` remain `String`-typed by
  contract — an operator-initiated residual;
- keystore/truststore passwords reach the TLS stack as `char[]` only —
  since secret-zero s5 `SslSetterModule` no longer uses Spring's `Ssl`
  bean (whose `setKeyStorePassword(String)`/`setTrustStorePassword(String)`
  API forced process-lifetime `String`s); it loads pre-built `KeyStore`s
  and hands Tomcat a core-built `SSLContext` through a connector
  customizer. `KeyStore.load`/`SSLContext`/Tomcat/JVM crypto internals may
  still retain their own copies — third-party/JVM floor;
- interactive secret prompts (lifecycle-hardening c-05, ungated for
  piped/non-TTY input by secret-zero s2, late-flag routed by s3) collect
  answers as `char[]` end-to-end on the masked lane —
  `LxSecretInputInt.readSecret` → `CommandInputStreamModule.writeSecret(char[])`
  → wiped `byte[]` queue — on a console or a pipe alike (echo suppression
  degrades to a WARNING when `stty` is unavailable; piped stdin has no tty
  echo anyway). A pending flag is also pushed onto the line editor's
  volatile snapshot each await cycle and re-checked LIVE after the line
  read, so a committed secret line is delivered through
  `decodeSecretLineChars` → `writeSecretCommandInput` as `char[]` — never
  re-materialized. Two documented residuals remain: (a) a flag rising
  WHILE a line is being edited — the editor's `read()` parks inside
  `readNewLine` for the whole edit with no further snapshot publishes, so
  the commit takes the normal `String` branch (`BUFFER.toString()` +
  concat) and the typed characters were echoed live; delivery still lands
  on the `char[]` lane via the loop's live check, but the transient
  `String`s and the on-screen echo already happened; (b) a flag rising
  between that live check and the interactive guard — the `toCharArray()`
  fallback, a true micro-window. In all cases session capture records only
  the `<secret>` marker and every buffer the lane controls is still wiped;
  see [core/module-security.md](../core/module-security.md) "Secret input
  lane".

## Output redaction is heuristic plus annotation-based

`Output` redacts fields annotated with `@Sensitive` and names that look secret-like. This reduces
accidental disclosure but cannot prove that every application-specific value is safe. Do not print
raw secret managers, Vault responses, or security configuration objects.

**Command output (`printCommandOutput`) is unscrubbed by design** — the interactive stream channel
writes bytes faithfully and bypasses both the `LogEvent` pipeline and its `SecretRedactionInterceptor`
(lifecycle-hardening c-06). Secret safety on that channel is masking at source: `Output.isSensitiveName`,
`@Sensitive`, `argSpec.sensitive`, or explicit `<redacted>` substitution before the value is printed.
Audited 2026-12-23: in-tree commands mask correctly — `$ var` (sensitive-name redaction), `$ var-get` /
`VariableInspectorTool` (VALUE redacted for sensitive names), `$ var-set` (value arg marked sensitive,
never echoed), `$ sec-stats` / `$ rm-sec` (key names only), `$ ld-ntw-sec` (banner only), `$ rb-modules` /
`$ rb-tools` / `$ vlt-stats` / `$ gc` / `$ tok-stats` (status rows only), `$ logs-audit` "Top messages"
(now `SecretScrubber`-scrubbed at display since it replays stored log text). Consumer/L2 commands are
responsible for their own masking — core cannot scrub this channel without breaking byte fidelity.

## Spring SSL wiring remains in core

`SslSetterModule` is Spring Boot-specific and remains in the core artifact for this line. The dependency
is optional so non-Spring consumers do not inherit the web stack. A future modular release can move
this integration into a separate artifact.

## Accepted design constraints and API-forced residuals (2.0.0-beta-01 audit)

The external engineering audit surfaced the findings grouped below; the `2.0.1` known-issues
closure dispositioned every one of them. What remains here is the accepted contract —
BY-DESIGN behavior and API-FORCED residuals that are documented, not defects. Items explicitly
deferred to future versions live in [Deferred to future versions](#deferred-to-future-versions);
items resolved in `2.0.1` are indexed in [Resolved findings](#resolved-findings).

### Execution engine

- **Workload terminal notification is exactly-once, including shutdown.** Every built run
  reaches exactly one `onWorkloadFinished` — normal completion, dispatch failure, ceiling
  rejection, and shutdown `forceFinalizeRun` alike — claimed through the shared
  `tryClaimFinishedNotification` CAS. The shutdown path forces `ABANDONED`/
  `shutdown-drain-exceeded` outcomes on still-open slots; a straggler completing
  concurrently can still win the CAS and deliver the honestly-aggregated result instead —
  exactly-once holds, the delivered outcome may differ. Per-task notifications stay
  suppressed for post-finalize stragglers: force-finalize claims every slot's terminal
  notification up front, still-open slots record the forced `ABANDONED` outcome through the
  same atomic first-wins claim (`TaskRun.trySetTerminalOutcome`) the worker path uses, and
  the recorded outcome can no longer diverge from the notified one.
- **Cooperative-only cancellation by default; opt-in bounded abandon.** A task that never calls
  `checkpoint()`/`awaitCheckpoint()` and ignores `Thread.interrupt()` runs to completion; there
  is no thread isolation for unresponsive task code. Interrupt escalation covers engine task-run
  worker threads (they are tracked on their cancellation token); foreign `LxCancellationTokenInt`
  implementations and interrupt-blind consumer code stay cooperative-only. The opt-in
  `EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS` (`0` = disabled) lets the
  `execution-abandon-watchdog` daemon declare such a run terminal `ABANDONED`/
  `cancellation-abandoned` after interrupt escalation + grace — the zombie worker keeps running
  detached (worker + permit held until it exits — leaked permit units are now
  tracked by the `execution.permits.leaked.*` gauges and self-heal on release —
  shared-data writes may land post-finalize), and its late completion emits
  nothing thanks to the exactly-once CAS claims; the real outcome lands in the
  bounded abandoned-run audit record instead. See
  [core/execution/multi-task-and-cancellation.md](../core/execution/multi-task-and-cancellation.md#abandon-watchdog-opt-in).
- **State tracks consolidated (ki-12 / D6).** The volatile `WorkloadRun.state`/`TaskRun.state`
  mirror fields and their public `setState` writers are gone: `getState()` on both engine-internal
  models now derives from the bound `LifecycleControllerInt` (the same validated transition table
  behind `fetchWorkloadStates()`), with an outcome-derived fallback for unbound instances. The
  scheduler's `taskRunStates` bookkeeping remains as a documented diagnostic-only projection
  (`ExecutionSchedulerInt.fetch*`/`mark*`, separate `TaskRunState` enum, may lag, no production
  consumers). Consumers must still use `fetchWorkloadStates()`/listeners for lifecycle truth.
- **`EXECUTION_MODULE_MAX_WORKLOADS` `<= 0` means unlimited on both paths.** Fixed in 2.0.1: the
  var builder now accepts `0`/negative values as unlimited, matching the programmatic
  `ExecutionModule` semantics.
- **Worker-pool shutdown is manager-owned.** `ExecutionWorkerPoolModule.shutdown(...)` is part of
  the public `WorkerPoolInt` SPI but its only intended caller is
  `ExecutionManagerModule.requestGlobalShutdown`, which cancels the active runs, escalates
  interruption, drains, and then force-finalizes every still-tracked `ActiveWorkloadRun`.
  Calling `shutdown(...)` directly stops the pool while the manager's `activeRuns` entries stay
  open/orphaned until some later `forceFinalizeRun` path runs — submissions are rejected
  afterwards. Do not drive the pool directly; shut the engine down through the manager.
- **Permits are not enforced on the cancel/shutdown task-run path.** In
  `ExecutionWorkerPoolModule.runSubmittedTask`, a failed `acquirePermit` (owner cancel, pool
  shutdown, or a gate `Error`) still runs the submitted task with `permitHeld=false` — a
  deliberate exactly-once-completion choice so the task's own cancellation checkpoints deliver
  the terminal notification. The concurrency ceiling is therefore unenforced for that run: the
  worker slot is bounded by the executor's worker count, not by the permit gate.
- **Conservative foreign-SPI dispatch fallback (accepted limitation, OQ-1).**
  Dispatch correctness is tracked by per-`TaskRun` `TaskDispatchState` marks
  plus the shared `WorkloadRun.pendingTaskCount`, not by terminal-event counts.
  A `scheduleWorkload` error reconciles by those marks: slots proven `REJECTED`
  are failed exactly once, `ACCEPTED` slots are never falsified, and only a
  proven-zero-accepted dispatch returns `runWorkload` an error. A foreign
  `ExecutionSchedulerInt`/`ExecutionStrategyInt`/`TaskSchedulerInt` that returns
  an error after accepting nothing *and* marking nothing leaves acceptance
  unknown — the manager deliberately does not synthesize `FAILED` for possibly
  accepted tasks, so the run stays tracked in `activeRuns` until real terminal
  events arrive or explicit force-finalization (`requestGlobalShutdown`,
  abandon watchdog) ends it. Built-in dispatchers always mark and reconcile, so
  the hang is confined to doubly-non-conforming foreign SPI use; the engine-internal
  SPI Javadoc documents the marking contract implementers must follow. See
  [api/spi/execution-spi.md](../api/spi/execution-spi.md#dispatch-accounting-contract-engine-internal).

### Shutdown teardown, abandonment & cancellation (Areas 4-5)

- **Non-exiting shutdown now tears down core resources.** The shutdown sequence
  gained a registry-driven teardown walk (`TeardownWalkModule`) between execution
  drain and registry freeze: every registered `LxTeardownInt`/`LxStoppableInt`
  module's `stop()` is invoked polymorphically — previously only four modules were
  stopped, so a custom `ShutdownHandler` host kept the body-reader executor,
  token and secret-store `char[]` material, the app-activity subscription, the JVM
  shutdown hook, the abandon watchdog, open progress sessions, metrics series,
  terminal/liveness threads, and log-sink async writers alive for the JVM lifetime.
  Consumer `LxStoppableInt` modules are now invoked too — a custom `stop()` MUST
  be idempotent, re-entrant (including concurrent and post-failure calls), and
  MUST NOT block indefinitely; that is now contractual. Teardown ordering is
  governed by `TeardownOwnership`: `APP` (consumers) before `CORE_INFRA`
  (infrastructure), `teardownOrder()` ascending, reverse registration (LIFO)
  within a class, and `EXTERNAL` modules are audit-logged but never invoked.
- **Permanently-blocked workers are never killed (by design).** An abandoned zombie
  worker runs observe-only forever — core cannot kill foreign task threads. Its
  held permit unit stays counted until the worker actually exits (then the
  `execution.permits.leaked.units` gauge self-heals). Detect and audit through
  `LxExecutionManagerInt.fetchAbandonedRuns()` (bounded by
  `EXECUTION_MODULE_ABANDONED_RUNS_MAX`, default `1024`), the
  `execution.permits.leaked.*` gauges, and the `$ exe-stats` "Abandoned audit" /
  "Cancellation" rows. A periodic abandoned re-report daemon was considered and
  rejected (cost and log spam); gauges + stats were deemed sufficient operator
  surface.
- **Cancellation requested is not the same as acknowledged.** `fetchWorkloadStates()`
  snapshots carry `cancelRequestedAtNanos` (first cooperative request),
  `cancelAcknowledgedAtNanos` (first engine-observed checkpoint/poll — `0` means
  "requested, never observed"), and `lastCheckpointLocation`; the first
  observation hops the lifecycle `STOP_REQUESTED → STOPPING`
  (`cancel-acknowledged`). Foreign `LxCancellationTokenInt` implementations are
  cooperative-only — interrupt escalation cannot reach untracked workers; the
  engine logs one WARNING per run and counts
  `execution.cancellation.escalation.degraded`.
- **`ABANDONED` vocabulary.** Force-finalized runs (abandon watchdog, shutdown
  drain exceeded, dispatch escape) report `ABANDONED` — "declared terminal while
  the worker may still run" — instead of `FAILED`, in `TaskRunOutcome`,
  `WorkloadOutcome`, `fetchWorkloadStates()` snapshots, and the
  `tasks.*`/`workloads.*` `*.abandoned` counters (never `*.failed`). Zombie late
  completions cannot re-fire events or mutate finalized outcomes (unchanged
  exactly-once CAS claims); their real outcomes are appended to the
  abandoned-run audit record. `WorkloadStateSnapshot` gained three trailing
  constructor fields — a BC break for direct constructor callers.

### Registry and lifecycle

- **Seeded modules are removable — but bootstrap validates them.** `MainModule`,
  `DebuggingModule`, `FileLoggingModule`, `PerformanceModule`, `ExecutionModule`,
  `CoreLifecycleStatus`, `LxSecretStoreInt`, `LxVariablesInt`, and
  `HttpClientModules` (the seeded holder for the three `HttpClient`s) are
  seeded but are **not** fixed roots — a consumer `removeModule`/`replaceModule` can remove them.
  `CoreStarterModule` no longer dies on a null dereference: it validates the seeded modules it
  cannot rebuild (`LxVariablesInt` always; `LxSecretStoreInt` on SSL/Vault secret paths;
  `FileLoggingModule`/`MainModule` via post-build guards) and fails bootstrap with a named
  error. Other seeded modules are rebuilt by the builders, recreated by setters, or fixed-root
  protected. Treat removal as consumer misuse — it still breaks the affected phase.
- **No core-level lifecycle gating on the status object.** `CoreLifecycleState` now includes
  `SHUTTING_DOWN` and `TERMINATED`, and `ShutdownControllerModule.shutdown` is re-entry safe —
  a concurrent caller gets an in-progress result and a completed shutdown returns the stored
  result — but the status object is still write-only telemetry that gates nothing by itself.
  Registry mutations stay legal during bootstrap, but are **denied** during shutdown: the a-02
  gate rejects module-domain mutations once the lifecycle marks `SHUTTING_DOWN`, and the
  shutdown sequence's `registry-freeze` step
  (`RegistryManagerModule.terminateRegistryManagement()` → `RegistryModule.terminateMutations()`,
  latching `MUTATIONS_TERMINATED`) makes the freeze terminal while reads stay live. Bootstrap
  failure is transactional (a-03 `BootstrapTransactionModule`): a single-flight claim rejects
  concurrent bootstrap, pre-bootstrap snapshots of the module stores, secret-key set and shared
  `HttpClient` refs are captured up front, recorded side-effect compensations plus the snapshot
  restore run on failure BEFORE the `FAILED` mark, and the claim is always released — a failed
  bootstrap no longer leaves silently half-registered modules (compensation failures are
  aggregated into a `BootstrapRollbackReport`, never masked). Residual bound: secret keys that
  existed before bootstrap and were overwritten during it are not restored (key-set diff only,
  never values).
- **Static registry retention after shutdown.** With a custom `ShutdownHandler` (embedded/test
  hosts) the module registries are never cleared — every module and class stays reachable for
  the JVM lifetime. A test-scoped reset exists — `ModuleManager.resetForTests()` /
  `ModuleManagerModule.resetForTests()` restore the post-seed state (also draining the builder
  and module-factory registries) — but it is test/embedded support, not a production API, and
  production shutdown still retains state.
- **Root protection is token-gated end to end.** Every `core-root` mutation
  requires an `LxTokenInt` scoped to the registry id — `UNLOCK` for `requestUnlock(token)`,
  `WRITE` inside the atomic `mutateUnlocked(token, batch)` window — and direct entry mutation
  outside that window is rejected (`IN_PRIVILEGED_BATCH` guard). The production root carries
  the fail-closed `RootRegistrySecurityPolicyModule`: token credentials go through the full
  `LxTokenManagerInt.validateToken` pipeline (record state, expiry, scope, constant-time
  secret match), a missing credential is permitted only for the unprivileged `LOCK`
  transition, and non-token credentials are denied. The protection mode
  (`STRICT_PROTECTION` default / `DYNAMIC_ACCESS`) is selected once at bootstrap close and only
  gates post-bootstrap token *issuance* (`isRootTokenIssuancePermitted`). The generic-mint hole
  is closed (FSR-03 / SEC-004): `"registry-unlock"` is a reserved type id rejected by the public
  `registerTokenType` (`"reserved-type-id"`), `RegistryUnlockTokenTypeModule.isPubliclyIssuable()`
  is `false` so public `issueToken` fails with `"type-not-issuable"`, and every ROOT UNLOCK/WRITE
  authorization additionally requires a `TokenModule` handle stamped
  `isPrivilegedTypeToken()` at issuance through the impl-only
  `registerPrivilegedTokenType`/`issuePrivilegedToken` channel — unforgeable because
  `TokenModule`'s constructor is package-private. reg-2 (audit F30/F48)
  narrowed the escape surface: `getRegistryStore()` on the SECRET_STORE and
  TOKEN_STORE now returns a policy-gated `RegistryModule`
  (`OwnerCredentialSecurityPolicyModule` — every read/write/lock/listing,
  `applySeedBatch` batch-apply and `clearForTests` wipe requires the
  owner-bound credential), all registry reads are
  `READ`-policy gated, and `clearForTests()` still purges entries including
  on root by design. See [core/universal-registry.md](../core/universal-registry.md)
  for the dangerous-use contract.
- **Token owner/revoker strings are unauthenticated claims — trusted-composition-root
  boundary (SEC-002 / FINAL-SEC-003, Model A — accepted disposition).**
  `LxTokenManagerInt.issueToken` records the `owner` argument verbatim, and
  `revokeToken`/`revokeTokensForTarget` compare `revoker` by exact string
  equality against the stored owner or the privileged-revoker set —
  string equality, not authentication. `registerPrivilegedRevoker`,
  `registerPrivilegedTokenType` and `issuePrivilegedToken` are impl-only on
  the concrete `TokenManagerModule` (absent from `LxTokenManagerInt`),
  reachable only by an in-process cast — the same trust model as
  `storeFixedRootModule`. `RegistryBootstrapModule.issueRootUnlockToken` is
  the authorized production caller for privileged token operations and the
  designated composition-root site for privileged-revoker registration; it
  currently registers no privileged revoker, and no other production code
  calls `registerPrivilegedRevoker`. `TokenManagerModule` stays domain- and
  identity-provider-independent, so supplying truthful identities is the
  composition root's responsibility; in-process callers are already
  trusted, so the boundary is stated, not enforced — no security-context or
  credential machinery is added (Model B was explicitly rejected). See
  [core/module-security.md](../core/module-security.md) "Trusted-identity
  boundary".

  Resolved in `2.0.1`: **final-sec-002** — see
  [Resolved findings](#resolved-findings).

### Network, secrets, and logging

- **Retry policy is configurable; non-idempotent methods are NOT retried by default.** The
  retry delay defaults to a fixed `0` ms and idempotent methods (per RFC 9110) keep the full
  retry budget, but non-idempotent requests are never retried unless the operator opts in via
  `HTTP_REQUESTS_RETRY_NON_IDEMPOTENT_METHODS=true`. `HTTP_REQUESTS_RETRY_DELAY_MS`,
  `HTTP_REQUESTS_RETRY_BACKOFF_BASE_MS`, `HTTP_REQUESTS_RETRY_BACKOFF_MAX_MS`,
  `HTTP_REQUESTS_RETRY_JITTER_MS`, `HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES`, and
  `HTTP_REQUESTS_RETRY_NON_IDEMPOTENT_METHODS` (see
  [reference/configuration/variables/clients/](../reference/configuration/variables/clients/)) allow fixed delay, exponential backoff,
  jitter, a stage allowlist, and the non-idempotent opt-in.
- **Vault trust-all fallback.** See [Trust-all Vault fallback](#trust-all-vault-fallback-is-dangerous):
  the trust-everything client is now **opt-in** — it joins the Vault fallback chain only when
  `TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED=true` (default `false`) and the client itself
  was built via `BUILD_TRUST_EVERY_ONE_HTTP_CLIENT=true` plus the SEC-001 override
  `TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE=true`; a `SECURITY` log still marks its use.
- **Secret material in immutable strings.** See
  [Secret material in immutable strings](#secret-material-in-immutable-strings): the two
  achievable leaks are fixed — the Vault `/data/data` JSON stays method-local (no retained
  field) and requests carrying `X-Vault-Token` get their URI path redacted in sanitized log
  targets — but `char[]` hygiene is still defeated downstream by unavoidable `String`
  escapes narrowed by the secret-zero initiative to: the JVM var floor
  (`ProcessEnvironment`), the `HttpRequest` URI/`X-Vault-Token` header held
  until GC, the legacy `JsonNode` fetch contract for external callers,
  TLS/JVM internals, runtime var overrides of declared secret keys, and the
  terminal late-flag micro-window. Strings cannot be cleared on the JVM.
- **`OUTPUT_LOCK` blocking queue operations removed (lifecycle-hardening c-04).** Every enqueue
  reachable under `OUTPUT_LOCK` is now a bounded-time offer resolved through the polymorphic
  `LxLogOverflowPolicyInt` contract — the former block-forever `queue.put` paths (CORE audit
  entries and the all-CORE-backlog routine fallback) are gone. CORE lines CAN now be dropped
  under sustained sink stall, but every drop is counted (`droppedCoreTimeout`) and
  throttled-reported; `printStreamFailure`'s dedicated reporter remains the guaranteed channel
  for emergencies. The built-in console writes through `BoundedConsoleLogSinkModule`
  (bounded queue + daemon writer, drop-oldest counted) when
  `RUNTIME_RESILIENCE_CONSOLE_ASYNC_ENABLED=true` (default), and user-registered route sinks
  dispatch through `AsyncLogRouteDispatcher` — one shared daemon writer + per-route bounded
  sub-queues, capped by `RUNTIME_RESILIENCE_LOG_MAX_ROUTES` — OFF `OUTPUT_LOCK` when
  `RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED=true` (default). Route sinks are now explicitly
  unordered relative to console (BC note). Residual: `printCommandOutput` stays synchronous
  under `OUTPUT_LOCK` by design (interactive stream contract) — a dead/blocked pipe can still
  stall producers; orderly shutdown drains before the run-directory rename, while a hard JVM
  kill can lose the queued-but-unwritten tail.
- **`success(WARNING)` vs `error(WARNING)` is now a codified convention.** The rule —
  `error(WARNING)` for refused/failed/missing-target operations, `success(WARNING)` for
  end-state-reached-but-degraded results — is owned by
  [reference/conventions/result-statuses.md](../reference/conventions/result-statuses.md). The three genuine
  outliers (`AppActivityControllerModule.unsubscribe`,
  `TaskLogSessionControllerModule.start` directory failure,
  `ExecutionWorkerPoolModule.shutdown` force-stop) were flipped to `error(WARNING)`;
  `getSuccess()` now returns `false` for those refused operations (beta-accepted
  backward-compat change). The three justified `success(WARNING)` keeps are listed on the
  convention page.
- **API-compatibility checking is advisory on dev builds, strict on release.** `mvn verify`
  runs a japicmp comparison against the previous-release baseline and writes a report under
  `target/japicmp/`; breaks are reported, not enforced — until the `release` profile
  (`-Prelease`), which flips both `breakBuildOn*IncompatibleModifications` flags to `true`.
  CI sets `JAPICMP_BASELINE_REQUIRED=1`, and
  `japicmp-baseline.sh` now fails loudly when the baseline cannot be produced instead of
  diffing the current jar against itself.
- **Committed example credentials.** An old docker var example (removed in the docs
  reorganization) contained two real Vault service tokens pasted as "practical examples";
  both were already revoked and GitHub secret-scanning alerts #1/#2 are resolved as
  `revoked`. Rule going forward: examples and docs use placeholders
  (`hvs.xxxxxxxxxxxx`) or already-revoked tokens only — never a live credential, and
  git history is public forever once pushed.

### Runtime resilience

- **Degraded mode is a state model, not yet a full degradation policy.** Core catches
  `OutOfMemoryError` on the execution/terminal hot paths and reports it to
  `RuntimeDegradedModeControllerModule` (`LxDegradedModeInt`), which runs a
  `NORMAL → PRESSURE → EMERGENCY` model: a heap-pressure probe daemon (started at
  module registration, `RUNTIME_RESILIENCE_*`-tuned) is the sole automatic PRESSURE
  producer, `reportMemoryPressure` is a manual hook, and only a real OOM reaches
  EMERGENCY. Downward transitions require N consecutive qualifying probe samples
  through an epoch-guarded CAS and are refused during shutdown; `isOutOfMemoryDetected()`
  is derived as `state != NORMAL`, so every legacy shed guard (task/workload emit
  bridge, `PerfMetricsFacade.record*`, progress-session creation) behaves identically.
  The first OOM still emits exactly one bounded emergency report
  (`RuntimeDegradedModeModule` — quiet `ProcessingResult` with a preallocated
  `System.err` fallback). Since lifecycle-hardening c-02/c-03 the model is backed by a
  preallocated emergency memory reserve (`RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES`,
  default 4 MiB, `0` disables) committed once at bootstrap by
  `MemoryReserveModule.initialize()` — while the heap is still healthy, before file
  logging, additional modules, secret loading, HTTP clients and the perf daemons — and
  released exactly once on the first OOM (after the EMERGENCY latch, before any report
  allocation), on bootstrap rollback, and on controller teardown; the knob is NOT
  reloadable (`$ var-set` + `$ rb-modules` does not resize a live reserve — restart
  required, `$ res-stats` prints held/released state), a size above 25% of max heap logs
  a one-time misconfiguration warning, and a failed allocation degrades to no-reserve
  rather than failing bootstrap. It is also backed by a real admission policy
  (`LxAdmissionPolicyInt` / `DefaultAdmissionPolicyModule`): new workloads, terminal
  commands, and input lines are rejected or bounded-deferred under PRESSURE/EMERGENCY
  and once the core lifecycle stops accepting work, while the control-plane allowlist
  (`gc`, `*-stats`, shutdown/help/usage + `RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS`)
  stays reachable — see [core/execution/admission-control.md](../core/execution/admission-control.md).
  Per-module shed policies beyond the existing emit/progress guards are deferred — see
  [Deferred to future versions](#deferred-to-future-versions). The
  `RUNTIME_RESILIENCE_LOG_*` consumers landed with lifecycle-hardening c-04 (bounded-offer
  overflow policies, counted drops, async console/route dispatch — see the `OUTPUT_LOCK`
  bullet above); the secret-redaction knob landed with lifecycle-hardening c-06
  (`SecretRedactionInterceptor` pipeline stage + flattened-print scrub) and the
  secret-input lane knobs landed with c-05 (`LxSecretInputInt`/`writeSecret`,
  `RUNTIME_RESILIENCE_TERMINAL_SECRET_INPUT_MAX_LENGTH`); c-07 added the
  `LxSecretHandleInt` container and closed the loader wipe gaps — see
  [core/secret-lifecycle.md](../core/secret-lifecycle.md).
  Under true heap exhaustion even the bounded report path can still fail.
  Operators may prefer JVM-level
  fail-fast via `-XX:+ExitOnOutOfMemoryError` and `-XX:+HeapDumpOnOutOfMemoryError`
  (see [platform-support.md](platform-support.md#out-of-memory-behavior));
  `$ res-stats` prints the live degraded state and every effective knob.

## HTTP clients run on the OkHttp transport (2.0.0)

All three shared clients (`DEFAULT_HTTP_CLIENT`, `CUSTOM_HTTP_CLIENT`,
`TRUST_EVERY_ONE_HTTP_CLIENT`) are `OkHttpHttpClientImpl` adapters behind the
unchanged `java.net.http.HttpClient` contract; the shared `HTTP_CLIENT_*` knobs
are documented in [core/http-clients.md](../core/http-clients.md) and
[reference/configuration/variables/clients/](../reference/configuration/variables/clients/).
The intentional residuals:

- **Response bodies are fully buffered — WITH enforced caps.** The adapter
  materializes every response body through `HttpResponseBodyReaderModule`'s
  capped+budgeted loop, so `HTTP_RESPONSE_MAX_BODY_BYTES` (per response) and
  `HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES` (aggregate in-flight) are enforced
  DURING the read for every `BodyHandler` — `ofString`/`ofByteArray` are newly
  bounded too. Transient residency is ~2× body per in-flight response (adapter
  `byte[]` + the sender's downstream re-buffer); the declared bound is
  `O(asyncPoolSize × (2 × maxResponseBodyBytes + maxRequestBodyBytes) + maxRequests admitted calls + maxRequests queued executor slots)`.
- **Request bodies are drained under a cap — BC note.** The JDK client streamed
  `BodyPublisher`s; the adapter buffers them under
  `HTTP_CLIENT_REQUEST_MAX_BODY_BYTES` (default 1 GiB). Request bodies larger
  than the cap now fail where they previously streamed — an intentional
  tightening, documented on the knob page.
- **`[body-read]` marker covers adapter materialization.** Any post-header
  body failure inside the adapter — transport read errors AND per-response /
  aggregate cap rejections — surfaces as `HttpResponseBodyReadException` →
  `BODY_READ`, restoring the stage the JDK streaming path produced.
- **Async saturation fails fast at `[admission]`.** `sendAsync` admits at most
  `HTTP_CLIENT_MAX_REQUESTS` calls (semaphore = dispatcher cap = executor
  queue capacity); overflow completes exceptionally with
  `HttpClientAdmissionSaturatedException` — provably pre-send, so non-idempotent
  retries follow the standard opt-in rule
  (`HTTP_REQUESTS_RETRY_NON_IDEMPOTENT_METHODS` + pre-send stages). Rejections
  emit a rate-limited `WARNING` (first + every 100th). `$ cli-stats` prints live admission
  counters (in-flight vs cap, cumulative rejections, async pool readings) via the
  "OkHttp admission (live)" section added in 2.0.1.
- **Wire differences vs the JDK client.** OkHttp adds `User-Agent: okhttp/5.5.1`
  and `Connection: Keep-Alive` bridge headers when absent;
  `Accept-Encoding: identity` is pinned when the caller sets none (no
  transparent gzip); the JDK restricted-header `IllegalArgumentException` is
  NOT reproduced (only `Host`/`Content-Length` are skipped — `connection`,
  `expect`, `upgrade` pass through); cleartext `http://` is always HTTP/1.1
  (no h2c upgrade — `h2` negotiates via TLS ALPN only); `sslSession()` is
  empty; HTTP/2 push promises and `newWebSocketBuilder()` are unsupported;
  `sslContext()` reports the configured context while the DEFAULT transport
  uses platform trust material (diverges if the app calls
  `SSLContext.setDefault()` post-build). `HTTP_CLIENT_PROTOCOLS` dedups
  duplicate tokens keeping first-seen order.
- **`NetworkRequestStage.ADMISSION` shifted enum ordinals.** The additive
  constant was inserted after `VALIDATION`, so `ordinal()` values of every
  later stage changed. Persisted/transported stage identity is the tag string
  (`admission`, `body-read`, …), not the ordinal — only code calling
  `NetworkRequestStage.ordinal()` directly is affected.
- **No runtime transport rollback.** There is deliberately no
  `HTTP_CLIENT_TRANSPORT` switch — rollback means redeploying the previous
  release (operator-signed-off decision, plan `okhttp-http-clients` critic-2
  finding 3, option b).
- **Rebuild displaces AND shuts down.** Client rebuilds
  (`$ rb-modules` + `$ rb-tools`) swap the `HttpClientModules` slot
  atomically and `shutdownNow()` the displaced client — in-flight requests on
  it are cancelled by design; a disabled (`null`) build result still clears
  the slot.

## Intentional bounds and fail-fast limits (2.0.0 hardening)

The release-hardening wave added explicit residency bounds and fail-fast caps across the
terminal, execution, registry, and logging paths. Every bound below is a declared contract —
the overflow behavior is intentional, not a defect:

- **Terminal command/chain concurrency cap.** `TERMINAL_MAX_CONCURRENT_COMMANDS` (default
  `32`, `>= 1`, parsed all-or-nothing like its siblings — it is the tenth
  `TerminalConfigurationsModule` knob) bounds process-wide in-flight command threads and
  `&&`/`&&*` chain threads through `TerminalConcurrencyGateModule`'s `AtomicInteger` permit
  counter. The gate additionally live-resolves the same var name on every acquire, so an
  `$ var-set` applies immediately without `$ rb-modules`; an invalid value degrades to the
  default with a `WARNING` on that live path only (the module build itself rejects it).
  Acquisition past the cap is **fail-fast**: the
  dispatch is rejected with a clear error `ProcessingResult` and no thread is created;
  permits release on every path including pre-start rollback. Chain threads and command
  threads share the one counter — a saturated cap can transiently starve chain segments
  (they fail their segment, never hang), and interactive commands still pass the stricter
  single-interactive-slot gate on top. `$ term-stats` prints the effective cap and the live
  in-flight count. See
  [reference/configuration/variables/terminal/TERMINAL_MAX_CONCURRENT_COMMANDS.md](../reference/configuration/variables/terminal/TERMINAL_MAX_CONCURRENT_COMMANDS.md).
- **Bounded registries, queues, and counters** — each with a declared overflow policy:
  - progress finalized-session id set: `MAX_FINALIZED_SESSION_IDS = 1024`, eldest-evict;
  - execution batch hand-off queue: `EXECUTION_MODULE_BATCH_QUEUE_CAPACITY` (default `1024`)
    plus `EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS` (default `30000`; `<= 0` blocks until
    space frees) — **block-with-timeout, then fail-fast** `offerBatch`; both are
    `ExecutionModule` fields resolved per run by `BatchDistributionStrategyModule`
    via `ModuleManager.getExecutionModule()` (var edits need a `$ rb-modules`
    rebuild — see
    [reference/configuration/variables/execution/](../reference/configuration/variables/execution/));
  - execution metric names: `MAX_METRIC_NAMES_PER_KIND = 512` per kind; names past the cap
    aggregate into the `_overflow` bucket, so a kind never holds more than 513 entries;
  - registry removed-tombstones: `MAX_REMOVED_TOMBSTONES = 1024`, **payload-less**
    (tombstones retain only metadata — entry id/type/key/owner/timestamp — the payload
    reference is dropped at removal) with oldest-first eviction;
  - cancellation checkpoint hooks: `MAX_CHECKPOINT_HOOKS = 64` per token — registration past
    the cap is rejected with a `WARNING` result (check-and-add under the token's monitor);
  - stream-failure queue (`LogOutputModule`): bounded `ArrayBlockingQueue(1024)`,
    drop-oldest on overflow;
  - `\` line-continuation buffer: `MAX_CONTINUATION_FRAGMENTS = 64` /
    `MAX_CONTINUATION_LINE_LENGTH = 16384` — overflow drops the pending continuation with a
    loud warning;
  - async file-log sink queue: capacity `RUNTIME_RESILIENCE_LOG_QUEUE_CAPACITY` (default 8192)
    with the per-category `LxLogOverflowPolicyInt` overflow policy described in the
    `OUTPUT_LOCK` bullet above (CORE bounded offer then counted drop; routine evict-oldest
    then bounded offer);
- **`fetchInteractiveInput()` now defaults to `false`.** A command that reads stdin MUST
  override it to `true` or it loses interactive-input eligibility — this is the replacement
  for the deleted `LxNonInteractiveCommandInt` marker and a deliberate BC break. Former
  non-interactive implementers need no change. See
  [migration](../guides/migration.md) §11.2.
- **Var-var module-prefix rename.** Bare SSL/Vault/debugging/main/performance variable names
  were renamed to `<MODULE>_MODULE_*`; secret-store keys (`KEY_STORE_PWD`,
  `TRUST_STORE_PWD`, `NTW_VAULT_SECRET_*`) deliberately kept their names — var names and
  store keys now diverge on purpose. Full old-to-new table:
  [migration](../guides/migration.md) §6.
- **`FILE_LOGGING_BASE_DIRECTORY` "not-set" guard.** `FileLoggingControllerModule.start()`
  refuses to start file logging when the base directory is unset, empty, or the literal
  `"not-set"` — closing the path where a programmatically built `FileLoggingModule`
  (bypassing the builder's validation) created a stray `not-set/` directory in the process
  working directory.
- **Registry-store id collisions are surfaced, not silent.** A consumer
  `registerConsumerRegistryStore`/`tryRegisterConsumerRegistryStore` call that loses a race
  against a *different* store instance already occupying the same registry id is rejected
  with a `SECURITY`-level log (the registered store wins); the typed
  `requireAdditionalModule(key, Class)` accessor is the preferred consumption path over a
  raw `getAdditionalModules` cast. See
  [core/module-registry.md](../core/module-registry.md).

## Java 27 runtime notes

- **JEP 500 deep-reflection warnings (JDK 26+ runtimes).** JDK 26+ warns on deep reflection that
  mutates `final` fields. Core does not use that mechanism, but consumer applications built on
  Spring/Jackson may emit warning noise in their logs when running on a JDK 26/27 runtime — it is
  informational, not a failure, and core does not gate on it.
- **Compact object headers (JEP 534) shrink the heap footprint.** Object headers are roughly
  10–20% smaller on JDK 27, so the same workload uses less heap. Core's memory thresholds are
  percent-based (`PERF_*` knobs) and self-adjust; absolute-byte alerts, dashboards, or capacity
  plans tuned on JDK 21 heap sizes should be re-baselined.
- **jlink runtime image tracks the JDK it was built with.** The image under
  [guides/integration/jlink-runtime.md](../guides/integration/jlink-runtime.md) embeds the exact
  JDK 27.x it was linked from — rebuild it with the latest `27.x` before each release, and extend
  `JLINK_MODULES` if a consumer hits `ClassNotFoundException`/`NoClassDefFoundError` for a lazily
  used JDK module.
- **Deferred runtime work** (Vector API, virtual threads) is indexed under
  [Deferred to future versions](#deferred-to-future-versions).

## Deferred to future versions

These items were explicitly dispositioned as deferred — each carries its rationale; none is a
defect in `2.0.x`:

- **Per-module degraded-mode shed policies.** The degraded-mode model ships a real admission
  policy (`LxAdmissionPolicyInt` / `DefaultAdmissionPolicyModule`) plus the legacy emit/progress
  shed guards, but per-module shed policies beyond those guards are not implemented. Deferred
  because the control-plane allowlist plus the bounded queues documented above already bound
  the blast radius; revisit when a consumer module needs finer-grained shedding.
- **Virtual threads.** Core's execution workers remain named platform threads
  (`execution-worker-<pool>-<n>`) — thread identity, priority, and `ThreadLocal` semantics are a
  consumer-visible contract. A virtual-thread executor variant is a possible future opt-in,
  not a `2.0.x` behavior.
- **Vector API (JEP 537).** The incubator module would force
  `--add-modules jdk.incubator.vector` on every consumer's compile and run command, breaking the
  plain-jar contract. Revisit if the API leaves incubation, core adopts real `module-info`/
  moditect, or a measured hotspot proves the scalar loops (`TokenSecretModule` constant-time
  compare, `Parse.toSha256`) are a real bottleneck — see
  [migration §12](../guides/migration.md#12-jdk-27-runtime-migration).
- **Full jcstress runs in CI.** The JCStress harness under
  `core/src/test/java/io/github/dp3510/core/jcstress/` compiles on every build but executes only
  via the opt-in `-Pjcstress` Maven profile — `mvn clean verify` and CI stay byte-identical and
  fast. A full stress pass is a manual/pre-release gate (`-Djcstress.iters`/`-Djcstress.time`
  tunable), not a per-commit CI job; revisit if scenario count or runtime makes a scheduled run
  practical.

## Resolved findings

Items closed by the `2.0.1` known-issues wave — all landed; each keeps its behavioral
documentation inline in the sections above:

- **`EXECUTION_MODULE_MAX_WORKLOADS <= 0` means unlimited on both paths** — the var builder now
  accepts `0`/negative values, matching the programmatic `ExecutionModule` semantics; see
  [reference/configuration/variables/execution/EXECUTION_MODULE_MAX_WORKLOADS.md](../reference/configuration/variables/execution/EXECUTION_MODULE_MAX_WORKLOADS.md).
- **Live OkHttp admission counters** — `$ cli-stats` prints in-flight vs cap, cumulative
  rejections, and async pool readings under the "OkHttp admission (live)" section.
- **Concurrent bootstrap guard** — `CoreBootstrapModule` claims bootstrap single-flight; a
  concurrent second call is rejected instead of racing the seed/build walk.
- **Modified arrow-key escape sequences** — `TerminalInputStreamModule` parses the xterm
  `ESC[1;<mod><A-D>` CSI parameterization (word-wise `←`/`→`, history-boundary `↑`/`↓`,
  word-wise modified `Delete`); other modified-key combinations are consumed and ignored — see
  [terminal.md](terminal.md) "Line editing".
- **Bootstrap rollback** — failure rollback was already implemented by
  `BootstrapTransactionModule` (pre-bootstrap snapshots, recorded side-effect compensations,
  `BootstrapRollbackReport`); `2.0.1` added the single-flight claim so concurrent bootstrap can
  no longer interleave with the transaction.
- **Terminal resize** — host-driven `ConsoleControllerModule.refreshTerminalWidth()` already
  existed; `2.0.1` adds the built-in opt-in watcher
  (`TERMINAL_WIDTH_WATCH_ENABLED` / `TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS`) polling `stty size`
  on a daemon thread.
- **Orphaned flat-layout log folders** — quarantined to `orphaned-flat-layout/` at
  `FileLoggingControllerModule` start; never deleted or migrated into the live tree.
- **final-sec-002** — foreign `LxTokenInt` applicability checks no longer run under registry
  `MUTATION_LOCK`; token applicability is resolved strictly before the monitor is acquired on
  every token path (see [core/module-security.md](../core/module-security.md) "SPI invocation
  boundary").
- **Release publication** — `2.0.0`, `2.0.1`, `2.0.2`, and `2.1.0` are published on Maven
  Central; the manual maintainer process is documented in
  [RELEASING.md](../../RELEASING.md) (see
  [Release publication](#release-publication)).

## Release publication

`2.0.0` and `2.0.1` were published to Maven Central on 2026-12-23, `2.0.2` on 2026-12-24, and
`2.1.0` on 2027-01-01 — the stable releases of the `io.github.dp-3510:core` line. Publication is a manual maintainer process — Maven Central
namespace verification, GPG signing, and a Central Portal token, all held outside the
repository — documented step-by-step in [RELEASING.md](../../RELEASING.md), including the
recorded version/commit provenance note. The build side is already release-ready:
`mvn -Prelease verify` enforces the japicmp API-compat gate and produces the signed
sources/javadoc artifact set once maintainer credentials are configured; the mandatory
pre-release verification gate (`-Pall-tests` plus the periodic `-Pjcstress` policy) is
documented in [RELEASING.md](../../RELEASING.md).
**Last verified:** 2.1.1-SNAPSHOT — 2027-01-02
