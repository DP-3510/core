# Review — ur-08a (scheduler + execution-manager bookkeeping)

- step: ur-08a
- reviewer: independent (subagent)
- verdict: **APPROVED**
- branch: dev
- date: 2026-12-16

## Scope verified

`git diff` on `core/src/main/java/io/github/dp3510/core/execution/ExecutionManagerModule.java`
shows exactly 12 hunks, all registry-migration related: import of
`io.github.dp3510.core.registry.RegistryModule`, field swap
`registeredWorkloads` CHM -> `workloadRegistry` (`new RegistryModule(
"core-execution-workload-registry", false)` — NON-ROOT, UNLOCKED default),
constants `WORKLOAD_REGISTRY_ID`/`OWNER_EXECUTION_MANAGER`, the four
`ensureWorkloadRegistryRegistered()` call sites, the
`getRegistryStore()` accessor with DANGEROUS-USE note, and the
`ensureWorkloadRegistryRegistered()` helper itself. **No ki-09/10/11/12/15/16
lifecycle/cancellation/state/CAS/rollback code appears in any hunk** — the
uncommitted ki-* changes in this file are untouched. `ExecutionSchedulerModule.java`
diff is comment-only (+14 lines documenting the NOT-A-REGISTRY disposition of
`taskRunStates`/`taskRunWorkloads`/`scheduledRuns`).

## 1. Call-site mapping — verified against `RegistryModule` source

- `containsKey` -> `exists(workloadId)` (`:227`): `exists(String)` reads
  `KEYED_INDEX`, which `applyKeyedRemove` cleans — so exists == ACTIVE-only,
  matching CHM semantics including the REMOVED-tombstone re-registration case
  (`applyKeyedRegister` replaces a tombstone, `RegistryModule.java:1093-1094`).
- `get` -> `get(key, RegisteredWorkload.class)` (`:281`, `:322`, `:775`):
  typed get returns null on absent/REMOVED/wrong-type — same null-contract as
  the CHM get. The `addRunListener` `workloadRunId`-as-key quirk is preserved
  verbatim (pre-existing, not introduced here).
- `putIfAbsent` -> `register(OWNER, key, entry)` (`:242`): atomic
  reject-on-ACTIVE under `MUTATION_LOCK` — faithful race-loser mapping.
- `remove` -> fetch-then-`remove(key)` (`:281-289`): universal `remove`
  rejects absent entries and returns no payload; the fetch preserves the
  absent-warning. Concurrent-removal-between-fetch-and-remove yields the
  correct end state and reports success — honestly documented in the code
  comment.
- `getRegisteredWorkloadCount` -> `getRegisteredKeys().size()` (`:140`):
  `KEYED_INDEX` keyset = ACTIVE keyed entries only; equals old `size()`.
- `getRegistryStore()` exposes the store with the ur-07 DANGEROUS-USE
  contract note — consistent with `SecretManagerModule:49`,
  `TerminalModule:91`, `ModuleManagerModule:94`.

## 2. ur-07 F1 lesson (unchecked store results) — PASS

Both mutation results are checked before acting:

- `registerWorkload`: `registerResult.getSuccess()` gates success; on failure
  it re-checks `exists(workloadId)` — duplicate -> the same
  `"Workload [x] is already registered."` ERROR; non-duplicate rejection
  (LOCKED store, WARNING) -> `ProcessingResult.error(registerResult.
  getLogStatus(), "...the workload registry store rejected the mutation.")`.
  The store's own status propagates honestly — exactly the F1 fix pattern.
  No fake success, no state corruption path.
- `unregisterWorkload`: `!removeResult.getSuccess() && exists(workloadId)`
  -> propagate `removeResult.getLogStatus()`; absent-after-concurrent-remove
  -> success (desired end state). A LOCKED store with a present entry returns
  the store WARNING — no unconditional success.
- No other store mutation exists on this module's paths; `exists`/`get`/
  `getRegisteredKeys` are read APIs with their own internal exception
  handling.

## 3. activeRuns NOT-A-REGISTRY — verified

`activeRuns.remove(run.getRunId(), activeRun)` conditional removes at `:1073`
and `:2153`, identity check `activeRuns.get(runId) == activeRun` at `:1137`,
`inFlightRuns` CAS admission (`tryReserveInFlightSlot`) and
`values()` sweeps in shutdown/awaitTermination/fetchWorkloadStates/watchdog —
all present and byte-identical (absent from the diff). The tombstone-leak
argument is sound: `RegistryModule` removals leave REMOVED tombstones
retaining the entry payload (`RegistryModule.java:1051-1068`), which for
per-run `ActiveWorkloadRun` graphs would be unbounded churn growth, and the
store offers no conditional remove. CHM is correct here.

