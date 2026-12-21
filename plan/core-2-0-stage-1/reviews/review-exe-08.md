# Review — EXE-08 (docs stage)

- Step: EXE-08 — SPI comments and evergreen docs
- Stage: docs
- Review round: 1
- Date: 2026-12-17
- Verdict: **APPROVED**

## Evidence inspected

Diffs (all verified with `git diff`, not taken from the implementer report):

- `docs/api/spi/execution-spi.md` — new "Dispatch accounting contract (engine-internal)" subsection.
- `docs/core/execution/ExecutionSchedulerModule.md` — new "Dispatch accounting" section.
- `docs/core/execution/batch-and-data-strategies.md` — accept-semantics extension under `TaskSchedulerInt`.
- `docs/architecture/README.md` — execution-flow mermaid updated (`failAllTaskRuns` → `reconcileUndispatchedTaskRuns`, `scheduleWorkload` arm + `LS` error branch, atomic submit marking on `P`), plus a prose paragraph on mark-based correctness.
- `docs/operations/known-issues.md` — new OQ-1 conservative foreign-SPI fallback bullet.
- `docs/testing/guarantees-registry.md` — two new rows in the execution guarantees table.

Cross-checked against implementation:

- `core/src/main/java/io/github/dp3510/core/execution/ExecutionManagerModule.java:595-656` — build-error path calls `TaskRunExecutionSupport.reconcileUndispatchedTaskRuns` (`:601`); schedule-error branch does `failDispatchRejectedTaskRunsQuietly` (`:627`), `countProvenAcceptedTaskRuns` (`:629`), `countAmbiguousTaskRuns` (`:630`), returns `runWorkload` error only when `ambiguous == 0 && provenAccepted == 0` (`:640-646`), WARNING for partial (`:632-639`) and ambiguous (`:647-654`) — exactly as documented.
- `core/src/main/java/io/github/dp3510/core/execution/TaskRunExecutionSupport.java:223-257` — `reconcileUndispatchedTaskRuns` marks non-ACCEPTED slots `REJECTED` then `failTaskRunDispatch`; skips ACCEPTED and already-outcomed slots — matches "REJECTED slots are failed exactly once, ACCEPTED/ambiguous slots are left untouched".
- `core/src/main/java/io/github/dp3510/core/execution/models/WorkloadRun.java:92-110` — `tryArmPendingTaskCount` is an idempotent CAS (`-1` sentinel), so "fallback when the manager has not armed it yet" is accurate; manager arm at `ExecutionManagerModule.java:538`, scheduler fallback at `ExecutionSchedulerModule.java:155`.
- `core/src/main/java/io/github/dp3510/core/execution/models/TaskRun.java:168-218` — `tryMarkSubmissionStarted`/`tryMarkDispatchAccepted`/`tryMarkDispatchRejected`/`tryMarkExecutionStarted` exist; `tryMarkExecutionStarted` retro-marks `ACCEPTED`, matching the "foreign scheduler that submits without marking is still accounted honestly" claim.
- `core/src/main/java/io/github/dp3510/core/execution/spi/WorkerPoolInt.java:56-68` — atomic accept-or-reject javadoc confirms the documented `submit` contract.
- `terminalTaskCount`: only remaining use is `incrementAndGet` at `ExecutionManagerModule.java:2249` (listener path); no decision reads it — "diagnostic-only and no longer decides dispatch correctness" is accurate.
- SPI javadoc contract already present in `execution/spi/ExecutionSchedulerInt.java` (and siblings) — EXE-01 claim verified.
- Guarantees-registry rows name real artifacts: `ExecutionManagerPartialDispatchAccountingTest` exists; `ExecutionManagerDispatchReconciliationTest` methods `testAmbiguousForeignSchedulerKeepsRunTrackedUntilForceFinalize` (`:535`) and `testUnmarkedForeignSubmitsCompleteHonestlyWithoutSynthesizedFailures` (`:617`) verified.
- All six files carry consistent `**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-17` footers.

Commands run by reviewer:

- `bash tools/docs/check-docs.sh` — PASS reproduced independently: markdownlint 0 issues (489 files), check-links OK, check-mermaid OK (20 blocks — the edited mermaid parses), check-freshness OK (0 warnings). Matches implementer's claim.

## Findings

No blocking findings. All acceptance criteria satisfied:

- `bash tools/docs/check-docs.sh` passes (verified by reviewer, not just reused evidence).
- No edits under `docs/2.0.0/**` attributable to this step — see observation 1.
- Docs accurately describe the implemented contract; no stale `terminalTaskCount`-decides-dispatch claims remain.

## Non-blocking observations

1. The working tree contains unrelated SEC-001 documentation changes (`docs/2.0.0/components/HttpClients.md` modified; Trust-all Vault sections inside `docs/operations/known-issues.md`). These belong to a different step's scope, not EXE-08 — the six EXE-08 files' execution-dispatch content is clean, and the step's own diff does not touch `docs/2.0.0/**`. Orchestrator should ensure SEC-001 docs are attributed to their owning step at commit time.
2. The mermaid labels `scheduleWorkload` with "(arms shared pendingTaskCount)"; the primary manager-side arm (`ExecutionManagerModule.java:538`) is not depicted as a separate node — the scheduler arm is the documented idempotent fallback, so the diagram is accurate but slightly compressed. Acceptable.
3. `known-issues.md` OQ-1 entry mentions "abandon watchdog" — verified to exist (`ABANDON_WATCHDOG_THREAD_NAME`, `ExecutionManagerModule.java:80`).

## Another review pass required?

No. Step is approved as-is.
