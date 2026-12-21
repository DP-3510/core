# Section — core bootstrap integration, versioning, documentation, and verification

Ownership: core bootstrap usage of the progress tool, core version bump to `1.5.1-beta-01-SNAPSHOT`, documentation/examples/versioning narrative, and core verification strategy. This section does not implement the reusable progress primitive itself; it defines the exact bootstrap-facing behavior that the primitive must support and how core uses it.

Reconciliation note: this file is detailed ownership input. Where `sections/master-reconciliation.md` exists and conflicts, that file is binding. In the current approved plan, the master supersedes this section's proposed external bootstrap-interruption checkpoints/cancellation behavior and green/yellow failure visualization. The master retains the 13-unit bootstrap model, aggregate skipped-step semantics, module-based progress-controller wiring, single final colored progress emission, versioning recommendation, documentation surface, and verification strategy as planning input.

Primary evidence: `core/src/main/java/io/github/dp3510/core/main/CoreStarter.java:55-148`, `core/src/main/java/io/github/dp3510/core/main/CoreBootstrap.java:27-48`, `core/src/main/java/io/github/dp3510/core/builders/ModuleBuilderController.java:39-149,234-258`, `core/src/main/java/io/github/dp3510/core/tools/debugging/ProcessingResult.java:61-70,241-256`, `core/pom.xml:8-11,83-89`, `core/src/main/resources/core-version.properties:1`, the two research artifacts under `plan/terminal-progress-output/research/`, and the sibling primitive contract proposal at `plan/terminal-progress-output/sections/core-progress-architecture.md`.

## 1. Bootstrap integration design decision

### 1.1 Decision: behavior-preserving pre-terminal renderer fallback, not early console or terminal-first

Use the reusable progress state/session model with a **pre-terminal renderer selected through the progress module** for core bootstrap. Do not install `ConsoleController` early and do not start the terminal before bootstrap.

Exact behavioral meaning:

1. `CoreStarter` creates one bootstrap-scoped progress session before the first bootstrap unit.
2. The session uses the same immutable progress state, percentage calculation, color formatting, terminal outcome semantics, and final `ProcessingResult` emission logic as the reusable progress tool.
3. Because the terminal is not active yet, bootstrap uses the primitive's pre-terminal fallback path: `PreTerminalProgressRenderer` in live mode when a real console/TTY is available and in no-output mode when it is not; `SimpleTerminalProgressRenderer` remains the safety/simple fallback owned by the resolver. It never activates the terminal-footer renderer before `Terminal.start()`.
4. The pre-terminal TTY renderer may redraw one line with carriage return, but it must not use cursor positioning, ANSI erase sequences, input ownership, or bottom/footer claims. Each live write is one synchronized `LogOutput.printCommandOutput(...)` string of the form `\r` + progress line padded to the previous visible width + `\r`, so the cursor returns to column zero. Operational logs may overwrite the transient line; the next progress update redraws it on the current fresh line. Partial frames must not interleave with operational logs.
5. The no-output pre-terminal mode and simple renderer intentionally emit no live frames. They track state and rely on the final `ProcessingResult` for visible output in CI, redirected-output, detached-container, and simple-terminal contexts.
6. Live frame bytes bypass `ProcessingResult` and file logging. Primitive update methods may return muted `INFO` results because that is their task-facing contract, but bootstrap adds no additional per-unit `MESSAGE`/error output. The final state is emitted through `ProcessingResult` as required and honors the normal status-based output toggles.
7. Bootstrap progress is finished and deactivated before `CoreBootstrap` optionally calls `ModuleManager.initTerminal()` or `Terminal.start()`.
8. Bootstrap progress never reads from `System.in`, never creates a second `ConsoleController`, never calls `ModuleManager.initTerminal()`, and never changes the existing terminal startup order.
9. Renderer failure must never fail core bootstrap. If live rendering is unavailable, the progress session degrades to state-only/no-op rendering while final `ProcessingResult` emission is still attempted.

### 1.2 Why the alternatives are rejected

| Alternative | Decision | Rationale |
| --- | --- | --- |
| Safe fallback / pre-terminal renderer | **Selected** | Preserves the documented and existing order where `CoreBootstrap.start()` runs `CoreStarter` first and starts the terminal only after successful startup (`CoreBootstrap.java:29-42`). It still satisfies the user requirement that core bootstrap visibly use the progress tool because the same state machine and visual bar formatter are used, with a single-line pre-terminal renderer on a TTY and explicit simple degradation elsewhere. |
| Early shared console installation | Rejected | `ConsoleController` installation redirects process streams, enables raw input, registers restore hooks, and is currently owned by `Terminal.start()`. Installing it before bootstrap would create process-wide input/output ownership before terminal command/module readiness and would require a terminal-injection redesign to avoid double installation. The user did not require input-adjacent bootstrap footer positioning strongly enough to justify that behavior change. |
| Terminal-first bootstrap | Rejected | Starting terminal input before core startup changes command availability, scanner ownership, module readiness, process lifecycle, and documented layering. It directly contradicts the current integration shape where applications may bootstrap core without terminal and start terminal later. |
| No visible bootstrap progress | Rejected | Violates the explicit user-confirmed requirement that core bootstrap visibly use the progress tool. |

### 1.3 Exact renderer behavior in bootstrap scope

The bootstrap renderer is the progress primitive's pre-terminal/simple renderer implementation, not a bootstrap-specific reimplementation of formatting. The bootstrap-specific part is only orchestration of milestones and outcomes.

Required behavior:

1. Render an initial `0%` state when the session starts if the selected renderer supports live pre-terminal output; the simple renderer performs no live write.
2. Invoke exactly one progress state update after each visible unit transition for units 1 through 12. Whether that update redraws the single TTY line or is a no-op in simple mode is renderer-owned.
3. When six full-bootstrap units are skipped in basic mode, invoke one aggregate state update at the resulting percentage instead of six repeated updates.
4. Do not invoke a separate live update for final unit 13. Final unit 13 is committed only by the final `ProcessingResult` emission, avoiding duplicate final 100% output.
5. Do not emit an independent final renderer frame for normal, interrupted, or failed outcomes. The outcome-colored final line is carried by the final `ProcessingResult` emission.
6. Before that final result is constructed, live pre-terminal deactivation must clear the transient TTY line without printing another bar or newline: carriage return, overwrite the visible line width with spaces, carriage return. This whitespace-overwrite clear is permitted only for a live TTY renderer and only so the final log starts at a clean line position. Simple-mode deactivation is a no-op.
7. Check primitive update/finalization results inside the bootstrap controller and degrade rendering on failure, but do not turn rendering failure into bootstrap failure and do not add routine per-unit operator messages.
8. Do not write ANSI cursor-position or erase control sequences in bootstrap scope. Carriage return and the whitespace-overwrite clear are permitted only in live pre-terminal TTY rendering; both are forbidden in the final rendered message.
9. Live frames are not file-logged. Final `ProcessingResult` output follows normal console/file output toggles; file logging strips ANSI color attributes but not cursor sequences, which is why cursor sequences are forbidden in the final rendered line.

## 2. Exact deterministic milestone model

### 2.1 Scope: one `CoreStarter`-scoped bar

There is exactly one progress session per `CoreStarter.processing(...)` invocation. Its logical owner/name is `core-bootstrap`.

`CoreBootstrap` does **not** create a second facade-scoped bar. It delegates core startup to `CoreStarter`, so users of the facade see the same one bar. Optional terminal startup is outside the bar because:

1. terminal startup is optional and facade-owned;
2. `Terminal.start()` is asynchronous and returns `void`, so bootstrap cannot honestly measure terminal enablement;
3. preserving existing behavior requires terminal startup to remain after core startup;
4. treating terminal startup as core progress would make direct `CoreStarter` and facade behavior inconsistent.