## 4. Scheduler maps NOT-A-REGISTRY — verified

Diff is comment-only. The ki-12 diagnostic-projection claim, cross-map
consistency (`taskRunStates`+`taskRunWorkloads` share `taskRunId`;
`scheduledRuns.putIfAbsent` exactly-once guard), hot-path log-spam argument,
and the lazy `releaseWorkload` purge rationale are all accurate against
`RegistryModule` semantics (per-op `ProcessingResult` logging, tombstones,
no multi-map transaction).

## 5. ensureWorkloadRegistryRegistered — verified

- Lazy + idempotent + thread-safe: delegates to
  `ModuleManager.registerConsumerRegistryStore` (`ModuleManager.java:111-132`),
  which no-ops on null/root/absent-manager, and serializes the
  check+`registerRegistry` pair on the store instance monitor; the manager
  side (`RegistryManagerModule.registerRegistry`, REGISTRIES_LOCK) rejects
  duplicates. Lock order store-instance -> REGISTRIES_LOCK -> MUTATION_LOCK
  is consistent — nothing acquires the store-instance monitor while holding
  the other two, so no new T-0002 edge.
- Bootstrap race: safe in both directions — pre-bootstrap calls no-op and
  retry on next use; post-bootstrap calls register into the still-present
  manager. `registerRegistry` has no open/closed gate, so late registration
  succeeds.
- `getRegisteredWorkloadCount` reads `getRegisteredKeys()` on the local
  store — no NPE, no unregistered-store path; it simply does not trigger
  self-registration (cosmetic: a count-only consumer leaves the store
  unlisted in the registry-of-registries — same accepted class as ur-07).

## 6. Disposition — verified

`plan/universal-registry/research/ur-08-disposition.md` `## ur-08a` covers
100% of the §1.9 entries owned by these two files (registeredWorkloads
MIGRATED; activeRuns, admission atomics, scheduler tri-map, per-run
`taskLifecycles`, listener/record internals NOT-A-REGISTRY with reasons),
plus ur-09 lock-ordering and ki-* preservation notes. Matches the spec's
ur-08 disposition-table requirement for this slice.

## 7. Tests — run by reviewer

- `mvn -B -ntp -f core/pom.xml test -Dtest='io.github.dp3510.core.execution.**'`
  -> **140 tests, 0 failures** (surefire reports verified per-class:
  ExecutionManagerModuleTest 22, EngineIntegration 5, WorkerPoolAndScheduler
  11, etc.). Matches claim exactly.
- Registry-adjacent: `registry.**` (24) + `RegistryBootstrapModuleTest` (12)
  + `ModuleManagerModuleTest` (13) + `secrets.**` (12) + `terminal.**` —
  all green.

## 8. Style / T-0002

New code follows house style: UPPER_SNAKE constants, section comments,
`// ur-08a:` provenance comments, `ProcessingResult` propagation, no new
lock edges (`MUTATION_LOCK` is a leaf; results constructed outside it).
`ensureWorkloadRegistryRegistered()` is `void` — a narrow fire-and-forget
helper whose callee already catches internally; the extra try/catch is
harmless defensiveness, not a violation.

## Observations (non-blocking)

- **O1 (info):** duplicate registration now emits two log lines — the
  store's WARNING "keyed entry already registered in registry" plus the
  module's ERROR "already registered" — vs one line on the CHM path.
  Cosmetic; arguably more informative.
- **O2 (info):** concurrent double-`unregisterWorkload` can report success
  for both callers (fetch-then-remove TOCTOU: second `remove` rejects
  absent, `exists` false -> success). Sequential double-unregister still
  fails correctly. Acknowledged in the code comment; acceptable.
- **O3 (info):** narrow race in `registerWorkload` — if `register` rejects
  as duplicate but a concurrent unregister lands before the `exists`
  re-check, the caller gets the store-rejection message (WARNING status)
  instead of "already registered". Honest, rare, end-state correct.
- **O4 (info, test gap):** no dedicated test pins store-level behavior —
  LOCKED-store rejection propagation, `getRegistryStore()` contents,
  lazy self-registration into the registry-of-registries. The 140 existing
  tests cover the SPI surface (register/unregister/duplicate/run/listener)
  but not the new failure branches added at `:245-249` and `:288-289`.
  Same class of gap flagged as N2 in review-ur-07; recommend a small
  follow-up test, not a blocker for this step.
