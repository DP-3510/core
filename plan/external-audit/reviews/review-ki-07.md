# Review — ki-07 (shutdown re-entry guard, D9 minimal option b)

- step: ki-07 | stage: implementation | round: 1 | date: 2026-12-16
- verdict: **APPROVED**

## Evidence inspected
- core/src/main/java/io/github/dp3510/core/lifecycle/CoreLifecycleState.java (full)
- core/src/main/java/io/github/dp3510/core/lifecycle/ShutdownControllerModule.java (full)
- core/src/test/java/io/github/dp3510/core/lifecycle/ShutdownControllerModuleTest.java (full)
- Callers: TerminateCommand.java, LxStoppableInt.java, MainStatusCommand.java:54-66 (enum-state fallback = UNKNOWN, no break)
- Spec: sections/06-known-issues-closure.md ki-07; research/known-issues-closure-assessment.md D9; STATUS.md ki-07 row + evidence log
- Tests: no exec tool available — reused implementer evidence (`*Lifecycle*,*Shutdown*,*ModuleManager*` 37/0/0; full clean verify 988/0/0). Orchestrator re-ran focused suite as final check.

## Findings
1. (PASS) Idempotent guard correct: claim under SHUTDOWN_LOCK (:80-88); in-progress → success(WARNING) (:91); completed → stored result (:82); body once.
2. (PASS) Enum values SHUTTING_DOWN/TERMINATED additive, assessment-prescribed; best-effort writes via markLifecycleStatus (:93, :115).
3. (PASS) T-0002: no ProcessingResult inside monitor; catch(Throwable) releases latch on Error (:100-111).
4. (PASS) Tests deterministic: latch-seamed concurrency test proves exactly-once body; assertSame proves stored-result re-entry; TERMINATED asserted.
5. (PASS) executeShutdownSequence extraction preserves per-step failure isolation; exit handler unconditional.
6. (PASS) No API breaks; normal start→stop unchanged.

## Non-blocking observations
- resetToDefault() can release the latch during a live shutdown — acceptable as a test-scoped hook.
- Second caller's `status` ignored post-completion — matches spec semantics.

## Re-review required: no.
