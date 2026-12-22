# Review — engine-04a (TerminalChainExecutorModule)

- Step: engine-04a — Chain executor (`terminal/engine/TerminalChainExecutorModule.java`, NEW, ~661 lines)
- Stage: implementation, review round 1
- Date: 2026-12-22
- Reviewer verdict: **APPROVED**

## Evidence inspected

- Full direct read of `core/src/main/java/io/github/dp3510/core/terminal/engine/TerminalChainExecutorModule.java` (all 661 lines).
- Spec: `plan/terminal-rework/sections/command-line-engine.md` §5 (chain execution semantics, lines 196-258), §6 (controller interface, 275-318), §8 (knobs), §9 (style); step schema `engine-04a` (lines 411-422); `STATUS.md` engine-04a agent notes (lines 830-901) + deviation log.
- Dependency surface verified by direct reads:
  - `interfaces/commands/LxCommandControllerInt.java:52-105` — `startCommand(TerminalCommandInvocation, LxCommandInt)→ProcessingResult<Boolean>` and `awaitCommandCompletion(invocation, timeoutMs)→boolean` exist with the pinned invocationId-keyed, bounded-map, single-awaiter, programmatic-nonblocking contract.
  - `terminal/invocation/ChainGate.java:23-28` — `FIRST`/`ON_SUCCESS`/`ALWAYS` enum as assumed.
  - `terminal/invocation/TerminalCommandSegment.java:36-48` — `fetchGate()` null-degrades to FIRST; `fetchInvocation()`.
  - `terminal/invocation/TerminalCommandInvocation.java` — immutable; `fetchInvocationId()`/`fetchCommandName()`/`fetchArguments()`/`fetchApproved()` all present.
  - `terminal/engine/TerminalApprovalControllerModule.java:909-958` — `ApprovalDecision{APPROVED,DECLINED,SKIPPED}` + `SegmentApproval.fetchInvocation()/fetchDecision()` (decision never null).
  - `modules/TerminalConfigurationsModule.java:24,37` — `TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS` field exists, default 300000.
  - `core/ModuleManager.java:1119` — `getTerminal()` returns `TerminalModule`; `TerminalModule.java:92,129` — `fetchCommandController()`/`fetchCommand(name)`.
  - Invocation-id preservation across approval patches verified: `TerminalApprovalControllerModule.java:880-881`, `ChangeArgsMetaFlagModule.java:161-162`, `YesApprovalMetaFlagModule.java:78-79`, parser `:687-688` all copy `invocation.fetchInvocationId()` — so the executor's dispatched (approved/patched) invocation keys `awaitCommandCompletion` and the outcome seam identically to the parser-assigned id.