Upper layers may later create their own layer-scoped sessions, but they are outside this section.

### 2.2 Total units and percentage

Use a static superset model with `13` total units. Do not dynamically enlarge the total after reading `CORE_AUTO_START`, because that would visually regress percentage. Do not use a two-bar basic/full model because it complicates final-emission ordering and duplicates completion output. `CORE_AUTO_START` defaults to `false` when not explicitly configured, so the basic branch is the default bootstrap shape.

Percentage is integer floor arithmetic:

```text
percent = floor((completedUnits + skippedUnits) * 100 / 13)
```

Normal successful completion reaches exactly `100` by completing final unit 13. Skipped units count toward scope completion only when `CORE_AUTO_START=false` intentionally skips full-bootstrap units 7 through 12. The immutable state must separately expose `completedUnits`, `skippedUnits`, and `totalUnits`; normal completion may clamp/force final percent to 100 only when all units are already resolved, and it must not rewrite the completed/skipped counters. The bar itself does not need a separate skipped color.

Expected state percentages for a full bootstrap are as follows; they are visible as live percentages only when the selected renderer supports live output:

| Unit | Percent |
| ---: | ---: |
| 0 initial | 0% |
| 1 | 7% |
| 2 | 15% |
| 3 | 23% |
| 4 | 30% |
| 5 | 38% |
| 6 | 46% |
| 7 | 53% |
| 8 | 61% |
| 9 | 69% |
| 10 | 76% |
| 11 | 84% |
| 12 | 92% |
| 13 final | 100% |

The `38%` value at unit 5 matches the visual style of the requested example without treating the example's bar width as authoritative. Bar width and adaptive-width policy remain owned by the progress primitive section.

### 2.3 Unit table and exact advancement points

A unit is advanced when the corresponding controller-level attempt has returned, regardless of whether that attempt succeeded. This measures completed bootstrap execution scope, not success; failure is represented by the terminal outcome/color. If an exception prevents an attempt from returning at all, progress remains at the previous unit and the outer failure path finalizes it.

| Unit | Canonical milestone | Exact `CoreStarter` advancement point | `CORE_AUTO_START=false` behavior |
| ---: | --- | --- | --- |
| 1 | `environment-selected` | Immediately after `ModuleManager.setEnvironment(currentEnvironment)` | Completed |
| 2 | `basic-configurations-attempted` | Immediately after `buildBasicConfigModules(currentEnvironment)` returns, even when unsuccessful | Completed |
| 3 | `basic-tools-attempted` | Immediately after `buildBasicToolsWithResult()` returns, even when unsuccessful | Completed |
| 4 | `file-logging-start-attempted` | Immediately after `fileLoggingController.startWithResult()` returns when unsuccessful; on success, immediately after the controller is stored in `ModuleManager` | Completed |
| 5 | `basic-start-milestone-reached` | After lifecycle is set to `BASIC_STARTED`, the controller is stored, and `<=== L0 CORE STARTED ===>` has been emitted | Completed |
| 6 | `auto-start-scope-decided` | Immediately after reading `ModuleManager.getMainConfigurations().CORE_AUTO_START` and before branching | Completed |
| 7 | `additional-configurations-attempted` | Immediately after `buildAdditionalConfigModules(currentEnvironment)` returns | Skipped as a scope-complete unit |
| 8 | `environment-secrets-load-attempted` | Immediately after `loadEnvSecretsWithResult()` returns | Skipped as a scope-complete unit |
| 9 | `default-http-client-build-attempted` | Immediately after `buildDefaultHttpClient()` returns | Skipped as a scope-complete unit |
| 10 | `trust-every-one-http-client-build-attempted` | Immediately after `buildTrustEveryOneHttpClient()` returns | Skipped as a scope-complete unit |
| 11 | `remote-secrets-load-attempted` | Immediately after `loadRemoteSecretsWithResult()` returns; the conditional early custom-client attempt is inside this interval but is not a unit | Skipped as a scope-complete unit |
| 12 | `configured-http-clients-build-attempted` | Immediately after `buildHttpClientsWithResult()` returns | Skipped as a scope-complete unit |
| 13 | `core-start-completion-finalized` | Not rendered as an ordinary live update. Completed only inside normal finalization after the final lifecycle/result decision is known | Completed in both successful modes |

Important feature-skip rules:

1. When `CORE_AUTO_START=false`, mark units 7 through 12 as skipped in one aggregate transition, then finalize unit 13. The resulting counts are `completedUnits=7`, `skippedUnits=6`, `totalUnits=13`.
2. When `CORE_AUTO_START=true`, all units 1 through 13 are completed and `skippedUnits=0`.
3. Feature-disabled inner work does not change the unit count. Examples: environment secret loading may intentionally skip local store-password loading when SSL is disabled or Vault is enabled; remote secret loading may intentionally skip remote loading when SSL or Vault is disabled; a client builder may return success because that client is not configured. The controller invocation still happened and the unit is complete.
4. The conditional early custom-client attempt is never a required unit and its ignored failure never directly finalizes progress as failed. It is only part of the time interval before the remote-secrets unit.
5. `ModuleBuilderController` construction, `FileLoggingController` construction, `DataLoadController` construction, and module/secret-manager retrieval are not separate units; they belong to the interval of the next controller-level attempt. If one throws before that attempt returns, the outer catch finalizes at the previous unit.
6. If bootstrap fails before the auto-start decision, units 7 through 12 are neither completed nor skipped; they remain incomplete in the final state.

### 2.4 Bootstrap-owned orchestration module

Add one bootstrap-specific production module:

```text
core/src/main/java/io/github/dp3510/core/main/CoreBootstrapProgressController.java
```

Responsibilities:

1. Own the `13`-unit canonical sequence and expose controlled operations for start, advance, aggregate skip, normal completion, interrupted completion, and failed completion.
2. Compose one reusable `LxTerminalProgressInt` session; do not duplicate bar formatting, ANSI color placement, state transition rules, or renderer selection logic inside `CoreStarter`.
3. Ensure `ModuleManager.initTerminalProgressController()` before session creation, then obtain the default session through `ModuleManager.getTerminalProgressController().startStepProgress("core-bootstrap", 13)` so renderer selection and one-active-session ownership remain primitive-controlled.
4. Convert primitive-specific session creation into bootstrap usage so `CoreStarter` remains an orchestrator rather than a renderer.
5. Add no routine per-unit `MESSAGE`/error output and ensure final outcomes produce exactly one progress `ProcessingResult`.
6. Treat rendering degradation as non-fatal to bootstrap.

The primitive section fixes the names `LxTerminalProgressInt`, `TerminalProgressState`, `TerminalProgressController`, `PreTerminalProgressRenderer`, and `SimpleTerminalProgressRenderer`. For this bootstrap design, that contract must support the following behavior exactly:

1. step-based immutable state with completed, skipped, total, percent, outcome, and rendered final line;
2. sticky interrupted state once interruption is marked;
3. normal completion, explicit final interrupted completion, and failed completion methods returning `ProcessingResult` carrying the immutable state;
4. aggregate skipped-step accounting through `advanceSkippedSteps(6)` so units 7 through 12 can be counted once without six visual updates;
5. pre-terminal/simple renderers suitable for bootstrap as described in section 1;
6. final rendering that can be embedded as text in a `ProcessingResult` message without cursor-control sequences;
7. no use of records, streams, lambdas, `Optional`, or enhanced-for in production implementation.

If the primitive contract does not yet expose skipped-step accounting or explicit final interrupted completion, those are required master-plan amendments rather than bootstrap-specific reimplementations.

`CoreStarter` should call the bootstrap controller at the exact points in the unit table. `CoreBootstrap.java` should remain structurally unchanged unless a trivial import/flow adaptation is unavoidable; the intended design requires no facade production change.

### 2.5 Exact `CoreStarter` wiring shape

