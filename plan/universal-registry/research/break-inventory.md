# Universal-registry break / migration inventory (ur-16)

Date: 2026-12-16. Scope: every public-API or behavioral change introduced by
ur-01..ur-13 (uncommitted on `dev` at inventory time) relative to the last
released baseline.

## Policy (D-UR-4 / DEV-004 — RESOLVED 2026-12-16)

**No backward compatibility is required for Core 2.0.** Breaking changes are
allowed; every break or consumer-observable behavior change MUST still be
documented in `CHANGELOG.md` and in the migration/behavior notes under
`docs/2.0.0/` (the fix-12 convention). The japicmp check stays wired as an
**advisory diff-tracking report** (`core/pom.xml` `japicmp-maven-plugin`,
`core/japicmp-baseline.sh`, all `breakBuildOn*` flags `false`) — it reports,
it never gates `mvn verify`.

## Baseline and method

- No release tags exist; `docs/2.0.0/migration.md` treats `1.5.x` →
  `2.0.0-beta-01` as the consumer-facing break boundary. The ur-* surface is
  entirely inside the unreleased `2.0.0-beta-01` line, so "last release" for
  this inventory = the committed `dev` tip before the ur-* working-tree
  changes (`HEAD` = `db112b9`; the japicmp baseline jar is built from
  `HEAD~1` per `japicmp-baseline.sh`, ref overridable via
  `JAPICMP_BASELINE_REF`).
- Evidence gathered three ways:
  1. `mvn -f core/pom.xml package -DskipTests` +
     `mvn -f core/pom.xml com.github.siom79.japicmp:japicmp-maven-plugin:0.28.0:cmp`
     → `core/target/japicmp/default-cli.{md,xml,diff,html}` (regenerate on
     demand; the `verify`-bound `japicmp-compat-report` execution writes the
     same files under the execution id).
  2. `git diff HEAD` review of every ur-touched production file.
  3. Cross-check against `plan/universal-registry/STATUS.md` delivery/fix-cycle
     entries and `plan/universal-registry/reviews/review-ur-*.md`.

## Verdict

**Zero binary- or source-incompatible public API changes** were introduced by
ur-01..ur-13. The japicmp report (`changeStatus` counts: 8 MODIFIED classes,
1944 NEW members, **0 REMOVED classes/methods/fields** at API level; the 22
`REMOVED` XML hits are all enum `$VALUES`-style serialization noise flagged
`binaryCompatible="true"`) shows only *added* methods on modified classes.
Every pre-existing `Lx*Int` contract keeps its signatures — all diffs under
`interfaces/**` are Javadoc/comment-only (verified by filtering diff lines:
no changed method/field declarations).

The breaks the DEV-004 policy actually has to document are therefore
**behavioral tightenings and widened concrete surface**, listed below.

## A. Added public surface (additive — not breaks, listed for completeness)

New contracts — `io.github.dp3510.core.interfaces.registry` (ur-01):

- `LxRegistryInt`, `LxRegistryEntryInt`, `LxRegistryManagerInt` — registry,
  entry-metadata, and registry-of-registries contracts.
- `RegistryBootstrapPhase`, `RegistryEntryState`, `RegistryLockState` —
  enums for the bootstrap phase machine, entry tombstone state
  (ACTIVE/REMOVED), and store lock state (UNLOCKED/LOCKED).

New contracts — `io.github.dp3510.core.interfaces.logging` (ur-10, D-UR-5):

- `LxLogEventGeneratorInt`, `LxLogInterceptorInt`, `LxLogProcessorInt`,
  `LxLogRouterInt` — the four interception-pipeline stage contracts.
  `LxLoggerInt`/`LxLogSinkInt` signatures are **unchanged**.

New implementation types — `io.github.dp3510.core.registry` (ur-02/04/07/13):

