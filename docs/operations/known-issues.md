# Known design constraints and migration notes

This file describes intentional constraints and remaining limitations in the current `2.0.x` line.

## Compatibility API shape

`2.0.0` is a breaking release: the `1.5.x` compatibility surface (`Command_Setter`,
`VaultServerAddapter`, the deprecated `void` builder/loader entry points, and the plural
`ModuleManager` additional-module methods) was **removed**, not deprecated. Only the corrected
`*Module` names and the result-returning `ProcessingResult<Boolean>` API remain — see
[migration](../guides/migration.md) for the full old-to-new tables. There are no `@Deprecated` members left in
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
never write into them. See [core/logging/FileLogging.md](../core/logging/FileLogging.md) for the current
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
- modified arrow keys (e.g. `Shift+←`) are unsupported — their escape sequence degrades to
  `ESC`-sequence-timeout handling;
- progress bars default to a 240-column design width capped at 360 (`MIN_LINE_WIDTH` 71) with a
  shared blink cadence; `ConsoleControllerModule` still falls back to 80 columns when width
  detection fails;
- `$ term-stats` prints effective `TERMINAL_*` values with token-like values cosmetically
  redacted.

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
trust-all; the `DEFAULT`/`CUSTOM` clients are unaffected plain JDK clients) —
but only when the second explicit opt-in
`TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE=true` is also set (SEC-001 double opt-in; the
build is refused in every environment without both flags), and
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
- the Vault coordinate `char[]`s (`NTW_VAULT_SECRET_PATH`, `NTW_VAULT_SECRET_TOKEN`)
  are zeroed in the `VaultServerAdapterModule` `finally` block after the request
  is built;
- `SecretManagerModule` copies secrets defensively inside its monitor and zeroes
  replaced/removed arrays (see
  [core/SecretManagerModule.md](../core/SecretManagerModule.md));
- `NetworkSecretsLoaderModule` keeps the Vault `[/data/data]` JSON strictly
  method-local — no field retains the secret-bearing response after `execute()`;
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
  boundary).

Strings created by Vault JSON parsing, TLS APIs, or external systems cannot always
be erased reliably on the JVM — immutable `String`s cannot be cleared. These
escapes are unavoidable and documented, not bugs:

- Spring `Ssl.setKeyStorePassword(String)`/`setTrustStorePassword(String)` in
  `SslSetterModule` accept only `String`;
- `HttpRequest` construction in `VaultServerAdapterModule` requires `String` URI
  and header values;
- Jackson `JsonNode.asString()` in `NetworkSecretsLoaderModule.requireText`
  produces `String` intermediates (the `char[]` stored afterwards is wiped on
  replacement/rotation by `SecretManagerModule`);
- `System.getenv` values surface as `String` through `EnvironmentModule` /
  `Parse.toCharArray`.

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
decisions**. The known-issues closure wave has since resolved several of them — atomic
task-run outcome claims with straggler suppression, `onWorkloadFinished` on shutdown
force-finalize and admission rejection, seeded-module bootstrap validation, a shutdown
re-entry guard, configurable HTTP retry policy, per-client Vault fallback flags, residual
secret-hygiene fixes (method-local Vault JSON, redacted Vault request paths), an asynchronous
ordered file-log sink, a test-scoped registry reset hook, and an advisory API-compat check
(see the `2.0.0-beta-01` CHANGELOG entries). The items below are the **remaining** documented
conventions/limitations — each may become a future change; until then the behavior described
here is the contract.

### Execution engine

- **Workload terminal notification is exactly-once, including shutdown.** Every built run
  reaches exactly one `onWorkloadFinished` — normal completion, dispatch failure, ceiling
  rejection, and shutdown `forceFinalizeRun` alike — claimed through the shared
  `tryClaimFinishedNotification` CAS. The shutdown path forces `FAILED`/
  `shutdown-drain-exceeded` outcomes on still-open slots; a straggler completing
  concurrently can still win the CAS and deliver the honestly-aggregated result instead —
  exactly-once holds, the delivered outcome may differ. Per-task notifications stay
  suppressed for post-finalize stragglers: force-finalize claims every slot's terminal
  notification up front, still-open slots record the forced `FAILED` outcome through the
  same atomic first-wins claim (`TaskRun.trySetTerminalOutcome`) the worker path uses, and
  the recorded outcome can no longer diverge from the notified one.