`CoreBootstrapProgressController` exposes this bootstrap-facing operation set:

1. a no-argument constructor that defers default session creation to `start()` and never lets renderer construction failure escape as a bootstrap exception; construction itself emits nothing;
2. one public injection constructor accepting `LxTerminalProgressInt`, so unit tests can substitute a deterministic fake;
3. `start()` — creates/uses the primitive session when needed and performs the initial live render when the selected renderer supports one;
4. `advance()` for units 1 through 12 — a controlled visual state mutation;
5. `skipFullBootstrapUnits()` for the six-unit aggregate skip — exactly one primitive state mutation;
6. `completeNormally()`, `completeInterrupted()`, and `completeFailed()` — each freezes state, deactivates rendering, and returns/emits exactly one `ProcessingResult` carrying the final immutable state.

The `void` visual-mutation methods are a deliberate narrow exception for high-frequency rendering state changes; they are not bootstrap business operations and must not add routine `MESSAGE` result noise. Underlying primitive update methods may return muted `INFO` results according to the primitive contract; the bootstrap controller checks them internally for degradation. Every semantic terminal outcome still returns `ProcessingResult`. All controller methods catch their own progress/renderer exceptions and degrade internally; progress code must never throw into `CoreStarter`'s outer bootstrap catch.

`CoreStarter.processing(...)` uses this control flow:

1. Keep the existing `currentEnvironment` selection line before the `try` block unchanged.
2. As the first operation inside the existing `try` block, invoke `ModuleManager.initTerminalProgressController()`, create the bootstrap progress controller, and call `start()` so the initial 0% state exists before environment selection and is live-rendered when the selected renderer supports live output.
3. Before each boundary listed in section 3.2, call the private helper `finishInterruptedBootstrap(...)` when the thread interrupted flag is set. The helper sets lifecycle `FAILED` with interruption text, calls `completeInterrupted()` so the red final progress result is emitted, and returns the bootstrap-level warning result. The helper does not clear the interrupt flag.
4. After every advancement point listed in section 2.3 — including environment selection, the basic milestone, and the auto-start decision as well as controller-level attempts — call `advance()` before the existing result/branch gate. Do not invent new validation gates. At the existing result gates, apply the interruption-before-failure precedence in section 3.2. This is why an unsuccessful but completed attempt is included in the final percentage.
5. At each existing failure gate, preserve the existing lifecycle update and return message exactly, inserting only `bootstrapProgressController.completeFailed();` between them.
6. Extract `ModuleManager.getMainConfigurations().CORE_AUTO_START` into a local boolean, advance unit 6, and only then branch. In the basic branch, call `skipFullBootstrapUnits()` immediately after the auto-start decision, perform the pre-completion interruption check, call `completeNormally()`, then return the existing basic-success result.
7. In the full-success path, set lifecycle `STARTED`, call `completeNormally()`, then emit the existing layer-end and bootstrap-success results in the order fixed in section 4.2.
8. In the outer catch, preserve the existing lifecycle/exception result and insert only failed progress finalization before the exception result, unless interruption finalization already occurred at an earlier boundary.

This wiring avoids duplicated final-message construction in `CoreStarter`: final progress messages are owned by the bootstrap progress controller, while bootstrap-level results keep their existing texts.

## 3. Interruption and failure semantics

### 3.1 Existing `$ interrupt` semantics remain unchanged

Do not wire `$ interrupt` into bootstrap. The terminal still starts only after bootstrap, and `$ interrupt` still targets only the active terminal command thread through the existing `TerminalCommandController` path. No command registration, command-controller contract, scanner behavior, or interruption hook ordering is changed by bootstrap progress.

Bootstrap interruption means ordinary cooperative Java thread interruption of the thread executing `CoreStarter.processing(...)`, detected at explicit bootstrap boundaries. This is additive behavior for a previously undefined external-interruption case; it is not a reinterpretation of `$ interrupt`.

### 3.2 Exact interruption detection rules

Check `Thread.currentThread().isInterrupted()` without clearing the flag at these boundaries:

1. before unit 1 environment selection;
2. before the coupled basic-module pair (units 2 and 3);
3. before file-logging startup (unit 4);
4. before the basic-start milestone (unit 5);
5. before entering full bootstrap after the auto-start decision (unit 7);
6. before each full-bootstrap controller invocation for units 7 through 12;
7. before final completion unit 13.

Use these exact phase labels in interruption messages:

| Checkpoint before | Exact `nextPhase` label |
| --- | --- |
| unit 1 | `environment selection` |
| units 2-3 | `basic configuration and tool building` |
| unit 4 | `file logging startup` |
| unit 5 | `basic start completion` |
| unit 7 | `additional configuration building` |
| unit 8 | `environment secrets loading` |
| unit 9 | `default HTTP client building` |
| unit 10 | `trust-every-one HTTP client building` |
| unit 11 | `remote secrets loading` |
| unit 12 | `configured HTTP client building` |
| unit 13 | `core start completion` |

Do not insert a check between basic configuration building and basic tools building. Those two attempts intentionally both run before either result is validated (`CoreStarter.java:65-70`), and preserving that behavior matters more than stopping between two quick coupled operations.

At every existing post-attempt validation gate — after unit 3 for the coupled basic pair and after units 4 and 7 through 12 — use this precedence:

1. advance the unit because the attempt returned;
2. if the thread interrupted flag is set, finalize as interrupted;
3. otherwise evaluate the operation result and finalize as failed when unsuccessful.

There is intentionally no separate post-unit-2 interruption gate, because that would split the coupled basic pair. When interruption is detected at a post-attempt validation gate, the reported `<nextPhase>` is the phase that would have started next, not the phase whose attempt just completed. For unit 4, a successful controller must be stored in `ModuleManager` before the interruption/failure gate is evaluated, so interruption cannot strand a started file-logging controller outside module ownership. This deterministic precedence means an explicit cancellation request wins over a failure result at the same validation boundary. It is only applicable to the newly defined external-interruption path and does not alter normal success/failure behavior.

Interruption during unit 12 or earlier leaves final unit 13 incomplete. Therefore interrupted progress normally remains below 100%. Once normal finalization of unit 13 has started, no further interruption check is inserted; completion is already inevitable at that point.

### 3.3 Exact interrupted completion outcome

Interrupted bootstrap completion is not success and is not ordinary failure:

1. progress state outcome: `INTERRUPTED`;
2. percentage: latest effective percentage, never forced to 100%;
3. color: progress `#` cells and numeric percentage red; dots/brackets remain default-colored;
4. final progress result: unsuccessful `ProcessingResult<TerminalProgressState>` with `LogStatus.WARNING`, carrying the immutable final state as data;
5. lifecycle state: existing `CoreLifecycleState.FAILED` with message `Core bootstrap was interrupted before [<nextPhase>].` — do not add a new lifecycle enum value in this initiative;
6. bootstrap return: unsuccessful `ProcessingResult<Boolean>` with `LogStatus.WARNING` and message `Core bootstrap was interrupted before [<nextPhase>]. Core startup was stopped.`;
7. the thread interrupt flag is not cleared by core.

Interruption finalization ordering:

1. set lifecycle `FAILED` with the interruption-specific message;
2. freeze the progress state at the latest effective percentage;
3. deactivate the live/pre-terminal renderer without printing a separate final frame;
4. outside renderer/console locks, construct the final progress `ProcessingResult` with the red final rendered line embedded in its message;
5. return/construct the bootstrap-level warning result after the progress result.

### 3.4 Exact failure semantics, distinct from interruption red

Failure means a bootstrap operation or exception prevented completion without an interruption request. It is visually and semantically distinct from interruption:

1. progress state outcome: `FAILED`;
2. percentage: latest effective percentage, never forced to 100%;
3. color: completed progress `#` cells remain green, the numeric percentage plus `%` is yellow, and dots/brackets remain default-colored, matching the primitive failure-line contract;
4. final progress result: unsuccessful `ProcessingResult<TerminalProgressState>` with `LogStatus.ERROR`, carrying the immutable final state as data;
5. bootstrap return: existing high-level error/exception result with the existing message preserved.

This is deliberately distinct from interruption: red inside the progress bar is reserved for interruption, while failure is communicated by the yellow incomplete percentage, the unsuccessful `ERROR` result, and the red error prefix. Do not recolor failure bold red or magenta; that would confuse failure with interruption or exception output.

Every failure/early-return gate must finalize progress before returning. The gates are:

1. basic configuration or basic tools failure;
2. file-logging startup failure;
3. additional configuration failure;
4. environment-secret loading failure;
5. default HTTP-client build failure;
6. trust-every-one HTTP-client build failure;
7. remote-secret loading failure;
8. final configured HTTP-client build failure;
9. outer `catch (Exception e)` in `CoreStarter.processing(...)`.

Failure finalization ordering at each gate:

1. preserve the existing lifecycle update exactly (`CoreLifecycleState.FAILED` and the existing message);
2. freeze progress at the current effective percentage;
3. deactivate the renderer without a separate final frame;
4. outside renderer/console locks, construct the final failure-colored progress `ProcessingResult`;
5. return the existing bootstrap-level error/exception result unchanged.

The outer catch is always treated as failure rather than interruption unless an explicit boundary checkpoint already finalized interruption before the exception occurred. This avoids hiding unexpected exception diagnostics behind cancellation output.

### 3.5 Progress-tool failure is not bootstrap failure

If a progress update or renderer operation fails, the bootstrap controller degrades to state-only/no-op rendering and continues. Progress is operational observability, not a bootstrap precondition. Only final `ProcessingResult` construction/emission is mandatory semantically; if process output itself is broken, core cannot provide a stronger guarantee than the existing logging boundary.

## 4. Exact final-emission ordering and non-duplication rule

### 4.1 Canonical progress final message

The final progress `ProcessingResult` is the one and only final visual progress emission. Do not print the same final bar independently through the renderer and then again through `ProcessingResult`.

The final rendered line is embedded in a progress-specific message, and the immutable state is carried as result data. Do not use data-output formatting for the whole state object. `CoreBootstrapProgressController` supplies the bootstrap-specific message context, while the primitive remains responsible for state freezing, rendered-line construction, result creation, and emission; if the primitive finalization API cannot accept that context, the master plan must add a narrow message-context parameter rather than making bootstrap duplicate final rendering logic.

Use these message shapes, with values populated from immutable state:

```text
Core bootstrap progress completed. Final state: <rendered-line>; completed [X], skipped [Y], total [13].
Core bootstrap progress was interrupted. Final state: <rendered-line>; completed [X], skipped [Y], total [13].
Core bootstrap progress failed before completion. Final state: <rendered-line>; completed [X], skipped [Y], total [13].
```

These messages deliberately contain the word `progress` and machine counts. They must not reuse these generic bootstrap messages:

```text
Core bootstrap completed successfully.
Core basic bootstrap completed. Full bootstrap is disabled.
Core bootstrap failed while ...
```

`<rendered-line>` may contain ANSI color attributes ending in `m`, but must not contain cursor movement, erase, carriage-return redraw, or other non-color control sequences. It must end with an ANSI reset before the trailing counts so the counts and sentence punctuation are not accidentally colored. File logging therefore receives a plain readable version through the existing color stripping behavior (`FileLogSink.java:152-156`). The normal final result uses standard output through the existing `MESSAGE` path; the interrupted result uses standard output through the existing `WARNING` path; the failure result uses the existing standard-error behavior for `ERROR` results.

### 4.2 Normal full-bootstrap ordering (`CORE_AUTO_START=true`)

After unit 12 succeeds and no interruption is pending:

1. set lifecycle `STARTED` exactly as today;
2. mark unit 13 complete inside the progress state without rendering a separate live 100% frame;
3. deactivate the renderer/live ownership before constructing any final result;
4. construct the successful progress `ProcessingResult` with `LogStatus.MESSAGE`, the all-green final line in the message, and immutable state as data;
5. emit the existing `<=== L0 CORE LAYER LOGS ENDS HERE ===>` message;
6. return the existing `ProcessingResult.success(LogStatus.MESSAGE, "Core bootstrap completed successfully.", true)` unchanged.

This ordering places the final progress result before the layer-end marker while keeping the existing generic bootstrap completion result intact.

### 4.3 Normal basic-bootstrap ordering (`CORE_AUTO_START=false`)

After unit 6 determines that full bootstrap is disabled:

1. mark units 7 through 12 skipped in one aggregate transition and invoke the resulting single progress update;
2. check interruption before final unit 13;
3. mark unit 13 complete inside the progress state without rendering a separate live 100% frame;
4. deactivate the renderer/live ownership;
5. construct the successful progress `ProcessingResult` with `LogStatus.MESSAGE`, all-green final line, counts `completed [7], skipped [6], total [13]`, and immutable state as data;
6. return the existing `ProcessingResult.success(LogStatus.MESSAGE, "Core basic bootstrap completed. Full bootstrap is disabled.", true)` unchanged.

There is no layer-end marker in this path today, so none is added.

### 4.4 Failure ordering

At every failure gate, final progress output comes before the existing higher-level failure result:

1. lifecycle failure update;
2. progress failure finalization and failure-colored final progress `ProcessingResult`;
3. existing high-level error/exception result returned unchanged.

This makes the final visible operational message the actionable bootstrap failure rather than a second generic progress message, while preserving all existing failure text.

### 4.5 Interrupted ordering

At an interruption boundary:

1. lifecycle `FAILED` update with interruption-specific text;
2. progress interruption finalization and red final progress `ProcessingResult`;
3. bootstrap-level warning result.

### 4.6 Facade terminal-start ordering

When `CoreBootstrap.startTerminal(true)` is used, the progress session is already final before terminal initialization. Terminal initialization/start failure remains a facade error exactly as today and does not reopen or recolor the completed core-start progress bar. This is intentional because the bar is core-start scoped, not facade/terminal scoped.

Facade failure gates are therefore classified exactly as follows:

1. A `CoreStarter` startup failure returned to the facade has already finalized progress inside `CoreStarter`.
2. A missing terminal module or terminal-start exception after successful core startup does not change the already completed progress session.
3. If construction of `CoreStarter` itself throws before the progress session is created, there is no progress session to finalize; the existing facade exception result remains unchanged.
4. Once the progress session exists, `CoreStarter`'s outer catch — not the facade catch — owns progress failure finalization.

## 5. Exact core version bump implementation surface

### 5.1 Production/runtime version chain

Make exactly one production build-version edit:

```text
core/pom.xml:10 -> <version>1.5.1-beta-01-SNAPSHOT</version>
```

Do not edit:

1. `core/src/main/resources/core-version.properties`; it must remain `core.version=${project.version}`;
2. `MainConfigurations.CORE_VERSION`; it must continue to read the filtered resource through `CoreVersion`;
3. `CoreVersion.java`; no hardcoded fallback version may be introduced.

Maven filtering already propagates the POM version into the runtime resource (`core/pom.xml:83-89`, `core-version.properties:1`, `MainConfigurations.java:9`).

### 5.2 Consumer/example/version-reference edit surface

Update the following current-version surfaces exactly. Line numbers are pre-change evidence and may shift during editing.