- `RegistryModule` (`LxRegistryInt` impl: typed+keyed stores under one
  monitor, immutable `RegistryEntryModule` metadata, ACTIVE/REMOVED
  tombstones, atomic idempotent `requestUnlock`/`requestLock`),
  `RegistryManagerModule` (`LxRegistryManagerInt` impl: registry-of-registries
  + bootstrap phase + manager gate), `RegistryEntryModule`,
  `RegistryMutationBatch`, `RegistryOperationEvent`,
  `RegistryOperationKind` (12 kinds), `RegistryUnlockToken` (public type,
  package-private ctor — minted only inside `core.registry`).
- `RegistryOperationEventEmitter` is package-private (not public API).

New composition root — `io.github.dp3510.core.core` (ur-03):

- `RegistryBootstrapModule` — opens the bootstrap window idempotently,
  stores the manager under the reserved fixed-root key
  `ModuleManagerModule.REGISTRY_MANAGER_KEY` (`"registry-manager"`), and
  `completeBootstrap()` flips the phase then LOCKs the root registry.

New pipeline types — `io.github.dp3510.core.tools.debugging` (ur-10/11/13):

- `LogEvent<T>` — immutable structured event model (never formatted).
- `LogEventGeneratorModule`, `LogEventProcessorModule`,
  `LogEventRouterModule`, `LogEventPipelineModule` — stage implementations;
  the pipeline orchestrator is hosted inside `LogOutputModule`.

New public methods on existing types (all additive):

- `ModuleManager.getRegistryManager()`,
  `ModuleManager.registerConsumerRegistryStore(LxRegistryInt)` (ur-03/07).
- `ModuleManagerModule.REGISTRY_MANAGER_KEY` (public static final String),
  `ModuleManagerModule.getRegistryStore()`.
- `LogOutputModule.emitEvent(LogEvent)`,
  `LogOutputModule.registerLogInterceptor(...)`,
  `LogOutputModule.unregisterLogInterceptor(...)` (ur-11).
- `getRegistryStore()` concrete accessors returning `RegistryModule` on
  `TerminalModule`, `SecretManagerModule`, `ExecutionManagerModule`,
  `ModuleManagerModule`, `BuilderRegistry`, `ModuleFactoryRegistry`
  (ur-05/07/08 widened-surface note — see §D hazard).

## B. Behavioral divergences (documented breaks/changes)