- Reviewer-produced verification: `javac -nowarn -proc:none -cp core/target/classes:<mvn deps> -d /tmp/eng04a-out` on the new file → **clean, exit 0**. (mvn gate deferred to engine-05/test-05 per R7/C3-B2; implementer's 11/11 hermetic smoke evidence is consistent with the inspected logic.)

## Acceptance criteria check (step schema + assignment)

1. **Async per-chain daemon thread** — PASS. `execute(chain[, approvals])` validates (null chain / empty segments → error `ProcessingResult`), allocates `terminal-command-chain-<n>` via per-executor `AtomicLong`, spawns a `Thread`, sets `setDaemon(daemonThreads)` (no-arg ctor = `true`), starts it, returns `ProcessingResult.success(..., true)` immediately (lines 195-232). Concurrent chains are independent threads; no shared mutable state beyond the atomic counter (lines 105-110, 92-95 javadoc). `daemonThreads` ctor flag mirrors `TerminalCommandControllerModule`'s pattern.
2. **Per-segment order: approval → gate → dispatch → await → outcome** — PASS. `runSegment` (lines 341-501): approval decision first (APPROVED required; DECLINED/SKIPPED → `SegmentResult.SKIPPED`, reason logged); then gate — `ON_SUCCESS && !previousSucceeded` → SKIPPED; `ALWAYS`/`FIRST` unconditional (lines 390-399); then null-invocation → FAILED, `terminal.fetchCommand` → `controller.startCommand` → `awaitCommandCompletion` → outcome fetch → `data==true` ⇒ SUCCEEDED else FAILED. `previousSucceeded` starts `true`; SUCCEEDED→true, FAILED/SKIPPED→false, so `&&` cascades skip while `&&*` still runs — bash-faithful and consistent with spec §5 pseudocode (`ON_SUCCESS and previousOutcome != SUCCESS → skip`) and the "declined segment = SKIPPED marker, `&&*` still runs" ruling (lines 271-273). Approval-vs-gate order is semantically irrelevant (decisions are pre-collected, no prompting on the chain thread).
3. **Dispatch + await** — PASS. `startCommand` result requires `success==true AND data==true`; interactive-slot rejection/null/exception → segment FAILURE, never blocks (lines 428-449). `awaitCommandCompletion(invocation, segmentTimeoutMs)` — timeout resolved lazily via `ModuleManager.getModule(TerminalConfigurationsModule.class)` with absent-module default 300000 (lines 598-614). `completed==false` (timeout/evicted/untracked/interrupt/programmatic) → FAILED for `&&` gating (lines 472-479). Contract signature match verified at `LxCommandControllerInt.java:102-105`.
4. **Failure isolation / observability / thread-safety** — PASS. Per-segment `try/catch(Throwable)` in `runChain` (lines 298-312) converts to FAILED and continues per gates; whole-chain `runChainSafely` catch-Throwable wrapper (lines 240-248). Interrupt checked per iteration → remaining segments counted skipped + WARNING + abort flag (lines 283-290). One MESSAGE per segment with reason (dispatched/skipped(<reason>)/failed) and a terminal summary line with dispatched/skipped/succeeded/failed counts — skips never silent (lines 333-337, 380-387, 393-398, 402-405, 420-425, 443-448, 472-478, 488-499). Executor holds no locks; no `ProcessingResult` inside any controller lock (T-0002 satisfied trivially).
5. **Outcome seam judgment** — SOUND, spec-consistent. `awaitCommandCompletion` returns only boolean; contract §1.7 pins an invocationId→`ProcessingResult` outcome map but declares no fetch method, and `LxCommandControllerInt` is already landed — a nested `ChainSegmentOutcomeInt` seam avoids a contract signature change (BC-safe). Resolution order injected-ctor → `instanceof` on the resolved controller → `null` degraded is correct; degraded mode maps a completed await to FAILURE-for-gating with a loud WARNING and never runs `&&` successors on an unverified outcome — fail-safe direction. `fetchSegmentOutcome` exceptions/null → FAILURE (lines 506-528). `execute(chain)` null-approvals path applies R1 without prompting (`approved || args.isEmpty()` ⇒ dispatchable; arg-bearing unapproved ⇒ DECLINED) — safe: it can only under-dispatch, never over-dispatch, and production is documented to pass `approveChain` output.
6. **Style / bounded waits** — PASS. DP-3510 sectioned-class style (CONSTANTS/VARIABLES/CONSTRUCTORS), heavy javadoc, `ProcessingResult` emit-on-construct, absent-module-default lazy config resolution mirroring `TerminalProgressModule`/`TerminalApprovalControllerModule` patterns. All waits bounded (`awaitCommandCompletion` timeout); no unbounded blocking anywhere; daemon threads cannot pin JVM exit.

## Findings

No blocking findings.

Non-blocking observations:

- O1 (trivial): `approval.fetchInvocation()` is evaluated twice at lines 360-363; harmless.
- O2: `execute`'s outer catch is `Exception` only — an `Error` from `chainThread.start()` would escape as a thrown error rather than an error `ProcessingResult`. Negligible; `runChainSafely` already guards `Throwable` inside the thread.
- O3: `startCommand` success requires `data==true` in addition to `success==true` (lines 440-442). Contract javadoc says "`true` when the command thread was started" without pinning `data`; engine-04b's implementation must return `data==true` on successful start or every chain segment will report dispatch failure. Hand-off note below.
- O4: interrupt-aborted segments are counted in `skipped` and covered by one WARNING + summary line, but not individually logged — acceptable under the skip-counting rule (aggregate is surfaced).

## engine-04b hand-off notes (MUST)

1. `TerminalCommandControllerModule` should `implements TerminalChainExecutorModule.ChainSegmentOutcomeInt` (or loop-01 wires an equivalent lambda) — otherwise every `&&` chain degrades to always-fail with warnings.
2. The outcome map entry (invocationId→`ProcessingResult<Boolean>`) MUST be stored before the dispatch completion is observable to `awaitCommandCompletion` returners — otherwise a fast command yields await=true then outcome=null → spurious FAILURE. Store-then-signal ordering required.
3. `fetchSegmentOutcome` SHOULD consume (remove) the retained entry — single-consumer semantics match the pinned "retained until awaited-or-consumed" lifecycle; do not break `awaitCommandCompletion`'s own retention/eviction rules.
4. `startCommand` must return `data==true` on successful thread start (see O3).
5. Keep "programmatic"/untracked ids non-blocking per contract — the executor relies on `await=false → FAILURE` for those.

Re-review required after fixes: **no** — no blocking findings; step is complete pending engine-04b/loop-01 wiring of the outcome seam.
