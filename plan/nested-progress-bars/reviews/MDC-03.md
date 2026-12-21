# Review — MDC-03 Load-path action bars

**Verdict: APPROVED**

Reviewer: independent subagent. Scope: `apps/market-data-collector` load path
(`Processing.java`, `DataHandler.java`, `DateHandler.java`,
`DocumentWriteSupport.java`, `ProcessingTerminalProgressTest.java`,
`tools/progress/TerminalProgressSupport.java`). Working tree mixes three other
approved initiatives plus user hand-edits; hunks were attributed by content.

## Verification performed

- `git status` / `git diff` mapped; MDC-03 hunks identified inside the mixed
  diff (MDC-01 `advanceStep` move, MDC-02 progress-param threading,
  archive-integrity-repair feature code, and the user's manual
  `aggtrades-archive-open` edit are interleaved but separable).
- `mvn -B -ntp -f market-data-collector/pom.xml clean verify` re-run by
  reviewer: **BUILD SUCCESS, 19 tests, 0 failures** (matches implementer claim).
- Core API confirmed present: `LxTerminalProgressInt.advanceSkippedSteps`,
  `LxTerminalProgressControllerInt.startStepProgress(name, steps, desc,
  parentProgress)` in `sdks/core/core/.../interfaces/`.

## Checklist results

1. **Hunk mapping** — OK. MDC-03 changes are the `tryStartChildStepProgress`
   call sites + `outcome`/`finally` scaffolding; MDC-02 contributed only the
   `LxTerminalProgressInt progress` last-param overloads; MDC-01 contributed
   the day-bar `advanceStep` relocation (verified compatible — failed days now
   `advanceSkippedStep` + `continue`, success path advances after
   `updateRemoteServiceReport`).

2. **Coverage vs audit MDC list (load path)** — all silent actions barred:
   - Pre-loop remote reads → `collection-preparation` (top-level
     `tryStartStepProgress`, 2 steps, `Processing.java:153-173`). Correctly
     sequential/top-level since it runs before the day bar exists.
   - Archive download daily + monthly fallback → `klines-archive-download`
     (`DataHandler.java:247`) and `aggtrades-archive-download` (`:326`,
     `:424`), each `totalSteps=2`, fallback step closed via
     `advanceSkippedStep` when unused.
   - Zip/csv/model parse → `klines-archive-parse` (`:652`),
     `aggtrades-archive-parse` (`:713`), 3 steps each.
   - `MarketFrameParser.parse` merge → `market-frames-merge` (`:180`), 1 step.
   - Timestamp parse → `timestamps-parse` (`DateHandler.java:369`),
     `marketFrames.length` steps, `advanceStep` per frame.
   - JSON build → `market-data-json-build` (`DataHandler.java:828`),
     `marketFrames.length` steps, advances per frame including skipped frames
     (documented, matches void/log-and-continue semantics).
   - `placeDocsInBatches` → `documents-place` (`DocumentWriteSupport.java:95`),
     `documents.size()` steps advanced per batch via `advanceSteps(end-start)`
     — **per-batch bar, not per-doc spam**; fires twice/day (klines + aggTrades
     DBs). `replaceDocsInBatches` → `documents-replace` (`:156`) same pattern.
   - `updateRemoteServiceReport` → `remote-report-update`
     (`DateHandler.java:426`); `updateRemoteServiceRepairedReport` →
     `remote-repaired-report-update` (`:480`).
   - **No missing actions, no duplicate bars.** `aggtrades-archive-open`
     occurs exactly once (`DataHandler.java:494`, inside
     `buildAggTradesClusterParser`) — the user's manual edit and the
     implementer's bar coexist as a single bar; `openAggTradesClusters` →
     `buildAggTradesClusterParser` fires it once per call. The two
     `aggtrades-archive-download` sites serve disjoint paths (load vs
     integrity), never both per day.

3. **Bar mechanics** — real parent everywhere: every child call is guarded
   `progress == null ? null : tryStartChildStepProgress(progress, ...)` where
   `progress` is the threaded day-bar/`validationProgress` handle (MDC-02
   advisory honored; `collection-preparation` is the only top-level bar and
   uses the `hasActiveProgress`-gated `tryStartStepProgress`). Steps counts
   verified against loops above. Every bar uses the
   `outcome` var + `try/catch/finally` + `finishProgress` pattern; early
   `return`s inside `try` still hit `finally`. `buildAggTradesClusterParser`'s
   finally finalizes progress only — streams correctly left to the returned
   `AggTradesClusterParser` on success (unchanged ownership semantics).
   Empty-document early returns in `DocumentWriteSupport` happen **before**
   bar start — no zero-step bars.

4. **Granularity** — sane. Largest bars are per-document *step counts*
   (`documents.size()`, `marketFrames.length`, `timestamps`) advanced per
   batch/frame — one bar per action, not per item. ~12 sequential child bars
   per day matches the plan's accepted flicker trade-off.

5. **MDC-04 boundary** — `IntegrityProcessing.java` contains **no**
   `tryStartChildStepProgress` call sites (verified by grep); its diff is
   archive-integrity-repair feature work + MDC-02 param threading.
   `ProcessingValidator.java` diff is param threading only. `ArchiveContentValidator`
   is a new file from the other initiative. Bonus coverage via shared helpers
   is real and correctly scoped: `IntegrityProcessing` passes
   `validationProgress` into `fetchKlines` (:275-282),
   `openAggTradesClusters` (:354), `fetchKlinesDocs`/`fetchAggTradesDocs`
   (:436,:569), `replaceKlinesDocs`/`replaceAggTradesDocs` (:484,:657), and
   `updateRemoteServiceRepairedReport` (:702) — so download/parse/open/
   documents-replace/repaired-report bars fire under `"integrity-validation"`
   automatically. `documents-place` does not fire there (integrity uses
   replace/fetch only) — consistent.

6. **DP-3510 style** — `ProcessingResult` contracts kept, overloads delegate
   with `null` progress preserving the cosmetic contract, kebab-case bar
   names, section comments, one-param-per-line signatures, no streams/
   lambdas/`var`. Test doubles mirror real controller semantics (per-start
   progress instances, `isFinal()` gating `hasActiveProgress`) — a justified,
   well-documented fake fix; `dev_tests/` doubles deliberately untouched
   (MDC-05 scope).

## Minor observations (non-blocking)

- `updateRemoteServiceReport`/`updateRemoteServiceRepairedReport` start the
  1-step bar before the null-dates-map early return, so a skipped no-op write
  finalizes `FAILED` — honest (nothing was written) but slightly noisy;
  cosmetic only.
- `collection-preparation` advances step 2 before checking `datesResult`
  success, so a failed `getDateRange` shows 2/2 steps under a `FAILED`
  outcome — cosmetic.
- `tryToUpdateCollectedAssetsDatesMap` result remains ignored (pre-existing
  behavior, unchanged).
- `tryStartChildStepProgress` does not itself null-check `parentProgress`
  (null would attach to innermost session per its own comment); every current
  call site guards, so this is latent-only. Worth a guard or assert if the
  helper is ever called unguarded — noted for MDC-04/MDC-05 awareness.
- Manual `$ load-binance-spot-market-data` run still outstanding per the step
  table (nested rendering needs the real terminal controller); unit-level
  coverage is green.
