# DOC-04 review — execution/ docs + consumer examples (round 1)

- Step: DOC-04 (docs stage), review round 2 (fix verification), 2026-12-15
- Verdict: **APPROVED** (round 1 was CHANGES_REQUESTED — see below)

## Round 2 — fix verification (changed passages only)

- `multi-task-and-cancellation.md` checkpoint bullet rewritten: now lists exactly the real call sites — `before-task-run`/`after-task-run` (TaskRunExecutionSupport), `worker-pool-acquire-permit` (ExecutionWorkerPoolModule), and the cycle-controller set `before-cycle-N`, `after-cycle-N`, `before-data-reload-cycle-N`, `after-data-reload-cycle-N`, `cycle-interval-<taskRunId>-<N>` (≤100 ms slices), `before-cycle-finalize`. Re-grepped all `checkpoint("...")` sites under `execution/` — matches verbatim; invented "batch dispatch" claim removed; consumer-poll guidance added. **Blocking finding resolved.**
- Lifecycle diagram: added explicit note "FAILED is reachable from every non-terminal state: REGISTERED, READY, RUNNING, STOP_REQUESTED, and STOPPING" — matches `LifecycleControllerModule.ALLOWED_TRANSITIONS` (sinks: STOPPED/COMPLETED/FAILED). **Minor resolved.**
- `batch-and-data-strategies.md` `LxDataStrategyInt` snippet now includes `DataStrategyType getType();` — matches interface (4 methods). **Minor resolved.**
- `examples/minimal-workload.md` imports: added `execution.models.TaskRunResult`, `execution.models.WorkloadRunResult`, `interfaces.LxAppStarterInt` (correct packages), removed unused `LxDataConfigurationInt`. **Minor resolved.**
- Re-ran link check on the 3 edited files → 0 broken targets. `git status` confirms docs-only scope, no commits.

No further review pass required.

## Evidence inspected

- `git status`/`git log`: HEAD `295d4cd`, branch `2.0.0-beta-01`, no commits. DOC-04 artifacts are all new untracked files: `docs/2.0.0/execution/**` (7 files), `docs/2.0.0/arguments/execution/**` (12 files), `docs/2.0.0/usage/execution-quickstart.md`, plus `STATUS.md` — scope matches the step's `touches` exactly.
- Read in full: `execution/README.md`, `contracts.md`, `configuration.md`, `batch-and-data-strategies.md`, `multi-task-and-cancellation.md`, `observability.md`, all 4 `examples/*.md`, `usage/execution-quickstart.md`, `arguments/execution/EXECUTION_MODULE_MAX_CONCURRENCY.md`.
- Independently cross-checked against source (all under `core/src/main/java/io/github/dp3510/core/`):
  - `interfaces/`: LxWorkloadInt, LxTaskInt, LxSubtaskInt, LxTaskProcessorInt, LxCycleProcessorInt, LxWorkloadContextInt, LxExecutionContextInt, LxExecutionCycleInt, LxExecutionProfileInt (all 24 getters), LxExecutionListenerInt, LxCancellationTokenInt (incl. awaitCheckpoint pinned semantics), LxExecutionMetricsInt, LxExecutionCheckpointInt, LxDataSourceInt, LxDataHandleInt, LxBatchGeneratorInt, LxCycleTerminationConditionInt, LxDataStrategyInt, LxAppActivityInt, LxAppActivityListenerInt, LxAppStarterInt, LxProgressSessionInt, all 7 `Lx*ConfigurationInt` aspect interfaces, LxExecutionManagerInt (all 9 methods), LxExecutionConfigurationInt composite.
  - `execution/models/`: ExecutionDefaults (24 constants), DataStrategyType (4), ExecutionStrategyType (3), TaskSchedulingMode (3), ExecutionFailurePolicy (3), BatchDistributionMode (3), ExecutionLifecycleState (8), TaskRunResult/WorkloadRunResult/WorkloadStateSnapshot getters.
  - `execution/`: ExecutionProfileResolverModule (resolution chain, composed min() formula at lines 172–180, PARTITIONING downgrade path via ExecutionStrategySelector lines 44–56, task-only `getRequestedExecutionStrategy` at line 419), LifecycleControllerModule ALLOWED_TRANSITIONS (lines 29–37), ExecutionTaskProcessorAdapter (RETRY_ONCE exactly-once retry, 250 ms backoff / 50 ms slices lines 38–39), ExecutionManagerModule (requestGlobalShutdown drain order lines 529–574, execution-shutdown-hook lines 1181–1207, CANCELLATION_ENABLED gate lines 504/1579–1583), ExecutionStrategySelector (supportsPartitioning = SHARED_READ_ONLY|COPY_PER_TASK), CycleControllerModule (checkpoint sites, ≤100 ms interval slices, 250 ns→ms throttle 250 ms, unbounded window 100), ExecutionWorkerPoolModule (worker-pool-acquire-permit checkpoint, live perf re-read), AppActivityControllerModule (app-activity-watchdog thread, 250 ms default / 50 ms min), BatchDistributorInt SPI (work-conserving contract verbatim match), ExecutionStatsCommand/ExecutionStatusCommand (MAX_SCOPE_TABLE_ROWS=25, MAX_RUN_TABLE_ROWS=50).
  - `builders/env/modules/ExecutionModuleBuilder.java`: all 12 `EXECUTION_MODULE_*` vars, types, defaults, and validation bounds — every value matches configuration.md's tables exactly.
  - `lifecycle/ShutdownControllerModule.java` lines 54–101: execution drain is the first shutdown step with `EXECUTION_MODULE_SHUTDOWN_DRAIN_MS` budget — matches doc.