| File | Current lines | Required action |
| --- | --- | --- |
| `core/pom.xml` | 10 | Set exact version `1.5.1-beta-01-SNAPSHOT`. |
| `expl/consumer-maven/pom.xml` | 27 | Set core dependency version `1.5.1-beta-01-SNAPSHOT`; consumer verification otherwise cannot resolve the locally installed artifact. |
| `README.md` | 9, 21, 40, 115, 220 | Replace current artifact/dependency/docs-label references with `1.5.1-beta-01-SNAPSHOT`. Keep `docs/1.5.0` links because of the docs-tree decision below. |
| `README.md` | 29-32 | Rewrite the versioning-frame bullet: current coordinated snapshot is `1.5.1-beta-01-SNAPSHOT`; the earlier `1.5.0-beta-01-SNAPSHOT` identifier was superseded before any non-SNAPSHOT publication; semantic-versioning tension remains explicit. |
| `CHANGELOG.md` | 6, 21, 88 | Carry the unreleased line forward as `[1.5.1] - Unreleased`, because `1.5.0` was never released. Update current-artifact references. Preserve `CHANGELOG.md:103` (`1.5.0`-style programmatic startup status) as a legitimate historical generation reference. |
| `RELEASING.md` | 9, 10 | Update current artifact statements. |
| `RELEASING.md` | 66-77 | Remove the outdated expectation that the first release is necessarily `1.5.0`. State that no non-SNAPSHOT release version is decided. At the time of this update, the undecided counterpart under discussion is `1.5.1`, because the snapshot is `1.5.1-beta-01-SNAPSHOT`; using that counterpart in a future release still requires an explicit maintainer release decision and is not approved by this initiative. |
| `RELEASING.md` | 101-103 | Update artifact checks to `core-1.5.1-beta-01-SNAPSHOT.jar`, `core-1.5.1-beta-01-SNAPSHOT-sources.jar`, and `core-1.5.1-beta-01-SNAPSHOT-javadoc.jar`. |
| `.github/ISSUE_TEMPLATE/bug_report.yml` | 20, 44 | Update placeholders to the new snapshot coordinate/version. |
| `.github/ISSUE_TEMPLATE/feature_request.yml` | 16, 40 | Update placeholders to the new snapshot coordinate/version. |
| `.github/ISSUE_TEMPLATE/config.yml` | 7 | Do not change in this initiative; the docs tree remains `docs/1.5.0`. |
| `docs/1.5.0/README.md` | 3, 11, 118, 122 | Update current artifact references and add the migration-line path note described below. |
| `docs/1.5.0/getting-started.md` | 3, 35 | Update current artifact/dependency examples. |
| `docs/1.5.0/integration/README.md` | 3, 27, 36 | Update current artifact/dependency references. |
| `docs/1.5.0/platform-support.md` | 1 | Update title version. |
| `docs/1.5.0/components/README.md` | 3 | Update current-version statement. |
| `docs/1.5.0/components/Output.md` | 38 | Update example `CORE_VERSION` output. |
| `docs/1.5.0/terminal/README.md` | 135 | Update example `CORE_VERSION` output. |
| `docs/1.5.0/usage/README.md` | 3 | Update current-version statement. |
| `docs/1.5.0/migration.md` | 1, 4, 8, 30, 141 | Update title, current artifact statements, and copyable dependency example to `1.5.1-beta-01-SNAPSHOT`. |
| `docs/1.5.0/migration.md` | 13, 18, 193, 202 | Do not blindly replace. Rewrite as a coherent historical/current narrative: the migration line initially used `1.5.0-beta-01-SNAPSHOT`; the current pre-first-public coordinated snapshot is `1.5.1-beta-01-SNAPSHOT`; neither identifier implies that a `1.5.0` release exists or that the migration is compatible with old consumers. |
| `expl/README.md` | 3, 197, 233 | Update current artifact/example dependency references. Keep `../docs/1.5.0/...` links unchanged. |
| `expl/downstream/integration-expectations.md` | 4, 25 | Update current coordinate and dependency example. |
| `expl/downstream/maven-dependency.example.xml` | 4 | Update dependency version. |

### 5.3 Legitimate historical `1.5.0` references that must not be rewritten

Do not mechanically rewrite these categories:

1. `CHANGELOG.md:103` and similar statements that `1.5.0`-style result-returning APIs were introduced in that development generation.
2. Documentation statements of the form “since 1.5.0” that describe feature introduction history, including references in component, architecture, terminal, arguments, and known-issues pages.
3. Historical statements in the migration guide that explicitly describe the earlier user-directed `1.5.0-beta-01-SNAPSHOT` coordinated snapshot, provided they are rephrased so they cannot be mistaken for the current artifact.
4. Historical plan/research/evidence artifacts under `plan/`; they are operational records, not current user documentation.
5. The `docs/1.5.0` path itself, because this plan intentionally keeps that migration-line tree in place.
6. Any future release-runbook discussion that needs to explain that `1.5.0` was never released; such text must be explicit history, not current-version wording.

A grep for `1.5.0-beta-01-SNAPSHOT` after implementation must be manually classified against this whitelist. It is not required to be zero if a deliberate historical sentence remains, but no dependency example, issue-template placeholder, release artifact check, runtime-output example, or “current artifact” sentence may still use it.

## 6. Documentation-tree recommendation

Update `docs/1.5.0` **in place**. Do not create a `docs/1.5.1` tree in this initiative.

Rationale:

1. `1.5.1-beta-01-SNAPSHOT` is a user-directed pre-first-public development snapshot, not evidence of a released `1.5.0` followed by a patch release.
2. The existing tree has 93 files and about 532 KB. Copying or renaming it for a beta identifier would create broad mechanical churn out of proportion to this feature/version step.
3. Most links inside the tree are relative, but root README, examples, issue-template configuration, release documentation, and operator guides already point at `docs/1.5.0`; keeping the path minimizes unrelated breakage.
4. Narrative coherence can be preserved explicitly: `docs/1.5.0` is the documentation tree for the unreleased `1.5.x` migration line that began with the `1.5.0` beta identifier; its content now describes current snapshot `1.5.1-beta-01-SNAPSHOT`.
5. The first real non-SNAPSHOT release still requires a maintainer version decision. Re-evaluate documentation-tree naming at that release boundary rather than encoding a premature patch-tree policy now.

Required note to add in `docs/1.5.0/README.md` and summarize in root `README.md`/`migration.md`:

```text
The docs/1.5.0 path documents the unreleased 1.5.x migration line that began with the 1.5.0 beta identifier. The current coordinated development artifact in that line is 1.5.1-beta-01-SNAPSHOT; the path does not mean that 1.5.0 was released or is still the current artifact.
```

## 7. Exact documentation, changelog, README, RELEASING, and examples updates

These are documentation steps for later implementation, not work performed by this planner.

### 7.1 Root `README.md`

1. Update all current artifact/dependency/version-label references to `1.5.1-beta-01-SNAPSHOT`.
2. Keep links to `docs/1.5.0` and add the migration-line path explanation.
3. Add a current-line feature bullet for reusable terminal progress output: colored step/percent progress, completion/interruption/failure states, pre-terminal single-line/simple fallback before terminal startup, and terminal-composed rendering when interactive terminal mode is active.
4. In the bootstrap section, state that core startup emits visible progress and a final progress result before the existing bootstrap completion result; `startTerminal(true)` still starts the terminal only afterward.

### 7.2 `CHANGELOG.md`

1. Carry the unreleased notes forward under `[1.5.1] - Unreleased` because no `1.5.0` non-SNAPSHOT release exists.
2. Add an `Added` entry for the reusable terminal progress abstraction/state/rendering modules.
3. Add an `Added` or `Changed` entry for visible core bootstrap progress, including static 13-unit scope, skipped full-bootstrap units when `CORE_AUTO_START=false`, final `ProcessingResult` emission, red interruption state, and failure visualization distinct from interruption.
4. Update current artifact references while preserving legitimate historical `1.5.0` generation statements.
5. Do not assign a release date or claim Maven Central publication.

### 7.3 `RELEASING.md`

