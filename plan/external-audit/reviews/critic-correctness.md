# Critique — correctness & completeness lens

- Initiative: `external-audit`
- Plan version reviewed: PLAN.md + sections/01-03 + STATUS.md + all 6 research artifacts, dated 2026-12-15 (DRAFT, pre-approval)
- Target repo verified at: `/home/main/Projects/Repositories/own/sdks/core` @ `main` HEAD `035aeac`
- Verdict: **CHANGES_REQUESTED**

## What was verified (evidence)

### 1. Reference accuracy — 12 spot-checks against source, all accurate

| Plan claim | Verified |
|---|---|
| `ExecutionManagerModule.java:257` capacity check, `:412` `inFlightRuns.incrementAndGet()`, `:411` `activeRuns.put`, outer `catch (Exception)` `:448` without rollback | Exact — grep confirms 257/411/412/448; catch body returns error with no compensating cleanup |
| `ExecutionCancellationToken.java:123` `checkpointVersion++` on `volatile long` (`:35`); `trackCurrentThread`/`untrackCurrentThread` `:280-296`, `interruptTrackedThreads` `:299-314`; **zero call sites in src/main** | Exact — grep for both method names outside the file returns nothing |
| `SecretManagerModule.java:40` `put` overwrite without zeroing; copies `:76-80,142-146,168-172`; wipes `:97-99,122-126` | Exact line numbers confirmed |
| `HttpResponseBodyReaderModule.java:39-51` unbounded `ByteArrayOutputStream` + `toByteArray()` (`:50`) | Exact — `run()` at :39, `toByteArray` at :50 |
| `GcControllerModule.java:230-235` window check and `:242-244` `addLast` under separate `POLICY_LOCK` blocks; cooldown read/write `:216-218,246` lock-free | Exact — sync blocks at :230-231 and :242-243; cooldown read :216-217, write :246 |
| `ShutdownControllerModule.java:53-84` single try/catch covering `performanceMonitor.stop()` → `perfModule.stop()` → `fileLoggingController.stop()` → `SHUTDOWN_HANDLER.shutdown(status)` | Exact — one try wraps all four steps; only `drainExecutionWorkloads()` is separately isolated |
| `TerminalCommandControllerModule.java:99-101` `ProcessingResult.error` constructed inside `synchronized (COMMAND_LOCK)` | Exact — return at :101 inside the monitor opened at :99 |
| `ModuleManagerModule.java:376-397` public `storeFixedRootModule(Class,String,T)` with zero validation, null clears entries; self-registration `:63-64`; `isFixedRootType` `:84-94` omits `LxProgressControllerInt` while key `"terminal-progress-controller"` is fixed-root (`:27,30-35`); `ModuleManager.java:464-470` dual-store | All exact |
| `TerminalModule.java:342` `catch (Exception)` only in command loop | Exact |
| `PerfMetricsRegistryModule.java:412-434` `closeScope` keeps series ("stays queryable until unregistered" `:432`) | Exact |
| `ExecutionWorkerPoolModule.java:419` `catch (Throwable)` precedent; `:427` outer `catch (Exception)` | Exact |
| `NetworkRequestSenderModule` stall path join/close/interrupt ~`:643-656`; `taskScopeKey` in `ExecutionTaskLogSupport` | Confirmed |

### 2. Defect→step mapping completeness

The step-to-defect map (sections/01, lines 225-239) covers all 13 confirmed defects with no drops and no duplicates. Cross-checked against research verdicts:

- execution-admission-dispatch: A.1+A.2 → fix-01; execution-notify-cancel: checkpointVersion + dead interrupt escalation → fix-02/fix-03; network-secrets-security: Claim J → fix-05, Claim M races → fix-04 (Claim L trust-all builder and Claim K retry risks correctly routed to decisions D12/D11, not steps); memory-gc-oom: GC TOCTOU → fix-06, SERIES growth → fix-07, terminal Error → fix-08; concurrency-contracts-time: S2 → fix-09, R1/R2 deduplicated into fix-01/fix-02; registry-lifecycle-shutdown: storeFixedRootModule bypass + LxProgressControllerInt desync → fix-11, shutdown try/catch → fix-10.
- No POTENTIAL RISK was silently promoted: D1/D2/D8/D9/D14 outcomes and all Priority A–E backlog items remain decision-gated or backlog-only (sections/03). fix-12/fix-13 are docs/verification, not defect fixes.

### 3. PLAN.md format compliance

