# DEV-001..004 verification — universal-registry stage 1

Audited against `dev` working tree @ HEAD `4645419` + in-flight uncommitted
external-audit (ki-*) changes (flagged where relevant). Verdicts use:
VERIFIED-STILL-PRESENT / ALREADY-FIXED-BY / PARTIALLY-FIXED.

## DEV-001 — ExecutionManager partial submission + terminalTaskCount==0 check

**Verdict: ALREADY-FIXED** (present at HEAD since the 2.0.0 rewrite; further
hardened by in-flight ki-02 work — complementary, not required for closure).

Evidence (all committed at HEAD):

- `execution/ExecutionManagerModule.java:458-468` — on
  `scheduler.scheduleWorkload` failure the manager checks
  `activeRun.getTerminalTaskCount().get() == 0`: zero dispatched →
  `failAllTaskRuns(...)` synchronously so every slot reaches a terminal outcome
  exactly once; non-zero (partial dispatch) → WARNING
  `ProcessingResult.error(LogStatus.WARNING, "...schedule returned an error
  after partial dispatch; the run will finalize through listener events.")`
  and the run aggregates normally through `RunAggregationListener`.
- `execution/BatchDistributionStrategyModule.java:~117-127` — per-slot submit
  failure calls `TaskRunExecutionSupport.failTaskRunDispatch(taskRun,
  remainingTaskRuns)` synthesizing the terminal FAILED notification; null slots
  consume a counter slot via `completeTaskRunSlot`; `allAccepted` flag returns
  ERROR after the loop.
- `execution/PartitioningStrategyModule.java:~137-150` — same pattern per
  rejected partition group: every slot in the group gets
  `failTaskRunDispatch`/`completeTaskRunSlot`.
- `execution/TaskRunExecutionSupport.java` — `runTaskRunAndNotify` (:43),
  `completeTaskRunSlot` (:97), `failTaskRunDispatch` (:117,:128) — the
  exactly-once slot-accounting helpers; `remainingTaskRuns` AtomicInteger
  drives the workload-finished event.
- `execution/models/TaskRun.java:82` — `tryClaimTerminalNotification()` atomic
  first-wins claim (committed).

Origin: the `terminalTaskCount==0` branch and dispatch-failure synthesis were
introduced by `4d3e154` "Implemented the 2.0.0 module-oriented core rewrite"
(2026-12-15, `git blame` confirms all lines at 4d3e154). The PLAN.md mapping to
"ki-02 + fix-11" is therefore satisfied by the rewrite itself.

In-flight note: uncommitted ki-02 D1/D2 changes add
`TaskRun.trySetTerminalOutcome` forced-FAILED recording in the
shutdown-drain-exceeded path (`ExecutionManagerModule` diff ~:897-945,
`TaskRun.java` +27 lines) — this closes a DIFFERENT residual (straggler outcome
recording during drain), not the DEV-001 partial-submission defect. Do not
double-count it; the universal-registry steps only need regression tests
pinning the committed behavior (see ur-14).

Residual risk to pin in tests: the partial-dispatch WARNING path relies on
listener aggregation; a scheduler that reports failure AFTER partially
succeeding must still emit exactly one workload-finished. Covered by design;
needs explicit regression evidence (ur-14).

## DEV-002 — ModuleManagerModule.storeFixedRootModule type/key validation

**Verdict: PARTIALLY-FIXED** — membership validation added by `0f5e592`
"Hardened fixed-root module registry integrity"; the type↔key CORRESPONDENCE
invariant is still absent.

Evidence:

- `core/ModuleManagerModule.java:363-388` (`storeFixedRootModule(Class,String,T)`)
  now rejects: null type/key (:369-370), non-fixed-root type OR non-fixed-root
  key (:372-375, WARNING), null module (:377-380, WARNING — cannot clear).
- **Still missing:** no check that the (type, key) PAIR corresponds. Any
  fixed-root type may be stored under any fixed-root key — e.g.
  `storeFixedRootModule(TerminalModule.class, NETWORK_REQUEST_SENDER_KEY, m)`
  passes both `isFixedRootType` and `isFixedRootKey` and writes a mismatched
  typed+keyed pair. The four legitimate pairs are only enforced by caller
  convention (ModuleManager.java:373/387, :477/:490, :848/:867).
- **Atomicity gap:** the 3-arg store performs `TYPED_MODULES.put` (:382) then
  `ADDITIONAL_MODULES.put` (:383) as two separate CHM operations — not atomic;
  a concurrent `getModule(type)`/`getModule(key)` can observe one without the
  other. Spec's "atomic transitions" requirement is NOT met today.
- The keyed-only overload `storeFixedRootModule(String,Object)` (:393-413)
  writes only `ADDITIONAL_MODULES` — asymmetric with the typed map by design
  (fixed-root wiring), worth documenting under the universal model.
