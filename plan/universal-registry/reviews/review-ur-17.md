# Review — ur-17 (function inventory + test-evidence extension, Part XI)

- Reviewer: independent subagent review
- Date: 2026-12-16
- Artifact: `plan/universal-registry/research/ur-test-evidence.md` (167 lines)
- Spec: `plan/universal-registry/sections/01-architecture-plan.md` ur-17 (~L497-522)
- Mode verified: fallback — `plan/external-audit/research/feature-inventory.md` and `feature-test-matrix.md` confirmed untouched (`git status` clean for those paths); initiative-local delta produced per spec-sanctioned fallback.

## Verdict: CHANGES-NEEDED (minor — documentation arithmetic/factual fixes only; no coverage claim is inflated and no gap is hidden)

The substance is sound: the inventory is complete, every spot-checked test mapping is real, all three gaps are verified genuine, and test-class/test counts are exact. Four corrections are needed before merge because this artifact's entire value is precise traceability data.

## What was verified

### 1. Inventory completeness — PASS

Mechanical enumeration of the uncommitted ur-01..ur-13 surface matches the artifact exactly:

- `interfaces/registry/`: 6 files on disk = URC-01..06 (3 `Lx*Int` + 3 enums). ✓
- `interfaces/logging/`: 4 new `Lx*Int` (URL-01..04) + `LxLogSinkInt`/`LxLoggerInt` modified rows (URL-05/06). The other 4 modified logging interfaces (`LxLogAuditTargetResolverInt`, `LxLogAuditVisitorInt`, `LxLogFileReaderInt`, `LxLogLineParserInt`) are javadoc-only diffs — verified zero added non-comment lines — so exclusion is correct. The 78 modified `interfaces/**` files tree-wide are likewise javadoc-only (verified: no added code lines in the whole `git diff interfaces/`).
- `core/registry/`: 8 files = URG-01..08, including package-private `RegistryOperationEventEmitter` correctly inventoried as non-public. ✓
- `tools/debugging/`: 5 new pipeline types (URL-07..11) + modified `LogOutputModule`/`ProcessingResult` (URL-12/13). ✓
- `core/core/` + migrated stores: `RegistryBootstrapModule` (URG-09 — all 6 public members incl. `issueRootUnlockToken()`, `ROOT_REGISTRY_ID`, `REGISTRY_MANAGER_KEY` constant folded into the row), `ModuleManager.getRegistryManager`/`registerConsumerRegistryStore` (URG-10/11), `ModuleManagerModule.REGISTRY_MANAGER_KEY`/`FIXED_ROOT_PAIRS`/`getRegistryStore` (URG-12), `BuilderRegistry`/`ModuleFactoryRegistry`/`TerminalModule`/`SecretManagerModule`/`ExecutionManagerModule.getRegistryStore()` + `getRegisteredWorkloadCount()` (URG-13..16). A scan of all `+ public` lines in `git diff core/src/main/java` shows every added public member maps to an inventoried row — nothing missed.
- ur-14..16 surfaces correctly excluded: `HttpResponseBodyBudgetModule`/`HttpResponseBodyReaderModule` + `DEFAULT_HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES` (ur-15), `ExecutionManagerDispatchFailureRegressionTest` (ur-14), `docs/**` (ur-16) are all out of scope and absent from the delta.

### 2. Coverage spot-checks — PASS (10+ items)

All cited test classes exist with exact counts: RegistryModuleTest 8, RegistryManagerModuleTest 7, RegistryProtectionTest 9, RegistryOperationEventTest 10, RegistryBootstrapModuleTest 12, LogEventPipelineContractsTest 2, LogEventPipelineModuleTest 6, LogEventTest 4, ProcessingResultEventPipelineTest 9 = **67** ✓; ModuleManagerModuleTest 13, ExecutionManagerModuleTest 22 confirmed.