| # | Step | Change | Old behavior | New behavior | Migration note |
|---|------|--------|--------------|--------------|----------------|
| B1 | ur-07 r1 | `SecretManagerModule.put("", secret)` | CHM stored the secret under the empty-string key | Rejected up front with an `ERROR` `ProcessingResult`; nothing stored | Never use empty keys; they were never addressable through any documented API. No consumer migration expected. |
| B2 | ur-06 | `storeFixedRootModule` pair validation | Any type↔key pair passing the two independent membership checks was accepted (DEV-002) | Only declared `FIXED_ROOT_PAIRS` (type↔key↔bootstrap owner) accepted; mismatched/undeclared pairs rejected with `WARNING` | Only affects callers bypassing `ModuleManager`'s typed setters with hand-built pairs — an internal/composition-root path. Legitimate pairs unchanged. |
| B3 | ur-05 | Fixed-root typed+keyed write atomicity | `storeFixedRootModule` wrote typed and keyed maps in two separate puts (non-atomic; an observer could see one without the other) | Single `RegistryMutationBatch` under one `MUTATION_LOCK` hold — both-or-neither | Concurrency-hardening only; no single-threaded observable change. |
| B4 | ur-07 r1/r2 | Secret-store mutation honesty under a LOCKED store | CHM mutations always "succeeded" | `put`/`remove`/`clear`/`useAndClear` propagate the store's `ProcessingResult`; a rejected mutation keeps the secret ACTIVE (not zeroed) and returns an error — and `useAndClear` on a rejected removal **skips the action entirely** (all-or-nothing: no copy, no zero, no action execution; the secret stays stored and active) | Only reachable when the consumer-owned store is locked — a state consumers cannot produce through public API today. Documented as honest-failure semantics. |
| B5 | ur-13 | Registry-operation log records | Each registry mutation produced one plain `ProcessingResult` console/file line | Same single routed line (byte-identical text, `dataOutput=false`), now carrying a structured `RegistryOperationEvent` payload through the pipeline; custom `LxLogSinkInt`/interceptor consumers see the new event type | Log *volume* unchanged (one line per mutation, same gating via `WARNING_OUT_PUT` etc.); sinks that pattern-match payload types must tolerate `RegistryOperationEvent`. `applySeedBatch`, `clearForTests`, `lockIfUnlocked`, and all read paths deliberately emit nothing. |
| B6 | ur-08a | Execution workload registry backing | `registeredWorkloads` CHM inside `ExecutionManagerModule` | NON-ROOT keyed `RegistryModule` store `core-execution-workload-registry` | Duplicate-registration rejection keeps the same "already registered" error shape for the returned `ProcessingResult`, **but now emits TWO log lines** — the store's WARNING "keyed entry already registered" plus the module's ERROR — vs one line on the CHM path (ur-08a O1 + ur-05 O6: the `exists()`-pre-check `register()` race also surfaces a store WARNING where `putIfAbsent` was silent). `getRegistryStore()` accessor added (see §D). |
| B7 | ur-11 | `ProcessingResult` emission path | Constructor called private `tryOutPut`/`tryOutPutWithStackTrace`/`printOutput` writing directly to `LogOutputModule.print` | Constructor builds a `LogEvent` (same `createdAt`) and calls `LogOutputModule.emitEvent` → interceptors → processor → router; routed line verified byte-identical (`ProcessingResultEventPipelineTest`) | Output text, toggles, error-stream derivation, and `*WithoutOutput` quiet semantics unchanged. New interception points are additive; an interceptor/processor/router failure can now drop or suppress a line where before there was no such stage — see ur-11 contract docs (`intercept` error = drop, `process` error = suppress). |
| B8 | ur-07 | Terminal command registration log volume | Each `placeCommand` emitted one "was placed" `ProcessingResult` line | Each `placeCommand` now additionally emits the store's `register()` result — ~30 extra INFO lines during terminal construction/startup (one per registered command; ur-07 review note) | New consumer-visible log volume on a startup path; downstream log parsers/sinks see the additional lines. Same class of change as B5. No functional change. |
| B9 | ur-05 | `exists()`→`replace()` upsert check-then-act contract | Facade `replaceModule`-style flows were update-only: CHM `replace` returned `false` on an absent key | The underlying universal `replace` is an **upsert**: on the exists→replace race window (concurrent remove between the pre-check and the replace) a removed entry can be **resurrected** where CHM `replace` would have returned false (ur-05 O1; documented in code + `research/concurrency-model.md` accepted non-atomic edges) | The facade's exists-pre-check preserves the update-only contract for single-threaded callers; only concurrent remove+replace interleavings observe the weaker semantics. Accepted race per ur-05/ur-09 — recorded here for completeness. |

## C. Verified non-changes

- **No signature changes** on any `Lx*Int` interface, `ModuleManager` facade,
  `LxModuleRegistryInt`, `LxTerminalInt`, `LxSecretStoreInt`,
  `LxExecutionManagerInt`, `LxLoggerInt`, `LxLogSinkInt` — confirmed by
  japicmp (0 REMOVED) and by comment-only interface diffs.
- **`ProcessingResult` public API unchanged** — ur-11 removed only *private*
  methods (`tryOutPut`, `tryOutPutWithStackTrace`, `printOutput`,
  `isOutPutEnabled`, `isFileOutPutEnabled`); all factories/getters intact.
- **`System.out`/`System.err` dispositions (ur-12)**: comment-only. All 29
  canonical emission sites re-verified; 24 STREAM-LEVEL-ONLY (interactive
  prompts/ANSI), 4 SINK-INTERNAL, 1 FORBIDDEN (OOM emergency line). Zero
  behavior change; dispositions recorded in
  `research/log-channel-inventory.md` §2.3.
- **ur-08b/08c**: evaluated and dispositioned NOT-A-REGISTRY / internal-only —
  no public surface touched.