1. Update current artifact and unsigned-release-shape artifact filenames.
2. Remove the outdated fixed expectation that first release is `1.5.0`.
3. Keep the manual publication boundary exactly unchanged: no deploy, credentials, tags, or release automation are approved by this initiative.
4. Clarify that the beta snapshot identifier does not approve the same non-SNAPSHOT version as a release decision.

### 7.4 `docs/1.5.0` behavior documentation

Update these behavior documents in addition to mechanical version strings:

1. `architecture/README.md` — add the 13-unit bootstrap progress table or a concise version of it; document skipped units, failure visualization (green completed cells plus yellow incomplete percentage with an `ERROR` result), interruption red, and terminal-start ordering.
2. `components/CoreStarter.md` — document exact progress milestone behavior, external thread-interruption boundaries, and preservation of legacy/result-returning API signatures.
3. `components/CoreBootstrap.md` — document that the facade uses the `CoreStarter` progress session, does not create a second bar, and still starts terminal only after successful core startup.
4. `components/README.md` — add rows for new progress state/session/renderer/controller classes once exact primitive names are fixed by the primitive section.
5. Add `components/TerminalProgress.md` or the primitive section's equivalent component reference covering state, renderer selection, colors, completion, interruption, failure, fallback, and final `ProcessingResult` emission.
6. `terminal/README.md` — document how active task progress composes with input, while explicitly stating bootstrap uses pre-terminal single-line/simple rendering because terminal starts later; `$ interrupt` target semantics remain unchanged.
7. `usage/README.md` and/or `usage/terminal.md` — add a task-facing usage example from the primitive API section, including normal completion and cooperative interruption.
8. `getting-started.md` — update the dependency version and mention the progress output users will see during bootstrap.
9. `integration/README.md` — update the dependency version and tell consumers that bootstrap progress output is expected even when `startTerminal(false)` is used; no terminal ownership is required for the pre-terminal/simple renderer.
10. `platform-support.md` — document non-TTY/CI/simple-terminal fallback behavior: a single carriage-return-updated line only for pre-terminal TTY output, no live frames in simple/non-TTY mode, no cursor-control sequences or bottom/footer guarantee before terminal startup, and enhanced footer composition only in the Unix interactive terminal path.
11. Do not touch `known-issues.md` unless the implementation introduces a new limitation not already covered in platform support; this avoids sweeping in the existing unrelated version drift in that file.

### 7.5 `expl` examples

1. Update `expl/consumer-maven/pom.xml` to `1.5.1-beta-01-SNAPSHOT`.
2. Update `expl/downstream/maven-dependency.example.xml`, `expl/downstream/integration-expectations.md`, and `expl/README.md` versions.
3. Explain in `expl/README.md` that the canonical consumer smoke test now exercises bootstrap progress state/final emission implicitly through `CoreBootstrap`; no terminal startup, TTY, secret, or host-specific path is required. Also explain that live pre-terminal redraws appear only on a real TTY, while simple/non-TTY mode still emits the final progress result.
4. Do not change `consumer_example/Main.java` merely to show progress; the point is that normal bootstrap visibly uses the tool without consumer code.
5. Do not add fake progress output files or environment variables. Progress has no new required configuration in this design.

### 7.6 Issue templates

Update only version/coordinate placeholders in `.github/ISSUE_TEMPLATE/bug_report.yml` and `.github/ISSUE_TEMPLATE/feature_request.yml`. Keep `.github/ISSUE_TEMPLATE/config.yml` pointing at `docs/1.5.0/README.md` because the tree remains in place.

## 8. Core verification plan

Verification details in this section are ownership input and must be read through `sections/master-reconciliation.md` when that file exists. In particular, external bootstrap-interruption assertions and green/yellow failure-color assertions in this planner's original design are not binding if the master's current superseding decisions remain approved.

### 8.1 Repository-evidenced canonical commands

These commands are evidenced by `README.md:89-107`, `.github/workflows/ci.yml:24-50,59-64`, `CONTRIBUTING.md:15-30,89-96`, `RELEASING.md:79-107`, and `expl/README.md:220-228`.

Final required local sequence from repository root:

```bash
git diff --check
mvn -B -ntp -f core/pom.xml clean verify
mvn -B -ntp -f core/pom.xml clean install
mvn -B -ntp -f expl/consumer-maven/pom.xml clean verify
mvn -B -ntp -f core/pom.xml -Prelease -Dgpg.skip=true clean verify
test -f core/target/core-1.5.1-beta-01-SNAPSHOT.jar
test -f core/target/core-1.5.1-beta-01-SNAPSHOT-sources.jar
test -f core/target/core-1.5.1-beta-01-SNAPSHOT-javadoc.jar
```

The release-shape command is appropriate because `RELEASING.md` explicitly documents it as an unsigned dry-run shape validation. It must remain `-Prelease -Dgpg.skip=true clean verify`; do not run `deploy`, use credentials, sign real artifacts, tag, or publish.

### 8.2 Targeted test commands during implementation

The repository configures Surefire in `core/pom.xml:138-145`; these focused commands use that existing infrastructure.

Bootstrap/progress regression command:

```bash
mvn -B -ntp -f core/pom.xml -Dtest=CoreBootstrapProgressControllerTest,CoreBootstrapTest,ColdStartBootstrapTest test
```

Version/public-contract command:

```bash
mvn -B -ntp -f core/pom.xml -Dtest=CoreVersionTest,BackwardCompatibilityTest,PublicCoordinatesTest test
```

Terminal interruption regression command:

```bash
mvn -B -ntp -f core/pom.xml -Dtest=TerminalTest,TerminalCommandControllerTest,CommandInputStreamTest test
```

The reusable progress primitive's own focused test names must come from the progress-primitive plan section and be run in addition to these commands. Full `clean verify` remains mandatory regardless.

### 8.3 Required bootstrap/progress test coverage

Add or update tests so all of the following are observable:

1. `CORE_AUTO_START=false` successful bootstrap reaches final 100%, counts `completed=7`, `skipped=6`, `total=13`, emits final progress before `Core basic bootstrap completed. Full bootstrap is disabled.`, and leaves lifecycle `BASIC_STARTED`.
2. Full successful bootstrap with network/Vault/custom/trust-all features disabled reaches final 100%, counts `completed=13`, `skipped=0`, emits final progress before `<=== L0 CORE LAYER LOGS ENDS HERE ===>` and before `Core bootstrap completed successfully.`, and leaves lifecycle `STARTED`.
3. A basic-configuration or basic-tools failure finalizes progress once as `FAILED` at 23% because the coupled basic pair has both been attempted, uses the failure contract (green completed cells plus yellow incomplete percent rather than interruption-red progress content), preserves lifecycle `FAILED`, and preserves the existing high-level failure message.
4. A full-bootstrap failure gate finalizes progress once at the correct attempted-unit percentage; use a deterministic injected invalid configuration rather than private infrastructure.
5. External thread interruption before startup finalizes progress once as `INTERRUPTED` at 0%, uses red, returns an unsuccessful warning result, and does not clear the interrupt flag inside core logic.
6. External thread interruption at a later boundary finalizes at the last completed effective percentage and does not start the next phase.
7. Normal final output contains exactly one 100% progress line: the one embedded in the final progress `ProcessingResult`; no separate live 100% renderer frame precedes it.
8. The early custom-client attempt remains non-authoritative and does not create a progress unit or failure outcome.
9. `CoreBootstrap.startTerminal(false)` does not initialize terminal, and existing `CoreBootstrap` return type remains `ProcessingResult<Boolean>`.
10. `$ interrupt` regression tests still pass unchanged.
11. A controller unit test with a deterministic fake session proves that driving the controller in canonical full-bootstrap order produces the exact state-update sequence: initial 0% state, then one update invocation for each unit 1 through 12, and no separate live unit-13/100% update. `CoreStarter` integration tests prove the real orchestration reaches the correct final counts and emission order.
12. A controller unit test with a deterministic fake session proves `skipFullBootstrapUnits()` performs exactly one aggregate skip update after unit 6 rather than six repeated skipped-unit updates.
13. Bootstrap-scope rendering uses the pre-terminal/simple implementation selected through the primitive abstraction; the bootstrap orchestration test does not depend on real terminal geometry or cursor movement.
14. Captured final progress output contains no carriage return and no ANSI sequence other than color SGR sequences ending in `m`.