- In-flight note: working-tree diff to this file only refactors
  `seedDefaults()`/`resetForTests()` (ki-* test isolation) — does not touch
  fixed-root logic; verdict stands on committed code.

Required under universal-registry: a declared fixed-root pair table (type ↔
key ↔ bootstrap owner), correspondence validation, and atomic dual-map (or
single universal-entry) write — assigned to ur-05/ur-06.

## DEV-003 — HttpResponseBodyReaderModule + ClientsModule memory bounds

**Verdict: PARTIALLY-FIXED** — per-response cap exists (commit `d0e8d1e`
"Bounded HTTP response body buffering"); NO aggregate/global budget exists.

Evidence:

- `tools/network/HttpResponseBodyReaderModule.java:58-69` — cap enforced
  INSIDE the read loop (`readBytes > maxBodyBytes` → `sizeLimitExceeded`,
  IOException, early return; `finally` still closes stream :85-87). Constructor
  defaults to `ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES` (:27,:35).
- `modules/ClientsModule.java:13` —
  `DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES = 1073741824L` (1 GiB);
  `HTTP_RESPONSE_MAX_BODY_BYTES` configurable field (:31,:59,:99,:233).
- `tools/network/NetworkRequestSenderModule.java:123-140` — resolves cap from
  ClientsModule when configured, else default; reader constructed at :835.
- **Aggregate budget: ABSENT.** Each `HttpResponseBodyReaderModule` instance
  tracks only its own `readBytes` (:17,:44); there is no shared counter,
  semaphore, or global in-flight-bytes budget anywhere — N concurrent
  responses can each buffer up to 1 GiB simultaneously. Grep for
  `budget|aggregate|inFlight` across `modules/ClientsModule.java` +
  `tools/network/` finds nothing.
- In-flight note: ClientsModule/NetworkRequestSenderModule carry uncommitted
  ki-* fallback-flag changes; they do not add an aggregate budget — verdict
  stands.

Required under universal-registry: a global in-flight response-body byte
budget (shared AtomicLong reservation + configurable ceiling in ClientsModule
or a perf-constraints-style config) — assigned to ur-15. Note file overlap:
`ClientsModule.java`, `NetworkRequestSenderModule.java`, `ClientsModuleBuilder.java`
are all in-flight-modified — ur-15 must sequence AFTER the ki-* wave lands or
coordinate touches.

## DEV-004 — Backward-compatibility policy (policy question, not a code defect)

**Verdict: RESOLVED 2026-12-16** — user decision recorded in STATUS.md
evidence log: "DEV-004 resolved — NO backward compatibility required for Core
2.0 ('for this time BC is not expected'). Breaking changes allowed; still
documented in CHANGELOG + migration notes."

This selects option (a) from the original framing — beta-breaks-allowed —
with a documentation obligation (CHANGELOG + migration notes per break).
ur-16 is UNGATED: implement = adopt the policy text, keep the in-flight
japicmp baseline as diff-tracking (not a gate), and produce the break/migration
inventory for the universal-registry surface itself.

Facts:

- Version is `2.0.0-beta-01-SNAPSHOT` (`core/pom.xml:10`); `MainModule.CORE_VERSION`
  via `CoreVersion.get()`.
- Breaking posture already taken on `dev`: `4d3e154` full 2.0.0 module-oriented
  rewrite; `384e1b9` "Split interfaces package into role-based subpackages"
  (package moves = binary+source breaks for `io.github.dp3510.core.interfaces.*`
  consumers); `02cb6de` GPLv2 relicensing; `own-frameworks` groupId;
  in-flight japicmp baseline (`core/japicmp-baseline.sh`, untracked) suggests
  API-diff tracking is being wired NOW.
- SPEC Part XII demands a backward-compatibility policy; the spec's own
  compatibility promises (if any) conflict with the beta breaking posture —
  exactly the conflict PLAN.md flagged.

Original options considered (for the record):

- (a) **Beta-breaks-allowed**: declare 2.0.0-beta an unstable line; every
  universal-registry API change is breaking-allowed; japicmp baseline records
  diffs but does not gate; document break list in CHANGELOG per release.
- (b) **Compat-within-beta**: once `2.0.0-beta-01` ships, `interfaces/` SPIs
  (`Lx*Int`, `*Int`) become frozen — new registry/logging contracts added as NEW
  interfaces, old ones `@Deprecated` one minor cycle; implementation classes
  may break.
- (c/Hybrid) **SPI-frozen, internals-free**: freeze only `interfaces/**` +
  `execution/spi/**` (the 83+11 public contracts doc-03 tracks); everything
  under `core/`, `modules/`, `tools/`, `execution/` (non-spi) is free to
  restructure — this matches how consumers actually couple (via Int
  interfaces) and is the cheapest honest policy.

Recommendation to surface: (c) — it aligns with the existing interface/module
architecture, costs little, and gives the universal-registry migration freedom
internally while keeping the published SPI surface stable for SDK/downstream
repos (infra-plane-integration-sdk depends on these Ints).