All 14 required sections of `plan-format.md` are present in order (header block with slug/dates/STATUS at lines 3-6; §1-§14 map 1:1 to the contract). Every step in sections/01 carries the full step schema (id/stage/title/goal/depends_on/touches/inputs/outputs/acceptance/size) plus a backward-compat field. Verification commands (`git diff --check`, `mvn -B -ntp -f core/pom.xml test -Dtest=…`, `clean verify`) match `.github/workflows/ci.yml` exactly. Publication plan correctly targets `dev`, split by concern, never `main`.

## Findings (ordered by severity)

### F1 — BLOCKING: fix-03's backward-compat-sensitive behavioral change is not pinned as a user decision

- **Location**: `sections/01-defect-fixes.md` Step fix-03 (lines 42-56); `sections/02-decision-points.md` D5 (lines 41-47) and checklist row D5.
- **Evidence**: fix-03 wires `trackCurrentThread`/`untrackCurrentThread` so `requestCancellation(reason)` and shutdown escalation actually interrupt worker threads — previously dead code (`ExecutionCancellationToken.java:280-314`, zero call sites verified). The step's own backward-compat note admits: "Consumers relying on cancellation *never* interrupting threads would observe a change." The user mandate (STATUS.md line 18) requires every fix location that MAY break backward compatibility to be pinned and decided WITH the user. D5 discusses cooperative cancellation but explicitly states "fix-03 ships under (a) regardless" — i.e., the user is never asked whether enabling interrupt escalation is acceptable; the decision only covers isolation *beyond* interrupts.
- **Required correction**: add an explicit decision item (new D-id or a dedicated option inside D5) asking the user to approve enabling interrupt escalation as shipped behavior of fix-03, or mark fix-03 GATED on that decision like fix-05/fix-07/fix-11.

### F2 — MINOR: fix-01 admission-ceiling enforcement is an observable behavior change asserted rather than decided

- **Location**: `sections/01-defect-fixes.md` Step fix-01 (line 24); PLAN.md §3.
- **Evidence**: making `EXECUTION_MODULE_MAX_WORKLOADS` a hard ceiling means `runWorkload` calls that previously succeeded during overshoot interleavings will now be rejected — consumer-observable. The plan argues this is "the documented intent," which is defensible, but under the same user mandate it is a fix location that MAY change observable behavior and is not listed among the decisions.
- **Required correction**: either add a decision/checklist row noting ceiling enforcement is approved-as-intended, or explicitly state in the plan that the user pre-approved defect-fix behavioral corrections of this class. Non-blocking if the orchestrator judges "documented intent" sufficient — but it should be a conscious, recorded choice, not silent.

### F3 — MINOR: research/plan internal inconsistency on the OOM "defect" (non-blocking, informational)

- **Location**: `research/memory-gc-oom.md` §7 item 4 lists "No OOM path exists" under "Confirmed defects" while §5 verdict calls it "POTENTIAL RISK (systemic)"; plan routes it to D4/backlog B-OOM.
- **Assessment**: handling is correct (decision-gated, not silently dropped, not promoted to a step). No correction required; noted so the planner/user is aware the research summary over-counts.

### F4 — NIT: fix-12 `depends_on` mixes step-ids and decision-ids

- **Location**: `sections/01-defect-fixes.md` fix-12 (line 194): `depends_on: [fix-01..fix-11 as applicable, user decisions D1-D18 as resolved]`.
- **Assessment**: schema expects step ids; decision gating is already expressed via the GATED markers on fix-05/07/11. Cosmetic; suggest normalizing to step ids only. Non-blocking.

## Open questions / unverified assumptions

- I verified references against `main` HEAD `035aeac`; the plan claims refs were checked during planning — consistent.
- Whether `docs/2.0.0/` pages actually document the behaviors fix-12 must update was not exhaustively verified (docs-lens concern, not correctness).
- Sibling-repo consumer impact of fix-03/fix-11 was not checked (no read authorization exercised); plan correctly flags downstream assessment per decision.

## Verdict rationale

Reference accuracy is excellent (12/12 spot-checks exact), the defect inventory is complete and non-duplicated, format compliance is full, and verification/publication plans are realistic. The single blocking issue is completeness against the user's explicit backward-compatibility mandate: fix-03 ships an observable behavioral change (live interrupt escalation) that no decision item actually gates. After F1 (and preferably F2) are resolved by the planner, this plan should pass this lens without another full round — a targeted re-check of the decision section suffices.