### 8.4 Version test requirement

Strengthen `core/src/test/java/io/github/dp3510/core/tools/CoreVersionTest.java` to assert:

```text
CoreVersion.get() == 1.5.1-beta-01-SNAPSHOT
```

Also assert that a newly constructed `MainConfigurations().CORE_VERSION` exposes the same value. This intentionally creates one exact test expectation for the user-mandated version while production still has a single authoritative version in `core/pom.xml`.

### 8.5 Test isolation and reset requirements

`ModuleManager` is process-wide static state (`ModuleManager.java:21-427`), so every bootstrap test must isolate itself. Required rules:

1. Always inject explicit configuration with `Environment.of(values)`; never depend on the operator process environment.
2. Use `startTerminal(false)` in bootstrap tests. Do not initialize terminal, install `ConsoleController`, redirect `System.out`/`System.err`, or depend on a TTY.
3. Capture and restore every mutated module: environment, app version, main/debugging/file-logging/network/Vault/client configurations, object mapper, scanner, file-logging controller, custom/default/trust clients, lifecycle status, and the typed `TerminalProgressController` module/active progress session when the real primitive controller is used.
4. Remove test secret keys such as `KEY_STORE_PWD`, `TRUST_STORE_PWD`, `NTW_VAULT_SECRET_PATH`, and `NTW_VAULT_SECRET_TOKEN` after use, following the existing `ColdStartBootstrapTest` pattern.
5. Reset `LogOutput` with `LogOutput.resetSink()` after sink-capture tests.
6. In interruption tests, clear the test worker thread's interrupt flag in test cleanup using one deliberate `Thread.interrupted()` call after assertions/cleanup require it; otherwise later tests in the same Surefire worker can see stale interruption.
7. Use deterministic fake progress sessions/renderers for unit tests of skip/failure/interruption state. Integration tests should capture final `ProcessingResult` output through the `LogOutput` sink rather than depending on real console geometry.
8. Use loopback-only stubs if a Vault path is needed, following `ColdStartBootstrapTest`; never require private Vault, real secrets, or external network.
9. Do not rely on test execution order. Surefire is not configured for parallelism, but static state still persists within a JVM and tests must clean up regardless.
10. File-logging-specific tests must use temporary directories and close/clear file sinks; bootstrap progress tests should keep file logging disabled unless file output is the behavior under test.

### 8.6 Version-reference inspection

After documentation/version steps, run:

```bash
grep -RIn --fixed-strings '1.5.0-beta-01-SNAPSHOT' README.md CHANGELOG.md RELEASING.md docs expl .github core/pom.xml
```

Acceptance is not necessarily an empty result. Manually verify that every remaining occurrence is an explicitly historical migration/versioning sentence. Then run:

```bash
grep -RIn --fixed-strings '1.5.1-beta-01-SNAPSHOT' README.md CHANGELOG.md RELEASING.md docs expl .github core/pom.xml
```

Confirm the new version appears in the production POM, consumer POM, dependency examples, issue-template placeholders, current docs, and release artifact checks.

## 9. Minimal step decomposition for this ownership area

The step ids below are local to this section. `progress-primitive-impl` is an external dependency placeholder that the master planner must map to the approved reusable-progress implementation step; it is not implemented by this ownership area. Acceptance text is likewise subordinate to `sections/master-reconciliation.md` where that binding file supersedes this planner's independent failure-color, final-frame, or bootstrap-interruption design.

### Step impl-boot-progress-01 — Integrate bootstrap progress orchestration

- id: `impl-boot-progress-01`
- stage: implementation
- title: Integrate bootstrap progress orchestration
- goal: Make `CoreStarter` visibly drive one 13-unit `core-bootstrap` progress session with normal, skipped, interrupted, and failed outcomes while preserving terminal ordering and existing bootstrap result contracts.
- depends_on: [`progress-primitive-impl`]
- touches: [`core/src/main/java/io/github/dp3510/core/main/CoreStarter.java`, `core/src/main/java/io/github/dp3510/core/main/CoreBootstrapProgressController.java`]
- inputs: [this section, `plan/terminal-progress-output/research/core-bootstrap-versioning.md`, `plan/terminal-progress-output/research/core-terminal-integration.md`, `plan/terminal-progress-output/sections/core-progress-architecture.md` after master-plan reconciliation, `core/src/main/java/io/github/dp3510/core/main/CoreStarter.java`]
- outputs: [`CoreBootstrapProgressController` production module, instrumented `CoreStarter` milestone/finalization flow]
- acceptance:
  - The exact unit table in section 2.3 is implemented; early custom-client and facade terminal startup are not units.
  - `CORE_AUTO_START=false` marks exactly units 7-12 skipped; full mode has zero skipped units.
  - Every failure gate and interruption boundary finalizes exactly once with the colors/statuses in section 3.
  - `CoreBootstrap.java`, terminal command registration, `$ interrupt`, and existing bootstrap success/failure message text are not rewritten.
  - `mvn -B -ntp -f core/pom.xml -Dtest=CoreBootstrapTest,BackwardCompatibilityTest test` passes.
- size: one production class group and one orchestration concern

### Step tests-boot-progress-01 — Add bootstrap progress regression tests

- id: `tests-boot-progress-01`
- stage: tests
- title: Add bootstrap progress regression tests
- goal: Prove deterministic unit counts, skipped behavior, final-emission ordering, failure/interruption colors and statuses, and terminal non-interference.
- depends_on: [`impl-boot-progress-01`]
- touches: [`core/src/test/java/io/github/dp3510/core/main/CoreBootstrapProgressControllerTest.java`, `core/src/test/java/io/github/dp3510/core/CoreBootstrapTest.java`, `core/src/test/java/io/github/dp3510/core/ColdStartBootstrapTest.java`]
- inputs: [section 2, section 3, section 4, section 8.3-8.5, existing bootstrap tests]
- outputs: [new deterministic bootstrap progress unit/integration tests and minimal updates to existing bootstrap tests]
- acceptance:
  - All coverage bullets in section 8.3 have at least one deterministic assertion or an explicit fake-module test proving the behavior.
  - Test cleanup follows every rule in section 8.5.
  - `mvn -B -ntp -f core/pom.xml -Dtest=CoreBootstrapProgressControllerTest,CoreBootstrapTest,ColdStartBootstrapTest test` passes.
  - `mvn -B -ntp -f core/pom.xml -Dtest=TerminalTest,TerminalCommandControllerTest,CommandInputStreamTest test` passes unchanged.
- size: one test class group and one regression concern

### Step impl-version-01 — Bump core production version

- id: `impl-version-01`
- stage: implementation
- title: Bump core production version
- goal: Set the authoritative Maven artifact version exactly to `1.5.1-beta-01-SNAPSHOT` without hardcoding a second runtime copy.
- depends_on: []
- touches: [`core/pom.xml`]
- inputs: [section 5.1, `core/pom.xml`, `core/src/main/resources/core-version.properties`, `MainConfigurations.java`]
- outputs: [`core/pom.xml` version line set to `1.5.1-beta-01-SNAPSHOT`]
- acceptance:
  - `core/pom.xml` contains exactly `<version>1.5.1-beta-01-SNAPSHOT</version>` for the project version.
  - `core-version.properties` remains `${project.version}` and `MainConfigurations.java`/`CoreVersion.java` are unchanged.
  - At this implementation stage, `mvn -B -ntp -f core/pom.xml -Dtest=CoreVersionTest test` passes with the existing non-placeholder assertions; the exact-value assertion is added and verified in `tests-version-01`.