- **ur-09**: comment-only lock-discipline pointers; **ur-10**: contracts +
  test scaffolding only.
- **ur-10 `LogEvent` status derivation — verified NON-divergence**:
  `LogEvent` derives `logStatus == null → INFO on success / ERROR otherwise`
  (`LogEvent.java:110`), identical to `ProcessingResult`'s own default
  (`ProcessingResult.java:116`). `LogEvent` takes `Boolean success` (nullable)
  where `Boolean.TRUE.equals(null)` yields ERROR — unreachable in practice
  because every event is built from a `ProcessingResult` whose `success` is a
  primitive. No behavioral delta; recorded to close review-ur-10's watch item.

## D. Widened concrete surface — hazard notes (not breaks, but new risk)

- `getRegistryStore()` returns the live `RegistryModule`: callers can
  bypass facade guards (fixed-root checks, exists-pre-checks) and mutate
  store state directly, including reading live `char[]` secret payloads
  without `SECRET_LOCK`. Contract documented on `SecretManagerModule` and
  `TerminalModule`: **test/bootstrap inspection only**. Hardening candidate
  for a later step if review objects.
- `RegistryUnlockToken` is package-private-constructible but the type is
  public; root UNLOCK privilege is capability-by-obscurity per the ur-04
  DECISION record (explicit UNLOCK + WARNING audit, not prevention).
- Consumer-owned stores are UNLOCKED for the process lifetime by
  convention; a consumer that locks its own store changes mutation
  semantics for everyone sharing it (see B4).
- **ur-06 O1 — keyed-only `storeFixedRootModule` asymmetry (pre-existing,
  recorded per review-ur-06):** the keyed-only 2-arg overload still accepts
  the three PAIRED fixed-root keys, so a keyed-only write can diverge the
  keyed entry from its typed pair. The pair-validating 3-arg overload (ur-06)
  does not cover this path.
- **ur-06 O2 — typed `addModule(Class,T)` lacks a fixed-root-type guard
  (pre-existing, recorded per review-ur-06):** registering a module under a
  fixed-root *type* through the typed registry API is not rejected the way
  fixed-root *key* writes are; protection relies on callers using the
  composition-root paths.

## E. CHANGELOG / docs pointers

- `CHANGELOG.md` `[2.0.0-beta-01]` — Added/Changed entries for the
  universal registry, the log event pipeline, and every B-item above.
- `docs/2.0.0/components/ProcessingResult.md`,
  `docs/2.0.0/components/LogOutputModule.md`,
  `docs/2.0.0/components/SecretManagerModule.md`,
  `docs/2.0.0/logging/README.md` — behavior notes updated in place.
  **Ruling recorded (orchestrator, ur-16 fix-cycle):** `docs/2.0.0/` edits
  are ACCEPTED de-facto until the doc-06 migration — precedent: ur-03,
  ki-09, ki-14 approved edits in the same tree; the edited pages have no
  top-level evolving copy yet (doc-03 pending), so the notes will propagate
  correctly at copy time. The "fix-12 convention" citation refers to the
  behavior-note practice, which predates but is consistent with the
  doc-02 IA freeze (frozen-snapshot rule targets post-release drift, not
  pre-release accuracy fixes).
- Full architecture/migration prose for the registry surface is owned by
  ur-19 (docs drafts → doc-* program IA); this inventory is the break
  record, not the subsystem documentation.

## F. Re-check obligation (ur-16 acceptance)

Every ur-* step's `backward-compat impact` field was re-checked against the
resolved policy:

- ur-01 "additive-only preferred but NOT required" → satisfied (additive).
- ur-02/03/05/07/08/09/10/12/13 "internal / SPIs unchanged / none" →
  confirmed; deviations recorded as B1–B9.
- ur-04 "internal only IF public signatures preserved" → confirmed.
- ur-06 "tightening validation only" → B2.
- ur-11 "`LxLoggerInt`/`LxLogSinkInt` signature changes permitted" → none
  were needed; B7 records the emission-path change instead.
- All "document the break" obligations are discharged by §B + CHANGELOG +
  docs notes above.
