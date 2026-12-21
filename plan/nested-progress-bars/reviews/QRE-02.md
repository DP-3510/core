# QRE-02 review — `dataset-load` parent step bar in RemoteDatasetLoader

Reviewer: independent subagent. Date: 2026-12-14.
Verdict: **APPROVED**

## Scope verified

Repo `apps/quant-research-engine`, module `quant-research-engine/quant-research-engine`.
`git status` shows 4 modified files; QRE-02's change is confined to
`simulations/datasets/RemoteDatasetLoader.java` (+77/-23 lines). The other
modified files (`tools/loaders/KlineLoader.java`, `tools/loaders/AggTradesLoader.java`,
`tools/progress/TerminalProgressSupport.java`) belong to QRE-01 and were not
touched by this step — confirmed by diff inspection (no `dataset-load` strings
outside RemoteDatasetLoader).

## Checklist results

### 1. Three paths — bar lifecycle

**`loadInMemoryDataset` (RemoteDatasetLoader.java:141-202)**
- `datasetProgress`/`datasetProgressOutcome=OUTCOME_FAILED` declared before `try` (:150-151).
- `featurePairCount` computed pre-start (:159-165): counts `assets` entries whose
  `featureVersionsPerPair` value is non-null. `totalSteps = assets.size() + featurePairCount`
  passed as `long` (:166). `tryStartStepProgress` returns null for totalSteps<1 →
  safe when assets empty.
- `advanceStep` once per asset after `framesPerPair.put` (:174); error return on
  failed frames skips the advance — correct (failed unit doesn't count).
- `loadFeatureStatements` called only when `featureVersionsPerPair` non-empty
  (:183-190); inside it advances once per pair with non-null version (:697),
  including the null/empty-frames case — matching the `featurePairCount` term.
- `OUTCOME_COMPLETED` set at :192 immediately before the success return; `finally`
  calls `finishProgress` (:199-201). All early `return ProcessingResult.error`
  paths and exceptions finalize the bar as FAILED via the finally — exactly once.

**`loadCompactDataset` (:212-289)**
- `totalSteps = assets.size()` (:235); `advanceStep` once per asset at loop end
  (:276). Verified the loop body has no `continue`/skip path that would bypass
  the advance — every non-error path reaches :276. `featuresDeferred` runs
  correctly show only the frames/pack phase (no feature work exists then).
- `OUTCOME_COMPLETED` at :279, `finally` finish at :286-288.

**`loadSlicedDataset` (:300-450)**
- `totalSteps = pairNames.size()` where `pairNames` is the sorted TreeSet union
  of assets (:322-330) — deduped, so no double-count possible.
- `advanceStep` once per pair at :380 after frames/statements released. Loop has
  no `continue`; only error/interrupt returns bypass it (correct — bar fails).
- `OUTCOME_COMPLETED` at :440 after `SlicedDataset.tryToBuild` success; finally
  at :447-449. Post-loop fingerprint/version-block/provider-build work runs under
  the open bar — cosmetic and consistent with the "pre-pass" scope.

### 2. Step-count correctness (in-memory path)

`featurePairCount` iterates `assets` (with index loop, DP-3510 style); the
feature phase iterates `framesPerPair.keySet()`. These match exactly when `assets`
has unique entries — `framesPerPair` collapses duplicates, so a duplicated asset
with a configured version would under-advance by the duplicate count. Implementer
disclosed this in reports/QRE-02.md:59-63; asset lists are unique in practice and
under-advance only leaves the bar below 100% before `complete()` — cosmetic,
non-blocking. Feature-version keys not present in `assets` are ignored on both
sides consistently. No over-count path found.

### 3. `datasetProgress` param threading

`loadFeatureStatements` is `private` with exactly one call site (:186) — signature
change breaks nothing. `datasetProgress` is null-safe end-to-end:
`tryStartStepProgress` may return null (totalSteps<1, no controller), and
`advanceStep`/`finishProgress` both early-return on null
(TerminalProgressSupport.java:69-70, 105-106). Caller never passes literal null
but the callee tolerates it anyway.

### 4. Nesting

Parent `dataset-load` bar starts before any inner bar in all three paths; inner
bars (`dataset-frames-load` at :624 inside `loadFramesForAsset`, `features-load`
inside the features loader) use the same `tryStartStepProgress`, which under the
new core controller attaches to the innermost live session
(TerminalProgressSupport.java:47-50 comment confirms). Inner bars untouched.
`dataset-slice-load` in `RemoteDatasetSliceProvider.java:175` is unmodified —
runs later at slice-activation time, correctly outside this pre-pass.

### 5. Replaced comment

Old comment (:289-292 pre-change) claimed a wrapper bar "would suppress them via
hasActiveProgress" — true under the old single-session API, false now. New
comment (:327-329) accurately states the parent bar exists and inner bars nest
through the core nested-session API. Accurate.

### 6. DP-3510 style

Conventions followed: indexed `for` loops (no enhanced-for), `ProcessingResult`
everywhere, `//` section comments, 4-space indent, same-line braces, result
variables, `OUTCOME_*`/finally pattern identical to the adjacent
`loadFramesForAsset` (:611-663). `assets.size() + (long) featurePairCount` cast
is correct (int+long→long for the `long totalSteps` signature).

### 7. Build & tests (reviewer-run)

- `cd quant-research-engine/quant-research-engine && mvn -q clean compile` → exit 0.
- `mvn -q dependency:build-classpath -Dmdep.outputFile=/tmp/qre-cp.txt` then
  `java -cp "target/classes:$(cat /tmp/qre-cp.txt)" ...RunAllDevTests` →
  29 × `_DEV_TEST_OK`, 0 failures (ERROR lines are expected negative-path
  scenarios). Matches implementer's claim.

## Non-blocking observations

- In-memory path: the `DatasetValidator.validateAllSequences` phase (:177-180)
  and the features-loader null check run under the open bar without step
  granularity — bar sits below 100% during validation. Cosmetic only.
- Duplicate-asset under-advance in `featurePairCount` (disclosed; cosmetic).
- Sliced path: post-loop fingerprint hex/provider build/`tryToBuild` run under
  the open parent bar with no further advances — bar sits at ~100% briefly.
  Cosmetic only.