- **Cooperative-only cancellation by default; opt-in bounded abandon.** A task that never calls
  `checkpoint()`/`awaitCheckpoint()` and ignores `Thread.interrupt()` runs to completion; there
  is no thread isolation for unresponsive task code. Interrupt escalation covers engine task-run
  worker threads (they are tracked on their cancellation token); foreign `LxCancellationTokenInt`
  implementations and interrupt-blind consumer code stay cooperative-only. The opt-in
  `EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS` (`0` = disabled) lets the
  `execution-abandon-watchdog` daemon declare such a run terminal `FAILED`/
  `cancellation-abandoned` after interrupt escalation + grace — the zombie worker keeps running
  detached (worker + permit held until it exits, shared-data writes may land post-finalize), and
  its late completion emits nothing thanks to the exactly-once CAS claims. See
  [core/execution/multi-task-and-cancellation.md](../core/execution/multi-task-and-cancellation.md#abandon-watchdog-opt-in).
- **State tracks consolidated (ki-12 / D6).** The volatile `WorkloadRun.state`/`TaskRun.state`
  mirror fields and their public `setState` writers are gone: `getState()` on both engine-internal
  models now derives from the bound `LifecycleControllerInt` (the same validated transition table
  behind `fetchWorkloadStates()`), with an outcome-derived fallback for unbound instances. The
  scheduler's `taskRunStates` bookkeeping remains as a documented diagnostic-only projection
  (`ExecutionSchedulerInt.fetch*`/`mark*`, separate `TaskRunState` enum, may lag, no production
  consumers). Consumers must still use `fetchWorkloadStates()`/listeners for lifecycle truth.
- **`EXECUTION_MODULE_MAX_WORKLOADS` env cannot express unlimited.** `<= 0` means unlimited only
  for a programmatically constructed `ExecutionModule`; `ExecutionModuleBuilder` rejects env
  values below `1`.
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

### Registry and lifecycle

- **Seeded modules are removable — but bootstrap validates them.** `MainModule`,
  `DebuggingModule`, `FileLoggingModule`, `PerformanceModule`, `ExecutionModule`,
  `CoreLifecycleStatus`, `LxSecretStoreInt`, `LxEnvironmentInt`, and
  `HttpClientModules` (the seeded holder for the three `HttpClient`s) are
  seeded but are **not** fixed roots — a consumer `removeModule`/`replaceModule` can remove them.
  `CoreStarterModule` no longer dies on a null dereference: it validates the seeded modules it
  cannot rebuild (`LxEnvironmentInt` always; `LxSecretStoreInt` on SSL/Vault secret paths;
  `FileLoggingModule`/`MainModule` via post-build guards) and fails bootstrap with a named
  error. Other seeded modules are rebuilt by the builders, recreated by setters, or fixed-root
  protected. Treat removal as consumer misuse — it still breaks the affected phase.
- **No core-level lifecycle gating.** `CoreLifecycleState` now includes `SHUTTING_DOWN` and
  `TERMINATED`, and `ShutdownControllerModule.shutdown` is re-entry safe — a concurrent caller
  gets an in-progress result and a completed shutdown returns the stored result — but the
  status object is still write-only telemetry that gates nothing. Registry mutations stay
  legal during bootstrap and shutdown, a failed bootstrap leaves partially registered modules
  (no rollback), and concurrent bootstrap is unguarded.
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
- **Token owner/revoker strings are unauthenticated claims (SEC-002).**
  `LxTokenManagerInt.issueToken` records the `owner` argument verbatim, and
  `revokeToken`/`revokeTokensForTarget`/`registerPrivilegedRevoker` accept any
  `revoker` string that equals the stored owner or sits in the privileged-revoker
  set — string equality, not authentication. `TokenManagerModule` stays
  domain- and identity-provider-independent, so supplying truthful identities is
  the composition root's responsibility; in-process callers are already trusted
  (they can reach the impl-only privileged token channel by casting to the
  concrete class — see "Root protection is token-gated end to end" above). See
  [core/module-security.md](../core/module-security.md) "Trusted-identity
  boundary".
- **Privileged token/revoker channels are trusted-composition-root only
  (FINAL-SEC-003, Model A — accepted disposition).** Owner and revoker
  strings are trusted claims, not independently authenticated identities:
  `issueToken` records `owner` verbatim and `revokeToken`/
  `revokeTokensForTarget` compare `revoker` by exact string equality against
  the stored owner or the privileged-revoker set — string equality, not
  authentication. `registerPrivilegedRevoker`, `registerPrivilegedTokenType`
  and `issuePrivilegedToken` are impl-only on the concrete
  `TokenManagerModule` (absent from `LxTokenManagerInt`), reachable only by
  an in-process cast — the same trust model as `storeFixedRootModule`.
  `RegistryBootstrapModule.issueRootUnlockToken` is the authorized
  production caller for privileged token operations and the designated
  composition-root site for privileged-revoker registration; it currently
  registers no privileged revoker, and no other production code calls
  `registerPrivilegedRevoker`. In-process callers are already trusted, so
  the boundary is stated, not enforced — no security-context or credential
  machinery is added (Model B was explicitly rejected). See
  [core/module-security.md](../core/module-security.md) "Trusted-identity
  boundary".
- **RESOLVED (final-sec-002): foreign `LxTokenInt` user code no longer runs
  under registry `MUTATION_LOCK`.** `RegistryModule` now resolves token
  applicability (`isUnlockTokenApplicable` → scope binding plus the ROOT
  privileged-type stamp check) strictly BEFORE acquiring the registry
  monitor on every token path (`requestUnlock(token)`, `mutateUnlocked`,
  `applySeedBatch`). A foreign `getScope()`/`permits()` implementation can
  still run arbitrary code — that remains the same trusted-input class as
  the owner/revoker boundary — but only lock-free, so a blocking
  implementation stalls its own call, never the registry's mutations. See
  [core/module-security.md](../core/module-security.md) "SPI invocation
  boundary".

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
  escapes (Spring `Ssl` API, `HttpRequest` URI/header construction, Jackson parsing, env
  parsing). Strings cannot be cleared on the JVM.
- **`OUTPUT_LOCK` still serializes console writes and the file enqueue.** Blocking file I/O
  no longer runs inside the lock — `FileLoggingControllerModule` installs
  `AsyncFileLogSinkModule`, an ordered bounded-queue (capacity 8192) wrapper drained by a
  daemon writer thread, so `fileSink.print` under `OUTPUT_LOCK` is a bounded enqueue (see
  [core/logging/FileLogging.md](../core/logging/FileLogging.md)). The lock still covers the
  console/primary sink write and the enqueue itself; a full queue applies backpressure — the
  blocking put parks the `OUTPUT_LOCK` holder until the writer drains — and orderly shutdown
  drains before the run-directory rename, while a hard JVM kill can lose the queued-but-unwritten
  tail.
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
- **Committed example credentials.** An old docker env example (removed in the docs
  reorganization) contained two real Vault service tokens pasted as "practical examples";
  both were already revoked and GitHub secret-scanning alerts #1/#2 are resolved as
  `revoked`. Rule going forward: examples and docs use placeholders
  (`hvs.xxxxxxxxxxxx`) or already-revoked tokens only — never a live credential, and
  git history is public forever once pushed.

### Runtime resilience

- **OOM handling is a minimal cut, not a degraded mode.** Core now catches
  `OutOfMemoryError` on the execution/terminal hot paths, flips
  `ModuleManager.isOutOfMemoryDetected()` on first detection, emits exactly one bounded
  emergency report (`RuntimeDegradedModeModule` — quiet `ProcessingResult` with a
  preallocated `System.err` fallback), and sheds observability work (task/workload emit
  bridge, `PerfMetricsFacade.record*`, progress-session creation) while the flag is set.
  What is still missing is a real degraded state: no memory reserve, no admission freeze,
  no per-module shed policies — under true heap exhaustion the bounded report path can
  still fail, and engine work continues after an OOM. Operators may prefer JVM-level
  fail-fast via `-XX:+ExitOnOutOfMemoryError` and `-XX:+HeapDumpOnOutOfMemoryError`
  (see [platform-support.md](platform-support.md#out-of-memory-behavior)); a full
  degraded-mode design remains a separate future initiative.

## Intentional bounds and fail-fast limits (2.0.0 hardening)

The release-hardening wave added explicit residency bounds and fail-fast caps across the
terminal, execution, registry, and logging paths. Every bound below is a declared contract —
the overflow behavior is intentional, not a defect:

- **Terminal command/chain concurrency cap.** `TERMINAL_MAX_CONCURRENT_COMMANDS` (default
  `32`, `>= 1`, parsed all-or-nothing like its siblings — it is the tenth
  `TerminalConfigurationsModule` knob) bounds process-wide in-flight command threads and
  `&&`/`&&*` chain threads through `TerminalConcurrencyGateModule`'s `AtomicInteger` permit
  counter. The gate additionally live-resolves the same env name on every acquire, so an
  `$ env-edit` applies immediately without `$ rb-modules`; an invalid value degrades to the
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
    via `ModuleManager.getExecutionModule()` (env edits need a `$ rb-modules`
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
  - async file-log sink queue: capacity 8192 with the per-category overflow policy described
    in the `OUTPUT_LOCK` bullet above (CORE audit events block; routine entries evict
    oldest non-CORE).
- **`fetchInteractiveInput()` now defaults to `false`.** A command that reads stdin MUST
  override it to `true` or it loses interactive-input eligibility — this is the replacement
  for the deleted `LxNonInteractiveCommandInt` marker and a deliberate BC break. Former
  non-interactive implementers need no change. See
  [migration](../guides/migration.md) §11.2.
- **Env-var module-prefix rename.** Bare SSL/Vault/debugging/main/performance variable names
  were renamed to `<MODULE>_MODULE_*`; secret-store keys (`KEY_STORE_PWD`,
  `TRUST_STORE_PWD`, `NTW_VAULT_SECRET_*`) deliberately kept their names — env names and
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

## Release publication is not yet complete

The Maven build is prepared for open-source release quality, but publication still requires external
namespace verification, credentials/signing setup, repository visibility decisions, and a release
workflow execution.
**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-22
