# Review — ur-08b (worker-pool ownerTokens + perf/execution metrics series)

**Verdict: APPROVED** (with one environmental caveat — see §4)

Reviewer: independent subagent. Scope: `ExecutionWorkerPoolModule.ownerTokens`,
`PerfMetricsRegistryModule.SERIES`/`HISTORY`,
`ExecutionMetricsRegistryModule.seriesByScope`/`scopeOrder`/`throttleLock`.
Disposition: ALL NOT-A-REGISTRY, comment-only changes.

## 1. NOT-A-REGISTRY claims verified against source

### ownerTokens — VERIFIED
- `ExecutionWorkerPoolModule.java:379` — `this.ownerTokens.get(ownerId)` sits
  inside the `while (true)` permit-wait loop of `acquirePermitUnits`, executed
  on every ≤50 ms slice (`PERMIT_WAIT_SLICE_MILLIS`) per waiting acquirer,
  OUTSIDE the `synchronized (permitGate)` block. CHM get is genuinely
  lock-free.
- `RegistryModule` has no lock-free read path: every access
  (`get`/`exists`/`remove`/`register`/`replace`) is wrapped in
  `synchronized (this.MUTATION_LOCK)` (RegistryModule.java:293,316,335,363,
  382,401,419…). Migrating ownerTokens would serialize ALL pool waiters on one
  store monitor — the rejection reasoning is correct, not a dodge.
- `registerOwnerToken`/`unregisterOwnerToken` (:287,:313) are engine run-scoped
  wiring (workload run id → token), not named managed entries; they already
  return `ProcessingResult` so a store would add exists-pre-checks for zero
  gain. Correct.

### SERIES / closeScope / LinkedHashMap order — VERIFIED
- `PerfMetricsRegistryModule.java:133` `SERIES = new LinkedHashMap<>()`;
  `fetchAllSeriesSnapshots` (:530-535) iterates `SERIES.values()` — insertion
  order IS observable. A registry store would need to guarantee identical
  ordering; nothing in `RegistryModule` promises it.
- `closeScope` :465 uses `SERIES.remove(scopeKey.trim(), series)` —
  value-conditional `Map.remove(key, value)`. `RegistryModule.remove(String
  key)` (RegistryModule.java:526) is unconditional keyed removal; migrating
  would evict a late-recreated open series — real behavioral change. Claim
  accurate.
