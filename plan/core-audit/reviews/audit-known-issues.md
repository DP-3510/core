# Audit — Known Issues & Docs Truth (core 2.0.0-beta-01-SNAPSHOT)

**Scope:** `docs/operations/known-issues.md` (all 426 lines), `docs/guides/migration.md` (esp. §11), `docs/operations/platform-support.md`, TODO/deprecated scan of `core/src/main`. All claims spot-checked against code.

## Findings (severity-ranked)

### CRITICAL — none

### HIGH

**H1 — known-issues.md overstates the non-idempotent retry risk (stale, security-relevant).**
`docs/operations/known-issues.md:357-364` states the default retry policy retries "every failure class … **including non-idempotent requests** — exactly as before" and that "restricting the allowlist is the operator's **only** lever against retrying non-idempotent requests." This is false: `HTTP_REQUESTS_RETRY_NON_IDEMPOTENT_METHODS` defaults to `false` (`core/.../builders/env/modules/ClientsModuleBuilder.java:176-179`, `core/.../modules/ClientsModule.java:64-67,115`), so POST-like requests are **single-attempt by default**; even when opted in, non-idempotent methods retry only provably pre-send failure stages (`core/.../tools/network/NetworkRequestSenderModule.java:309-316, 533-558`). Consumer impact: operators reading the doc believe non-idempotent retry is on by default and that the stage allowlist is the only mitigation — the actual posture is safer but the documented knob (`HTTP_REQUESTS_RETRY_NON_IDEMPOTENT_METHODS`) is missing from the section entirely.

### MEDIUM

**M1 — "no @Deprecated members left" is false.**
`known-issues.md:11-12` claims "There are no `@Deprecated` members left in the codebase." `ModuleManager.getExecutionWorkerPool()` is `@Deprecated` (`core/.../core/ModuleManager.java:923-937`) — a dangerous-use internal wiring surface that lets callers bypass workload validation and shut the whole pool down. `migration.md:198` documents it correctly, so the two docs contradict. Consumer impact: a consumer that greps for `@Deprecated` to confirm API surface will find an undocumented-in-known-issues hazard; a downstream repo can still call it and orphan `activeRuns`.

**M2 — Java build-range claim is stale in two docs.**
`migration.md:36` and `migration.md:600` and `platform-support.md:23` claim the Maven enforcer requires Java `[21,22)`; the pom enforces `[21,)` (`core/pom.xml:180-185`). Consumer impact: consumers on Java 22+ are told builds are rejected when they are not — misleading compatibility guidance.

**M3 — `--change-args` "inert" bullet is misworded; the literal behavior differs.**
`known-issues.md:70-71` says "`--change-args` typed at the approval prompt with **zero** supplied arguments is inert — no approval is requested." Literally typed **at the approval prompt**, a bare `--change-args` (no pairs) is an *invalid answer* that consumes an attempt (`TerminalApprovalControllerModule.java:484-491`, counted at `:437-438`, capped by `TERMINAL_APPROVAL_MAX_ATTEMPTS`). The inert case is `cmd --change-args` with zero supplied args on the **command line** (`ChangeArgsMetaFlagModule.java:92-95` returns `continueOutcome`; `migration.md:538-540`). Consumer impact: doc describes the wrong surface; a consumer scripting approval prompts sees unexpected attempt consumption.

### LOW

**L1 — Jackson BOM version stale.** `migration.md:38` and `:603` say `jackson-bom:3.3.0`; the pom imports `3.3.1` (`core/pom.xml:86-87`). Trivial but a literal claim.

