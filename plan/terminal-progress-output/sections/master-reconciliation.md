# Master reconciliation — binding decisions

This file resolves conflicts between the three independently written planning sections. It is binding over conflicting details in `core-progress-architecture.md`, `core-bootstrap-versioning-verification.md`, and `sdk-migration-integration-plan.md`. Unmentioned details in those sections remain planning input.

## 1. Canonical progress state/API

The detailed core architecture is the base design, with these amendments:

1. `TerminalProgressState` includes `skippedSteps` in addition to `completedSteps` and `totalSteps`.
2. Percent in `STEPS` mode is floor-derived from `(completedSteps + skippedSteps) * 100 / totalSteps`.
3. `LxTerminalProgressInt` adds:
   ```java
   public ProcessingResult<TerminalProgressState> advanceSkippedSteps(long steps);
   ```
   It is valid only in `STEPS` mode, is positive, and must not make `completedSteps + skippedSteps` exceed `totalSteps`.
4. Normal `complete()` forces percent to 100 and forces `completedSteps + skippedSteps == totalSteps` without erasing the recorded skipped count.
5. Step/skip accounting is generic progress semantics, not bootstrap-specific duplication.
6. Percent remains the canonical display value; `PERCENT` mode has zero step counts.
7. Accepted update/advance operations return muted `INFO` results because DP-3510 operational methods use `ProcessingResult`; this is intentional even though enabling INFO logging makes updates verbose. Live visual frames themselves never go through `ProcessingResult` or file logging.

## 2. Canonical final visual/emission behavior

The user approved a **single final colored output** rather than a separate colored final frame plus a second plain log line:

1. `commitFinal` deactivates/removes the transient live visual frame owned by the renderer. It must not print a separate final bar frame.
2. Interactive rendering erases the progress row from the composite footer and redraws the remaining input footer; the final log is then inserted normally above input.
3. Pre-terminal rendering clears the transient carriage-return line using only `\r` plus padding and returns the cursor to line start; it must not use cursor-up/down or erase-screen/line sequences.
4. Simple/non-interactive rendering remains a no-op.
5. After commit/deactivation and outside all locks, the mandatory final `ProcessingResult<TerminalProgressState>` is constructed exactly once. Its message embeds the **colored** final bar line so terminal output preserves the required completion/interruption/failure colors.
6. The final message contains ANSI color sequences ending in `m` but never cursor movement or erase sequences. Existing file logging strips color sequences ending in `m`, so file output remains plain and safe.
7. The original confirmed color contract remains authoritative: running `#` cells are green and numeric percent is yellow; successful 100% completion is green; interrupted and failed final progress are red. The user's terse approval text did not replace that original contract.

## 3. Canonical failure color

Failure uses the same red `#` cells and red numeric percent as interruption in colored visual frames. Green is reserved for running progress cells and successful completion. This is a deliberate design choice because failure and interruption are both unsuccessful terminal states; the immutable status and final `ProcessingResult` message/log level distinguish `FAILED` from `INTERRUPTED`.

This supersedes conflicting bootstrap/SDK-section text that leaves failure progress green/yellow. The user did not require failure coloring; interruption remains red exactly as requested.

## 4. Canonical bootstrap model

1. Core bootstrap uses exactly `13` step-mode units as defined in the detailed bootstrap section, not the 12-unit table in the architecture section.
2. The architecture's unit 5 is split into:
   - unit 5: basic-start milestone reached;
   - unit 6: auto-start scope decided.
3. Unit 13 is finalization.
4. When `CORE_AUTO_START=false`, units 7 through 12 are advanced with one `advanceSkippedSteps(6)` operation; then normal completion finalizes unit 13.
5. Bootstrap uses `CoreBootstrapProgressController` in `io.github.dp3510.core.main` as the bootstrap-specific orchestration module. It composes the generic progress session and owns only milestone sequencing.
6. Bootstrap does not introduce new thread-interruption checkpoints or a new bootstrap cancellation behavior. `$ interrupt` cannot target bootstrap because terminal starts after core startup; preserving that existing behavior is part of scope. External interruption of the bootstrap thread is not a newly supported cancellation contract in this initiative.
7. `CoreStarter` ensures `ModuleManager.initTerminalProgressController()` before bootstrap session creation. `ModuleBuilderController.buildBasicToolsWithResult()` still invokes the same idempotent initializer for consumers using the builder outside bootstrap.