- size: one build-file concern

### Step tests-version-01 — Pin exact runtime version expectation

- id: `tests-version-01`
- stage: tests
- title: Pin exact runtime version expectation
- goal: Verify Maven filtering exposes exactly `1.5.1-beta-01-SNAPSHOT` through `CoreVersion` and `MainConfigurations.CORE_VERSION`.
- depends_on: [`impl-version-01`]
- touches: [`core/src/test/java/io/github/dp3510/core/tools/CoreVersionTest.java`]
- inputs: [section 8.4, `core/src/test/java/io/github/dp3510/core/tools/CoreVersionTest.java`]
- outputs: [strengthened exact-version test]
- acceptance:
  - The test asserts exact `1.5.1-beta-01-SNAPSHOT` and unresolved-placeholder absence.
  - `mvn -B -ntp -f core/pom.xml -Dtest=CoreVersionTest test` passes.
- size: one test class concern

### Step docs-version-narrative-01 — Synchronize version narrative and release metadata

- id: `docs-version-narrative-01`
- stage: docs
- title: Synchronize version narrative and release metadata
- goal: Update root narrative, changelog, release runbook, issue templates, and migration/current-version references to the new snapshot while preserving legitimate historical `1.5.0` references and the in-place `docs/1.5.0` tree.
- depends_on: [`impl-version-01`, `tests-version-01`]
- touches: [`README.md`, `CHANGELOG.md`, `RELEASING.md`, `.github/ISSUE_TEMPLATE/bug_report.yml`, `.github/ISSUE_TEMPLATE/feature_request.yml`, version-only sections of `docs/1.5.0/README.md`, `docs/1.5.0/migration.md`, `docs/1.5.0/getting-started.md`, `docs/1.5.0/integration/README.md`, `docs/1.5.0/platform-support.md`, `docs/1.5.0/components/README.md`, `docs/1.5.0/components/Output.md`, `docs/1.5.0/terminal/README.md`, `docs/1.5.0/usage/README.md`]
- inputs: [sections 5-7]
- outputs: [coherent `1.5.1-beta-01-SNAPSHOT` versioning narrative without a new docs tree]
- acceptance:
  - No dependency example, issue placeholder, artifact check, or “current artifact” sentence still uses `1.5.0-beta-01-SNAPSHOT`.
  - Remaining old-version occurrences match the historical whitelist in section 5.3.
  - `docs/1.5.0` remains in place and contains the explicit migration-line path note; no `docs/1.5.1` tree is created.
  - `git diff --check` passes.
- size: one documentation/version-narrative concern

### Step docs-progress-bootstrap-01 — Document bootstrap progress behavior

- id: `docs-progress-bootstrap-01`
- stage: docs
- title: Document bootstrap progress behavior
- goal: Document the exact bootstrap milestone model, pre-terminal single-line/simple renderer fallback, final-emission ordering, failure/interruption colors, external interruption meaning, fallback behavior, and unchanged `$ interrupt`/terminal-start semantics.
- depends_on: [`impl-boot-progress-01`, `tests-boot-progress-01`, `docs-version-narrative-01`]
- touches: [`README.md` bootstrap/feature sections, `docs/1.5.0/architecture/README.md`, `docs/1.5.0/components/CoreStarter.md`, `docs/1.5.0/components/CoreBootstrap.md`, `docs/1.5.0/components/README.md`, progress component documentation under `docs/1.5.0/components/`, `docs/1.5.0/terminal/README.md`, `docs/1.5.0/usage/`, `docs/1.5.0/getting-started.md`, `docs/1.5.0/integration/README.md`, `docs/1.5.0/platform-support.md`]
- inputs: [sections 1-4 and 7, exact final primitive API documentation contract]
- outputs: [accurate user/operator documentation for progress behavior and bootstrap integration]
- acceptance:
  - Documentation states one `CoreStarter`-scoped 13-unit bar, six skipped units for `CORE_AUTO_START=false`, terminal startup outside the bar, and the exact failure/interruption color distinction.
  - Documentation does not claim bottom/footer positioning before terminal startup or changed `$ interrupt` semantics.
  - Version/path narrative remains consistent with `docs-version-narrative-01`.
  - `git diff --check` passes.
- size: one documentation behavior concern

### Step expl-consumer-version-01 — Align consumer example with the new artifact

- id: `expl-consumer-version-01`
- stage: expl
- title: Align consumer example with the new artifact
- goal: Update the canonical consumer and downstream example coordinates/docs so binary consumption verifies against locally installed `1.5.1-beta-01-SNAPSHOT` and documents expected bootstrap progress output.
- depends_on: [`impl-version-01`, `tests-version-01`, `impl-boot-progress-01`]
- touches: [`expl/consumer-maven/pom.xml`, `expl/downstream/maven-dependency.example.xml`, `expl/downstream/integration-expectations.md`, `expl/README.md`]
- inputs: [sections 5, 7.5, 8, `expl/README.md`]
- outputs: [aligned canonical consumer example and downstream integration notes]
- acceptance:
  - `expl/consumer-maven/pom.xml` depends on `io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT`.
  - No fake progress fixture or terminal/TTY requirement is added.
  - `mvn -B -ntp -f core/pom.xml clean install` passes.
  - `mvn -B -ntp -f expl/consumer-maven/pom.xml clean verify` passes after the install.
- size: one ecosystem example concern

## 10. Open questions and assumptions

### Open questions

None in this ownership area. The potentially sensitive planner decisions are made above: pre-terminal single-line/simple rendering, one `CoreStarter`-scoped 13-unit bar, failure visualization distinct from red interruption, no facade terminal bar, and in-place `docs/1.5.0` updates. Where the master reconciliation later chose different binding behavior, the reconciliation note and section 10 identify the superseded items.

### Cross-plan assumptions to reconcile during master planning

1. `progress-primitive-impl` must be mapped to the exact reusable progress implementation step produced by the primitive planner.
2. This section assumes the primitive names and renderer split proposed in `sections/core-progress-architecture.md`: `LxTerminalProgressInt`, `LxTerminalProgressControllerInt`, `TerminalProgressState`, `TerminalProgressController`, `PreTerminalProgressRenderer`, and `SimpleTerminalProgressRenderer`.
3. The master reconciliation accepts the need for `advanceSkippedSteps(long)` and explicit `completeInterrupted()`. A narrow final-message context parameter remains necessary only if the master wants the bootstrap-specific message shapes in section 4.1; otherwise the primitive-owned generic final message supersedes them.
4. This section's green/yellow failure visualization is superseded by the master's red failed-frame decision. The body is retained as planning rationale, not as binding implementation color guidance.
5. `PreTerminalProgressRenderer` live writes should be synchronized through `LogOutput.printCommandOutput(...)`; direct unsynchronized `System.out` writes would violate the interleaving requirement. Its `commitFinal(...)` operation must implement the master-selected final-frame behavior before final emission. The master's simpler best-effort interleaving limitation supersedes any stronger guarantee in this section that the implementation does not actually provide.
6. This section's strict non-duplication invariant — exactly one final visual progress line, emitted through the final progress `ProcessingResult` — is now aligned with the master's approved single final colored output. The master's `commitFinal` behavior, not this section's older whitespace-clear wording, is authoritative for removing the transient frame.
7. The master `expl-01-consumer-example` goal currently asks for a copyable progress runner/command-adapter example, while section 7.5 of this planner input recommends no consumer `Main.java` change beyond the version alignment. The master planner/user-facing plan must choose one expl scope explicitly before implementation.
8. SDK migration/integration verification is outside this ownership section and must be planned in the SDK section.
