# EXE-01 review — Consumer execution contracts

- Step: EXE-01 (implementation, contracts layer)
- Review round: 1
- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected

- `git status`/`git diff`: no commits by implementer; EXE-01 scope = 30 new `interfaces/Lx*Int.java` + 15 files under `execution/models/` + `execution/spi/package-info.java` + STATUS.md. (Working tree also carries earlier steps' uncommitted wave changes — out of scope.)
- Read every claimed file in full: all 19 step-listed consumer contracts, 10 §4.4 config contracts, `LxCancellationCheckpointInt`, `LxAppActivityInt`/`LxAppActivityListenerInt`, all `execution/models/` files, `execution/spi/package-info.java`.
- Normative sources: `plan/execution-management/sections/04-execution-contracts.md` §4.1–4.7, §4.10 EXE-01/EXE-02 entries; `sections/05-execution-engine.md` §5.2 (app-activity sketch), §5.4 (token sketch); `STATUS.md` EXE-01 row + deviation log (line ~186).
- Reviewer-run verification: `mvn -B -ntp -f core/pom.xml clean verify` → **BUILD SUCCESS, Tests run: 629, Failures: 0, Errors: 0, Skipped: 0** (~23 s), jar `core-2.0.0-beta-01-SNAPSHOT.jar`, jacoco 171 classes. Independently reproduced, not reused.
- Boundary grep: `\bWorkloadRun\b|\bTaskRun\b|\bExecutionTask\b` over `interfaces/` → **0 hits**; `import io.github.dp3510.core.execution` in `interfaces/` → only enums (`DataStrategyType`, `BatchDistributionMode`, `TaskSchedulingMode`, `ExecutionStrategyType`) + blessed snapshots (`TaskRunResult`, `WorkloadRunResult`). Deferred contracts (`LxSubtaskSchedulerInt`, `LxDataStrategyInt`, `LxExecutionManagerInt`, `LxCheckpointCodecInt`) → 0 hits anywhere.

## Acceptance criteria check

1. **Every interface compiles; signatures match §4 sketches** — PASS. `LxWorkloadInt.fetchTasks()` once-per-run + null-config contract; `LxTaskInt`; `LxSubtaskInt`; `LxTaskProcessorInt.processTask(LxExecutionContextInt)`; `LxCycleProcessorInt.processCycle(LxExecutionCycleInt, LxExecutionContextInt)`; `LxExecutionCycleInt` (getCycleIndex/getCycleStartedAtNanos/getData/getCheckpoint/requestEarlyTermination) all verbatim. §4.3a split correct: `LxWorkloadContextInt` carries only workload-scope members (getWorkloadId, both token accessors, getMetrics, getWorkloadProgress, getConfiguration, requestWorkloadTermination); `LxExecutionContextInt extends` it adding task-scope members (getTaskId, getProfile, getTaskProgress, getCurrentCycle, fetchCheckpoint, saveCheckpoint, getTaskCancellationToken). `getWorkloadCancellationToken()` present and documented; progress null contract documented on both progress getters; token covariant-override semantics documented. Progress type = post-rename `LxProgressSessionInt` (FND-05 name for the §4.3a `LxTerminalProgressInt` sketch) — correct.
2. **`LxPerformanceConstraintsInt` exactly 4 getters, 0=unconstrained** — PASS, verbatim vs §4.4 frozen signature incl. contract comments.
3. **Internal models carry no Int/Lx consumer markers, live outside interfaces/** — PASS (`execution/models/`, plain POJOs/enums; package-info states the rule).
4. **`mvn clean verify` green** — PASS (reviewer-run, 629/629).
5. **Listener exactly-once / outside-locks documented** — PASS in `LxExecutionListenerInt` class comment (exactly-once per run, outside all engine locks, worker-thread invocation, exception isolation).

## Deviation verification

- **§4.4 config contracts pulled into EXE-01** — VERIFIED justified: `LxWorkloadInt.getConfiguration()`, `LxTaskInt.getConfiguration()`, `LxWorkloadContextInt.getConfiguration()`, `LxCycleConfigurationInt.getTerminationCondition()`, `ExecutionProfile` fields all require these types; EXE-02 `depends_on [EXE-01]` makes the pull-forward the only compilable ordering. Members checked verbatim vs §4.4 table: composite `LxExecutionConfigurationInt` (6 aspect getters + `validate()`), `LxWorkloadConfigurationInt`/`LxTaskConfigurationInt` `extends` composite per OQ-4.2 recommendation, `LxBatchConfigurationInt` (4 members), `LxConcurrencyConfigurationInt` (3), `LxDataConfigurationInt` (6 incl. `getSource()`/`getSourceId()`), `LxCycleConfigurationInt` (4), `LxResourceConfigurationInt` (4), `LxCancellationConfigurationInt` (3), `LxCycleTerminationConditionInt` role interface — every config Int exposes `ProcessingResult<Boolean> validate()`, getters only, no setters. EXE-02 retains meaningful scope: `ExecutionDefaults` constant table + validation/resolution semantics.
- **Enums + `ExecutionLifecycleState` early placement** — acceptable: enums are required by `LxExecutionProfileInt`/config getters and `WorkloadRun`/`TaskRun` state fields; values match §4.4/§4.5/§4.6 (`DataStrategyType` 4 values, `BatchDistributionMode` DYNAMIC/STATIC/ADAPTIVE, `TaskSchedulingMode` SEQUENTIAL/PARALLEL/MIXED, `ExecutionStrategyType` BATCH_DISTRIBUTION/PARTITIONING/SEQUENTIAL_SINGLE, outcomes COMPLETED|FAILED|CANCELLED|TERMINATED, lifecycle incl. STOP_REQUESTED/STOPPING/STOPPED per EXE-09 note).
- **`LxExecutionProfileInt` full 27-getter mirror** — consistent with §4.3 "carries the resolved values of every contract in §4.4"; `ExecutionProfile` = 27 private final fields + matching 27 one-line getters, `implements LxExecutionProfileInt`. Field-for-field parity confirmed.
- **`LxAppActivityInt`/`LxAppActivityListenerInt` in EXE-01** — matches §4.10 EXE-01 outputs list and §5.2 "(if not already in EXE-01)"; signatures verbatim vs §5.2 sketch; EXE-06 retains `AppActivityControllerModule` + `$ start`/`$ stop` rewiring — no scope conflict.

## Judgment-call members — sane defaults

- `LxExecutionMetricsInt` 3 generic quiet-path record methods — reasonable; engine-side completion recording correctly stays off the consumer Int (would leak `TaskRun`).
- `LxBatchGeneratorInt` pull model (`hasNextBatch`/`fetchNextBatch` → opaque `Object`) — consistent with §4.5 "engine treats batches as opaque".
- `LxCancellationCheckpointInt` single `void onCheckpoint(String)` notification hook; `awaitCheckpoint` blocking semantics deferred to EXE-08 — acceptable.
- `ExecutionTask` = ownerId + description + `Runnable` delegate — matches OQ-5.2 note; outcomes flow via listener/metrics, not return value.
- `WorkloadRun`/`TaskRun` mutable live descriptors (volatile fields, `CopyOnWriteArrayList`) referencing only `interfaces/` types — correct internal posture.
- `LxDataSourceInt.reload()` kept abstract; `fetchPartition` → `ProcessingResult<Object>`; `isReloadRequired()` plain boolean — all consistent with style exceptions.
- `LxCancellationTokenInt` matches §5.4 sketch verbatim + `getParentToken()` (required by §5.4 hierarchy text).

## Style conformance

- `// java` / `// mvn` / `// own` import sections present (empty sections kept); `public` modifiers on interface methods match `LxCommandInt` precedent; no Javadoc, no `var`/streams/lambdas/`Optional`/enhanced-for in new code (only `->` inside `//` comments); models follow VARIABLES → CONSTRUCTORS → GETTERS & SETTERS → OTHER/RUNNABLE ordering; `ProcessingResult<T>` used on all fallible contract methods; `checkpoint()`/`isReloadRequired()`/`isCancellationRequested()` plain-boolean exceptions are documented and match the style's pure-helper/getter exceptions.

## Findings

No blocking findings.

### Non-blocking observations

1. `WorkloadRunResult` carries per-outcome counts `completedTasks`/`failedTasks`/`cancelledTasks` but **no `terminatedTasks`** while `TaskRunOutcome`/`WorkloadOutcome` both include `TERMINATED` — counts will not sum to `totalTasks` on terminated runs. Cheap to add now (nothing implements the snapshot yet); recommend folding into a later contract-touching step (e.g. EXE-12 metrics or EXE-05 manager) before consumers rely on it.
2. `LxCancellationTokenInt.awaitCheckpoint(long)` returns `ProcessingResult<Boolean>` whose `data` semantics (checkpoint fired vs. timeout elapsed vs. cancellation) are undocumented — EXE-08 should pin the meaning when implementing.
3. `ExecutionProfile` has no `equals`/`hashCode`/`toString`; §4.8 determinism test says "field-by-field `equals` on the POJO". If the resolver test (EXE-05) intends `.equals()`, the impl needs it then; a field-by-field test comparison works as-is. Acceptable for a contract step.
4. §4.4 text says the composite returns "seven sub-contracts" but the table/sketch define six aspect getters — implementation matches the table; plan wording only, no action.
5. `ExecutionTask` constructor does not null-check `runnable` (internal type; NPE surfaces at `run()`). Trivial; engine constructs it.
6. `LxExecutionProfileInt.getMaxCycles()`/`LxCycleConfigurationInt.getMaxCycles()` use `long` (sketches unspecified); `-1` unbounded sentinel works identically — consistent across config and profile.

## Recommended next action

Accept EXE-01 as APPROVED; unblock EXE-02 (remaining: `ExecutionDefaults` + contract refinement) and the EXE contract consumers. Consider carrying observations 1–2 into EXE-05/EXE-08/EXE-12 step notes.