- Every `record*` path funnels through `getOrCreateSeries` (:651-668) under
  `SERIES_LOCK` on the quiet path; `RegistryModule.register/replace/remove`
  ALWAYS construct a `ProcessingResult` (which prints through OUTPUT_LOCK —
  RegistryModule.java:19-25 comment confirms), i.e. one log line per store
  mutation = per-taskRun log spam. Quiet-path contract confirmed in
  `ExecutionMetricsRegistryModule.java:40-42` ("never emit a log record per
  metric write").

### HISTORY — VERIFIED
- `:628-631` bounded `ArrayDeque` window (`pollFirst`/`addLast` under
  `HISTORY_LOCK`) — a rolling time-series buffer, no keyed-entry semantics.

### seriesByScope / scopeOrder / throttleLock — VERIFIED
- `ExecutionMetricsRegistryModule.java:604-621` — `seriesFor` does CHM
  `get` → `putIfAbsent` get-or-create on EVERY metric write, then
  `scopeOrder.add` + `evictOverflowScopes` FIFO at `MAX_TRACKED_SCOPES`
  (:622-630). No `RegistryModule` equivalent for FIFO-cap eviction; store
  `putIfAbsent`-style get-or-create would emit per-scope logs, breaking the
  silence contract.
- `throttleLock` (:71,:98,:487) guards the throttled file-line
  check-and-set — a throttle primitive, correctly NOT-A-REGISTRY.

### Concurrency primitives — VERIFIED PRESERVED
- `permitGate`/`Semaphore permits`/`AtomicBoolean shutdownFlag`/
  `AtomicLong permitSequence` (:85-97) — Semaphore/atomic grant math inside
  the gate monitor is the live-ceiling atomicity mechanism; T-0002
  (no ProcessingResult inside monitor) preserved at :340-370.
  ki-10 OOM shed / ki-11 abandon watchdog / ki-16 permit-Error paths present
  in the working tree and untouched by the ur-08b comment.

## 2. True-registry dodge check — honest assessment

ownerTokens was the strongest candidate and the rejection holds up: its reads
are on the hottest loop in the pool (every wait slice of every waiter) and
the only RegistryModule read (`get`) takes `MUTATION_LOCK`. A keyed store
would also force exists-pre-checks around silent CHM put/remove for no
semantic gain. The metrics maps fail on the quiet-path log contract AND on
missing primitives (value-conditional remove, FIFO eviction, observable
insertion order). No mechanism in ur-08b scope is a true named registry being
dodged. NOT-A-REGISTRY is the spec-sanctioned disposition
(01-architecture-plan.md ur-08 goal text: "CHM+locks are correct for hot
paths and are NOT registries in the spec's sense").

## 3. Disposition doc coverage + diff audit

`research/ur-08-disposition.md` `## ur-08b` covers every §1.7 store mechanism
(SERIES+SERIES_LOCK, HISTORY+HISTORY_LOCK, sampler/LAST_SAMPLE/ACTIVE state,
sibling typed perf modules as OUT-OF-SCOPE) and the §1.9 worker-pool row
(ownerTokens, permitGate/Semaphore/shutdownFlag/permitSequence, §3
concurrency KEEP row). Line refs spot-checked and accurate (:55,:96,:81,:126,
:458,:69-70,:88-89,:479,:40-42,:617-626 — all within a few lines of actual).
Scheduler/manager bookkeeping correctly deferred to ur-08a; §1.6 progress
sessions to ur-08c (both per D-UR-3). `ExecutionCancellationToken(Module)`
(§1.9 tail) falls under "§1.9 rest → ur-08a"; it holds no keyed store anyway
(token tree + tracked-thread set — concurrency structure).

`git diff` audit:
- `PerfMetricsRegistryModule.java` — comment-only (class-header block :58-68).
- `ExecutionMetricsRegistryModule.java` — comment-only (field block :77-84).
- `ExecutionWorkerPoolModule.java` — the ur-08b addition is the comment block
  at :279-286 ONLY; the rest of the diff is pre-existing uncommitted ki-10/16
  work in `runSubmittedTask` (permit-gate Throwable isolation), as disclosed.
  Comment-only claim for the ur-08b portion confirmed.

## 4. Test run — BLOCKED by sibling in-flight work (not ur-08b)

`mvn -B -ntp -f core/pom.xml test -Dtest='PerfMetricsRegistryModuleTest,
ExecutionMetricsRegistryModuleTest,ExecutionWorkerPoolAndSchedulerTest'`
fails at `default-compile` with 5 errors, ALL in
`ExecutionManagerModule.java` (`cannot find symbol: variable
registeredWorkloads` at :225,:235,:260,:294,:745). Cause: the ur-08a sibling
(STATUS.md: IMPLEMENTING) has already swapped the `registeredWorkloads` CHM
for a `RegistryModule workloadRegistry` (:96-107,:128) but has not yet
migrated the call sites. This is in-flight sibling churn on a file ur-08b
does not touch — the ur-08b diffs are comment-only and cannot affect
compilation or tests. Implementer-reported 34 green stands for the
pre-ur-08a tree state. Re-run the same command after ur-08a lands; joint
acceptance (disposition table + lock discipline) is deferred to then per the
step plan anyway.

## 5. Acceptance notes

- Disposition table coverage: complete for ur-08b scope (§1.7 + §1.9
  worker-pool row + §3 KEEP rows).
- Lock discipline documented per mechanism (SERIES_LOCK/HISTORY_LOCK,
  permitGate, throttleLock, CHM lock-free reads) — feeds ur-09.
- No `RegistryBootstrapModule`/`registerConsumerRegistryStore` wiring needed
  (no new stores) — consistent.
- Minor (non-blocking): the ur-08b disposition comment exists only at the
  ownerTokens site in ExecutionWorkerPoolModule; the permitGate/Semaphore row
  is documented in the research doc but has no in-code marker. Acceptable —
  the file already carries the T-0002 discipline comment at :326-333.