## 5. Generic runner amendment

Add one generic core module omitted by the architecture planner:

```text
core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressRunner.java
```

Constructor injection accepts `LxTerminalProgressControllerInt`. Operational API:

```java
public ProcessingResult<Boolean> processing(
    String progressName,
    long totalSteps,
    LxTerminalProgressTaskInt task
);
```

Exact semantics:

1. validates inputs and task/controller nulls;
2. starts a `STEPS` session through the injected controller;
3. if session creation fails, returns an error and does not run the task; callers that must treat progress as non-fatal observability, such as core bootstrap, use their own orchestration module instead of the strict runner;
4. executes the anonymous-class task and captures its result;
5. in a finally-style completion path, finalizes exactly once:
   - sticky interrupted progress or an interrupted current thread -> `completeInterrupted()`;
   - unsuccessful task result/exception -> `completeFailed()`;
   - successful task result -> `complete()`;
6. returns the task result when meaningful, or a higher-level error for runner startup/finalization failure;
7. uses no lambda/stream/record/var/Optional/enhanced-for idioms.

`TerminalProgressCommandAdapter` remains the correct terminal-command module because it has worker-thread/interrupt-hook behavior. The runner is for synchronous/bootstrap-style compositions such as SDK L1 startup.

## 6. SDK canonical API alignment

The SDK section is amended as follows:

1. Use `ModuleManager.getTerminalProgressController()` after successful core startup, not a static `TerminalProgressController.fetchOrCreate()` method.
2. Use `startStepProgress` indirectly through `TerminalProgressRunner`; no direct `step()` method exists. The canonical method names are `advanceStep()` and `advanceSteps(...)`.
3. `TerminalProgressRunner.processing("l1-bootstrap", 6, ...)` is correct once the runner amendment above is implemented.
4. `CORE_AUTO_START=false` in L1 returns success after step 1 and runner completion forces 100%, meaning the configured path completed; unlike core bootstrap there are no meaningful skipped L1 units to count because the remaining steps are not attempted at all.
5. Failure visual color follows section 3 above: red for failed visual frames, with `FAILED` status/log text distinguishing failure from interruption.
6. Jackson `.elements()` migration is not a blind `.values()` substitution where an `Iterator` is required. Use `.values().iterator()` or an equivalent indexed/iterator loop that preserves behavior and DP style.
7. SDK dependency verification must include `mvn dependency:tree` evidence for Boot/Jackson/JUnit, not only source greps.

## 7. Terminal/controller small amendments

1. Add a non-logging getter-like `ModuleManager.fetchTerminal()` for internal renderer resolution, while preserving existing `getTerminal()` behavior for compatibility. Progress resolution must not emit a visible `MESSAGE` merely because a progress session starts.
2. `ModuleManager` progress-controller getter/setter logging uses `INFO` as the architecture specifies.
3. The terminal command controller itself is not modified. Interruption correctness is supplied by `TerminalProgressCommandAdapter`; direct low-level session users remain responsible for cooperative interruption/finalization, and this limitation must be documented.
4. `$ clear` is modified only at its output boundary as described in the architecture section.

## 8. Execution-order corrections

1. Core implementation/version/tests must be locally verified and installed with `mvn -B -ntp -f core/pom.xml clean install` before SDK migration compilation.
2. The SDK migration is compile-first: no L1 progress calls/imports may be included in the initial source-coordinate migration diff.
3. Consumer/example verification occurs after the `expl` update. Therefore final cross-repository verification is split:
   - core+SDK verification before docs;
   - final consumer verification after `expl` update.
   There is no dependency cycle.
4. Before the first SDK edit, use the full-diff capture already stored at `research/sdk-preexisting-worktree-full-diff.patch` in addition to the name-status capture.
5. Implementation may begin only after explicit user approval of `PLAN.md`.

## 9. User-visible limitations to state in docs

1. Enhanced-mode “bottom” means a continuously recomposed footer adjacent to input, not a permanent scroll-region row.
2. Pre-terminal bootstrap frames are best-effort transient output and can interleave with ordinary bootstrap logs because no console footer ownership exists yet.
3. Simple/non-interactive mode has no live frames.
4. Terminal resize is unsupported because width is read once.
5. Legacy commands do not automatically gain progress; they must use the session directly with correct finalization or be composed through `TerminalProgressCommandAdapter`.