**L2 — Undocumented continuation edge: `&&`/`&&*` fragment gluing is prevented by a padded space.** Known-issues `known-issues.md:75-79` documents that enhanced-mode `\` joins **without** a space (`loa\`⏎`d-data` → `load-data`), but `TerminalInputStreamModule.padContinuationOperatorSeparation()` (`TerminalInputStreamModule.java:783-812`) appends one space when the accumulated line ends in a bare `&&`/`&&*` token — so `ping &&\`⏎`deploy` → `ping && deploy`, not `ping &&deploy`. Correct behavior, but it is an unlisted exception to the documented no-space join rule.

**L3 — Degraded chain-execution path silently skips arg-bearing invocations.** `TerminalChainExecutorModule.execute(TerminalCommandChain)` (null-approvals degraded path, javadoc `TerminalChainExecutorModule.java:55-59`) applies `approved==true` or empty-arg-map dispatch and marks everything else NOT-RUN **without prompting**. No doc mentions that programmatic/degraded chain execution silently drops unapproved arg-bearing segments. Consumer impact: a consumer driving `execute` without collected approvals gets silent skips rather than prompts — surprising and undocumented.

**L4 — `$`-prefix bypasses the interactive-input guard for ANY command, not just `$ interrupt`.** `TerminalModule.processTerminalInput` (`TerminalModule.java:766-777`): while an interactive command holds the input slot, any `$`-prefixed line is parsed and dispatched rather than routed as a command answer. Known-issues documents cooperative interruption (`:57-61`) but not that all `$` lines bypass the guard — typing `$ anything` during a prompt dispatches a new command instead of answering. Undocumented edge.

### INFO (verified accurate — no action)

- Trust-all Vault fallback double opt-in verified: `BUILD_TRUST_EVERY_ONE_HTTP_CLIENT`, `TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE`, `TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED` all default `false` (`ClientsModuleBuilder.java:149-157`); `TrustEveryOneHttpClientImpl` exists (`tools/network/TrustEveryOneHttpClientImpl.java`). Note: `CUSTOM_/DEFAULT_HTTP_CLIENT_FALLBACK_ENABLED` default **true** (`:134,143`) — consistent with the doc's "only trust-every-one pair is off."
- Permit-not-enforced-on-cancel claim verified (`ExecutionWorkerPoolModule.java:506-558`, incl. OOM paths).
- `EXECUTION_MODULE_MAX_WORKLOADS` env rejects `< 1` (`ExecutionModuleBuilder.java:46-49`); programmatic `<=0` semantics consistent.
- Terminal daemon default true; `stop()` closes the session input stream (`TerminalModule.java:125-126, 566, 588-633`); `initTerminal(false)` exists (`ModuleManager.java:1133-1138`).
- Progress defaults 240/360/71/8 rows verified (`ProgressModule.java:33-40`); 80-col console fallback verified (`ConsoleControllerModule.java:67,86`).
- Terminal caps 16/64/3 verified (`TerminalConfigurationsModule.java:34-36`, `TerminalConfigurationsModuleBuilder.java:96-98`); `&&`/`&&*` gating verified (`TerminalChainExecutorModule.java:35-46`, `ChainGate.java:17`).
- File-logging layout `current-run[-N]` → `[!]yyyy.MM.dd-NN`, `<run>` legacy recognition verified (`LogSessionDirectoryNaming.java:22-27, 39-69`); `AsyncFileLogSinkModule` queue capacity 8192 verified (`AsyncFileLogSinkModule.java:21`).
- Platform-support claims verified: `stty`/`/dev/tty` (`SttyCommandExecutorModule.java:16,60`; `ConsoleControllerModule.java:175,890`), no `module-info.java` (none found), docker `tty: true`/`stdin_open: true` (`docker/java-21/docker-compose.yml:10-11`), OOM cut (`RuntimeDegradedModeModule`, `ModuleManager.isOutOfMemoryDetected`), japicmp advisory (`core/pom.xml:292-335`).
- `registry-unlock` reserved-type rejection, `OwnerCredentialSecurityPolicyModule` on SECRET_STORE/TOKEN_STORE, `resetForTests` — all present (`RegistryUnlockTokenTypeModule.java`, `SecretManagerModule.java:47`, `TokenManagerModule.java:119`, `ModuleManager.java:166-174`, `ModuleManagerModule.java:763-767`).
- TODO/FIXME/XXX/HACK scan of `core/src/main`: **zero genuine markers** — all hits are `DEBUGGING_MODULE` name false positives or audit-traceability tags (`BUG-002`/`BUG-004` comments referencing closed findings, e.g. `NetworkRequestSenderModule.java`, `ClientsModule.java`).
- Deprecated/superseded surface: exactly one `@Deprecated` (M1); `LxAppStarterInt` retained with no implementor as documented (`interfaces/lifecycle/LxAppStarterInt.java:17`); `Processing` marker kept extending `LxProcessingInt` (`interfaces/lifecycle/Processing.java:12`) — both documented in migration §5.2.
- Migration §11 sample verified accurate: `LxCommandInt.processing(invocation)`/`fetchInteractiveInput` default-true contract, meta flags `-y`/`--help`/`--opt`/`--change-args`, undeclared-arg rejection (`TerminalCommandLineParserModule`, `ChangeArgsMetaFlagModule.java:142`), command inventory in `CommandSetterModule.java:83-142` (`$ rb-modules`, `$ log-sessions`, `$ exe-stats`, `$ exe-status`, `$ term-stats` all registered; no `rb-config`).
- `setBuildInCommands` kept claim verified (`CommandSetterModule.java:58`, called from `TerminalModule.java:208`); JUnit 6.1.3 via Boot BOM (CHANGELOG.md:675); Surefire/enforcer/plugin claims consistent.

## Count by severity

| Severity | Count |
|---|---|
| CRITICAL | 0 |
| HIGH | 1 |
| MEDIUM | 3 |
| LOW | 4 |
| INFO | 13 verified-accurate claims |

## Top findings

1. **H1** — known-issues.md:357-364 wrongly claims non-idempotent requests are retried by default and that the stage allowlist is the only lever; `HTTP_REQUESTS_RETRY_NON_IDEMPOTENT_METHODS` (default `false`) is the actual gate.
2. **M1** — known-issues.md:11-12 "no `@Deprecated` members left" contradicted by `ModuleManager.getExecutionWorkerPool()` (`ModuleManager.java:930`), which is also a dangerous-use public surface.
3. **M2** — Java enforcer range `[21,)` in `core/pom.xml:181` vs `[21,22)` claimed in migration.md:36 and platform-support.md:23.
4. **M3** — known-issues.md:70-71 `--change-args` "inert" bullet misattributes command-line semantics to the approval prompt, where bare `--change-args` is an invalid answer consuming an attempt.
5. **L3** — degraded `TerminalChainExecutorModule.execute(chain)` silently skips unapproved arg-bearing segments with no prompt and no documentation.
