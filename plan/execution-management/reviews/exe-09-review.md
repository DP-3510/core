# Review — EXE-09 (round 1)

- Step: EXE-09 — LifecycleControllerModule + ExecutionLifecycleState (per-run state machine)
- Stage: implementation review
- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/execution/LifecycleControllerModule.java` — full read.
- `core/src/main/java/io/github/dp3510/core/execution/spi/LifecycleControllerInt.java`, `spi/LifecycleListenerInt.java`, `spi/package-info.java`, `execution/package-info.java` — full read.
- `core/src/main/java/io/github/dp3510/core/execution/models/WorkloadStateSnapshot.java`, `models/ExecutionLifecycleState.java` — full read.
- `core/src/test/java/io/github/dp3510/core/execution/LifecycleControllerModuleTest.java` — full read.
- Plan: `sections/05-execution-engine.md` §5.5 (lines 112–130) + EXE-09 step block (lines 263–276); `sections/04-execution-contracts.md` §4.1 SPI rule (line 12).
- `STATUS.md` EXE-09 row + implementer notes (line ~279).
- `git status`/`git log`: HEAD `295d4cd`, no commits by this step; all EXE-09 files untracked under `execution/` (sibling steps EXE-03/06/08/12 share the same untracked tree — turbulence expected).

## Independent verification

1. **Scope** — clean. EXE-09 files are exactly: `execution/LifecycleControllerModule.java`, `execution/spi/LifecycleControllerInt.java`, `execution/spi/LifecycleListenerInt.java`, `execution/models/WorkloadStateSnapshot.java`, `execution/package-info.java`, `execution/spi/package-info.java`, `execution/LifecycleControllerModuleTest.java`. `ExecutionLifecycleState` correctly left as landed by EXE-01. No worker-pool/cycle/manager/token files touched.

2. **SPI naming** — `LifecycleControllerInt` is explicitly listed in §4.1's no-Lx SPI roster; `LifecycleListenerInt` correctly follows the same rule (SPI lives in `execution/spi/`, `Lx` reserved for `interfaces/`). The §5.5 sketch's `LxLifecycleListenerInt` name is superseded — deviation justified and consistent with every other engine SPI.

3. **Transition table** — EnumMap verified line-by-line against §5.5: REGISTERED→{READY,FAILED}; READY→{RUNNING,FAILED}; RUNNING→{COMPLETED,FAILED,STOP_REQUESTED}; STOP_REQUESTED→{STOPPING,FAILED}; STOPPING→{STOPPED,FAILED}; STOPPED/COMPLETED/FAILED→∅. All §5.5 diagram edges present. →FAILED from every non-terminal state is the flagged judgment call — reasonable (failure can occur mid-drain; spec diagram shows happy path + validation-failure edge only). Terminal states reject all; self-transitions rejected (absent from all sets). Illegal transition returns `ProcessingResult.error(ERROR, "Illegal lifecycle transition [from] -> [to].")` naming both states; state NOT mutated on rejection.

4. **Thread-safety / T-0002** — `volatile state/stateReason/stateChangedAtNanos/finishedAtNanos` + dedicated `transitionLock`. The `synchronized` block (lines 135–147) contains ONLY previous-state read, table check, and field writes — zero `ProcessingResult` construction inside the lock; error result built at line 150 and success at line 154, both after release. `finishedAtNanos` stamped once on first terminal transition (terminals reject everything after). Listeners stored in `ConcurrentHashMap`, notified post-lock via `notifyListeners` with per-listener try/catch → `ProcessingResult.error(EXCEPTION)` — a throwing listener provably cannot propagate (test `testThrowingListenerDoesNotBreakTransition`).

5. **WorkloadStateSnapshot** — `final` class, all fields `final`, getters only, `isTerminal()` covers COMPLETED/STOPPED/FAILED matching the enum's terminal comment. Immutable.

6. **Tests** — 8 tests, all acceptance points covered: happy path + ordered listener notifications; `testEveryTransitionPairIsEnforced` enumerates all 8×8=64 ordered pairs minus 8 self-transitions = **56 pairs** (legal pairs asserted succeed with correct payload/state; illegal pairs asserted fail with from→to in message AND state unmutated); terminal-reject-all over all 3 terminals × 8 targets; null target; race test = 50 rounds × 8 threads racing {COMPLETED, FAILED, STOP_REQUESTED} from RUNNING asserting exactly one winner and winner's state == final state; listener isolation; subscribe/unsubscribe/snapshot; post-commit listener observation (`getState()` inside callback already returns new state — proves notify is post-commit).

7. **Style** — `ProcessingResult<T>` discipline throughout (validators log + return false, callers return "Wrong input args."); every method try/catch-wrapped; member ordering VARIABLES→CONSTRUCTORS→GETTERS & SETTERS→VALIDATORS→TRANSITION/LISTENERS/SNAPSHOT/OTHER; one-param-per-line signatures; import sections `// java`/`// mvn`/`// own` matching repo files (ExecutionProfile, ModuleManagerModule use the same three-section form); no Javadoc/`var`/Lombok in main code. Test file uses lambdas/streams/switch-expressions — consistent with existing test precedent (`NetworkRequestFailureClassificationTest`, progress tests).

8. **Build** — `mvn -B -ntp -f core/pom.xml clean verify` → **BUILD FAILURE at testCompile**, sole error: `ExecutionCancellationTokenModuleTest.java:[251,50] LxCancellationTokenIntShim cannot be converted to LxCancellationTokenInt` — **exclusively an EXE-08 sibling-owned file** (EXE-08 still IMPLEMENTING; confirmed turbulence — a concurrent sibling `mvn` run was observed rewriting `core/target/` during this review). Main sources (225 files incl. all EXE-09 classes) compiled clean. To verify EXE-09 independently I compiled `LifecycleControllerModuleTest` + its dependency closure via `javac -sourcepath` and ran it under the JUnit Platform launcher: **8 tests found, 8 successful, 0 failed** (~190 ms). The implementer's earlier `mvn clean verify` green claim (637 tests) is plausible at their snapshot; the current red is sibling turbulence, not EXE-09.

## Findings

None blocking.

## Non-blocking observations

- `fetchSnapshot()` reads the four volatile fields without synchronization — a snapshot taken concurrently with a transition can tear (e.g. new `state` with old `stateReason`/`stateChangedAtNanos`). Acceptable for a stats surface; a future stats consumer needing atomicity could synchronize on the same lock or accept last-writer-wins semantics.
- `notifyListeners` iterates `ConcurrentHashMap.values()` — weakly consistent: a listener unsubscribed mid-notify may still receive the in-flight transition. Standard CHM semantics, fine for this use.
- `stateReason` accepts null `reason` — stored verbatim; consistent with "reason is diagnostic" posture.
- `isTerminalState` duplicates the terminal set in code rather than an enum method — matches enum comment; harmless.
- Full `mvn clean verify` remains red until EXE-08 (and possibly EXE-03/06/12) land; EXE-09's own evidence is independently green.

## Verdict rationale

Every acceptance criterion is met with direct code + test evidence: explicit transition table with named from→to errors and terminal rejection, zero `ProcessingResult` construction inside the transition lock (verified by inspection), post-lock listener notification with real per-listener isolation, immutable snapshot, correct SPI naming per §4.1, house style clean, scope clean, no commits. The only build redness is provably sibling-owned (EXE-08) and EXE-09's tests pass standalone. **APPROVED** — no further review pass required for this step.
