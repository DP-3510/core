# Review r2 — ur-09 (spec §20 concurrency model doc)

**Verdict: APPROVED** — the r1 F1 defect is correctly fixed; §8/§9/§10 now
tell one consistent story that matches source. No new inaccuracies
introduced. One pre-existing minor imprecision noted as non-blocking.

## Scope re-verified

- `plan/universal-registry/research/concurrency-model.md` §8 (lines
  268-299), §9 (301-361), §10 T-0002 (365-372), §7 verdict table
- `plan/universal-registry/STATUS.md` ur-09 row
- Spot-checked cited edges against source:
  `core/registry/RegistryModule.java`,
  `core/registry/RegistryManagerModule.java`,
  `core/core/ModuleManager.java`,
  `core/secrets/SecretManagerModule.java`,
  `core/tools/debugging/LogOutputModule.java`,
  `core/tools/debugging/FileLogSinkModule.java`,
  `core/tools/debugging/AsyncFileLogSinkModule.java`

## r1 F1 resolution — verified

1. **False edge removed.** The old chained
   `MUTATION_LOCK ──► OUTPUT_LOCK` / `REGISTRIES_LOCK ──► OUTPUT_LOCK`
   segments are gone. The graph (concurrency-model.md:305-333) is now
   fan-out, matching the real edges:
   - `ModuleManager.class ──► MUTATION_LOCK` — verified:
     `synchronized (ModuleManager.class)` init blocks call
     `registry().storeFixedRootModule(...)` → `mutateUnlocked`
     (`ModuleManager.java:452-460` region, also :556,:586,:622,:664,:693,
     :767,:803,:830,:849,:892). ✓
   - `ModuleManager.class ──► OUTPUT_LOCK` — verified:
     `setEnvironment`/`setEnvironmentVariable` are `synchronized` static
     methods (:170,:194) constructing `ProcessingResult` inside; any
     `storeFixedRootModule`→`toResult` result is also built while the
     class monitor is still held. ✓
   - `store-instance mon. ──► {REGISTRIES_LOCK, OUTPUT_LOCK}` —
     verified: `registerConsumerRegistryStore` wraps
     `getRegistry`/`registerRegistry` in `synchronized (registryStore)`
     (`ModuleManager.java:122-127`); the callee's `toResult` runs after
     `REGISTRIES_LOCK` release but still inside the store monitor, so
     `ProcessingResult` construction (→ `OUTPUT_LOCK`) happens under it. ✓
   - `REGISTRIES_LOCK ──► MUTATION_LOCK` — verified:
     `applyUnregisterRegistry` runs under `synchronized
     (REGISTRIES_LOCK)` (`RegistryManagerModule.java:90-94`) and calls
     `lockIfUnlocked()` (:~328) which acquires the registry's
     `MUTATION_LOCK`. ✓
   - `SECRET_LOCK ──► {MUTATION_LOCK, OUTPUT_LOCK}` — verified:
     `SECRET_STORE.replace(...)` invoked inside
     `synchronized (this.SECRET_LOCK)` with the store-op
     `ProcessingResult` honored inside the lock
     (`SecretManagerModule.java:88-93` et al.). ✓
2. **DeferredResult-release invariant stated.** New paragraph
   (concurrency-model.md:335-344) explicitly names the absent edge and
   explains why T-0002 holds. Verified in code: `RegistryModule` fills a
   `DeferredResult` inside `synchronized (this.MUTATION_LOCK)` and calls
   `toResult(result)` only after the monitor exits (:247-251;
   `toResult` static helper :1205-1215); `RegistryManagerModule` same
   shape (:90-97). `ProcessingResult` construction prints through
   `OUTPUT_LOCK` (`LogOutputModule.java:194`). ✓
3. **§8 last bullet rewritten** (concurrency-model.md:288-299) — now
   states the invariant correctly: `ProcessingResult` built after leaf
   release, `OUTPUT_LOCK` acquired only by whatever caller lock is still
   held, never by `MUTATION_LOCK`/`REGISTRIES_LOCK`, never the reverse.
   Citations (:247-251,:1205-1215; `RegistryManagerModule.java:90-94`)
   all check out. ✓
4. **Deadlock analysis consistent.** §9 bullets (346-361): leaf locks
   never acquire another application lock inside the monitor; no edge
   leads back into `ModuleManager.class`/`SECRET_LOCK`/store monitor/
   `CONTROLLER_LOCK`; "no cycle exists" conclusion follows from the
   corrected graph. §10.1 T-0002 wording matches. §8 happens-before
   section tells the same story. ✓

## "19 rows" correction — verified

- `stage1-inventory.md` §3 contains 19 data rows (21 `|`-lines incl.
  header+separator) — confirmed by recount.
- `STATUS.md` ur-09 row now reads "all 19 stage1-inventory §3 rows
  verdicted KEEP/REPLACE/NEW (23 table lines incl. 4 NEW rows)" —
  correct (19 + 4 NEW = 23 table rows in §7). ✓
- `concurrency-model.md` §7 carries no stale count ("acceptance: every
  row"). No "21" remains anywhere under `plan/universal-registry/`
  outside the r1 review file itself. ✓

## Non-blocking observation (pre-existing, not introduced by fix)

§9 bullet "`OUTPUT_LOCK` itself acquires no lock at all" (:352) is a
slight overstatement: `LogOutputModule.print` holds `OUTPUT_LOCK` while
calling `fileSink.print`, and `FileLogSinkModule.print` enters
`synchronized (this)` (`FileLogSinkModule.java:59,72`). So an
`OUTPUT_LOCK → fileSink-monitor` edge technically exists when the sync
sink is installed. Harmless for the deadlock conclusion — nothing
acquires `OUTPUT_LOCK` while holding the sink monitor
(`emitDeferredFailure` runs outside `synchronized(this)`), and the §8
new bullet is carefully scoped to "caller or leaf lock", which the sink
monitor is not. The r1 review already verified this section without
flagging it; recommend at most a one-word qualifier ("no *application*
lock") in a future docs pass — does not block approval.

## Summary for parent agent

ur-09 is approvable. The F1 fix is faithful to the verified source
edges, internally consistent across §8/§9/§10, and the "19 rows"
correction is applied in STATUS.md. Docs-only change; no code touched.