- Ran my own scripted relative-link + anchor check over all 23 DOC-04 files: **0 broken links/anchors** (one apparent miss, `#is_app_active-propagation`, is a checker artifact — GitHub slug keeps the underscore; verified manually).

## Findings

### Blocking

1. **`multi-task-and-cancellation.md` (~line 54) documents a checkpoint location that does not exist.** The doc states the engine checkpoints "before/after each batch dispatch, before/after each cycle, before/after each task start/finish, inside permit-acquisition waits, and inside interval sleeps (≤ 100 ms slices)". Exhaustive grep of every `checkpoint("...")` call site under `execution/` shows the real mandated locations are only: `before-task-run`/`after-task-run` (TaskRunExecutionSupport), `worker-pool-acquire-permit` (ExecutionWorkerPoolModule), and the cycle-controller set (`before-cycle-N`, `after-cycle-N`, `before-data-reload-cycle-N`, `after-data-reload-cycle-N`, `cycle-interval-N`, `before-cycle-finalize`). No scheduler/strategy module calls `checkpoint` at all — there is no batch-dispatch checkpoint (batch generation is consumer-driven inside `processTask`/`processCycle`). For a docs step whose acceptance criterion is verbatim-verified contract accuracy, this invented location must be corrected (remove "before/after each batch dispatch" or restate the actual list).

### Non-blocking observations

1. `multi-task-and-cancellation.md` lifecycle diagram omits the `FAILED` edges that `ALLOWED_TRANSITIONS` actually allows from `REGISTERED`, `STOP_REQUESTED`, and `STOPPING` (only `STOPPED`/`COMPLETED`/`FAILED` are sink states). The diagram is a happy-path simplification and asserts no false transition, but adding the `FAILED` exits (or noting the table is exhaustive) would match the "verified" claim.
2. `contracts.md` `LxDataStrategyInt` snippet shows the three prepare/release methods but omits `getType()`; harmless since the block is illustrative, but the interface has four methods.
3. Implementer note claims a "27-key ExecutionDefaults table" — `ExecutionDefaults` actually declares 24 constants; the doc table covers all 24, so content is complete; only the count in the note is wrong.
4. `examples/minimal-workload.md` uses `LxAppStarterInt`, `TaskRunResult`, `WorkloadRunResult` without imports in the shown snippets (the import block covers the manager-side types only). Runnable-shaped, not compilable as pasted — acceptable per "runnable-shaped" wording.

## Index debts confirmed as DOC-08 sweep scope (not DOC-04 gaps)

- `docs/2.0.0/README.md:50` still marks execution/ "*(skeleton — content owned by DOC-04)*" — stale annotation, DOC-08 reachability/index sweep owns it per sections/16 §5.
- `docs/2.0.0/usage/README.md` and `docs/2.0.0/arguments/README.md` have no execution-quickstart / execution-arguments rows — same DOC-08 sweep.
- `components/**` pages for execution classes — explicitly DOC-08 scope.

## Verification commands run (self-produced)

- `git status --short`, `git log --oneline -3`, `git branch --show-current`
- `cat`/`grep`/`sed` reads of ~30 source files listed above
- Python link/anchor checker over the 23 DOC-04 markdown files → 0 real broken targets

## Recommendation

Return to implementer for the single blocking fix (checkpoint-location list in `multi-task-and-cancellation.md`); optionally fold in the lifecycle-diagram `FAILED` edges and the `getType()` omission in the same pass. A focused re-review of the two edited files suffices — no full re-review required.