Spot-checked mappings are real, not name-dropped: `testLockGateBlocksEveryMutation`, `testKeyedEntryLifecycle`, `testMutateUnlocked*` (5 batch tests in RPT), `testConsumerStoresSelfRegisterWithManager`, `testModuleStoreIsBackedByUniversalRegistry`, `testBootstrapCompletionLocksRootRegistry`, `testProcessorSuppressesEventWhenAllOutputsDisabled`, `testProcessingResultLineIsByteIdenticalToGetLog`, `testFileRouteReceivesEventWhenConsoleToggleDisabled`, `testInterceptorReceivesProcessingResultEvents` — all present and behavior-asserting. "Covered (indirect)" rows (URG-12/13/16, URG-03) are honestly parenthesized; URG-16 even flags the unasserted store-identity as an ur-18 candidate. No inflation found — if anything the artifact is conservative (marks branch-level gaps `partial` that a laxer reviewer would call covered).

### 3. Gap verification — ALL THREE REAL

- **G-1**: `grep registerRoute|unregisterRoute` over `src/main` → only the contract + `LogEventRouterModule` impl; the sole test reference is `RecordingRouter` in `LogEventPipelineModuleTest` which *implements* the interface stubs — no test exercises the built-in router's named-route table. Zero production callers. REAL.
- **G-2**: `addTypedRemove`/`addKeyedRemove` appear only at their definitions in `RegistryMutationBatch.java:54,76`; `TYPED_REMOVE`/`KEYED_REMOVE` dispatch legs exist in `RegistryModule.java:880,892,910` but no call site anywhere in `src/main` or `src/test`. REAL.
- **G-3**: `ModuleManager.registerConsumerRegistryStore` (`ModuleManager.java:111`) has 4 prod callers (SecretManagerModule:324, ExecutionManagerModule:1359, TerminalModule:137/162/187) but zero direct test references — only the happy path is exercised via RBMT self-registration tests. No-op branches genuinely untested. REAL.

### 4. Format vs mat-02/mat-04 — MOSTLY MATCHES

- §3 matrix rows `| ID | Public type | Covering tests | Status |` match mat-04's 4-column format exactly; status legend semantics consistent.
- §1 inventory tables use `| ID | Public type | Kind | Responsibility |` — mat-02 uses 5 columns including `Package`. See finding F4.
- §6 merge instructions are concrete and usable (verbatim-append directives per subsection, headline-count updates, Tree-header note).

## Required fixes

- **F1 — §4 totals row contradicts its own bucket rows.** The three bucket rows sum to **4 partial rows** (URL-04, URL-10 named-route leg, URG-04, URG-11) over **3 root causes** (G-1, G-2, G-3), but the Total row claims "3 partial / 2 root causes" (31+4=35 checks out arithmetically; the partial/root-cause counts do not). Fix the Total row to "4 partial rows / 3 root causes (G-1 spans URL-04+URL-10)" — or explicitly state the dedup convention used. The same wrong numbers propagated into the implementer report and STATUS.md row for ur-17.
- **F2 — URL-05 description is factually wrong.** `LxLogSinkInt`'s 3-arg `print(output, errorStream, logStatus)` default overload **already existed at HEAD** (`git show HEAD:...LxLogSinkInt.java` shows it); the ur-* diff is javadoc-only, identical in kind to URL-06. Change "Added status-aware default print overload" to "Javadoc added; 3-arg default overload pre-existed — no signature delta" (or drop URL-05 to a note like the audit-interface files).
- **F3 — §6 contract-count estimate is wrong.** "contracts 78 → 90 files" does not follow from the delta: +10 new files in `interfaces/` → 88 total files, or +7 new `Lx*Int` (the 3 registry enums are not `Lx*Int`) → 85 by mat-02's own "77 Lx*Int + Processing.java" counting rule. Fix to ~88 files / 85 `Lx*Int`, keeping the "recount mechanically at merge" hedge.
- **F4 — minor: §1 rows lack mat-02's `Package` column.** Merge instructions say "append rows verbatim"; either add the package column to §1.1–1.5 or amend §6 to tell the mat-02 owner to supply it. All packages are uniform per subsection so this is a one-line note.

## Non-blocking observations

- Method-level §2 tables exceed mat-04's row-per-type granularity — additive value, keep.
- G-4/G-5 "note, not a gap" rows are a good honest-touch pattern; consistent with the step's "explicit gaps, not silent debt" acceptance.
- `RegistryBootstrapModule`'s 6 public members are folded into the single URG-09 row rather than method-mapped — acceptable since §3 is type-granular like mat-04, but a one-line method list in the URG-09 responsibility cell would future-proof the merge.
