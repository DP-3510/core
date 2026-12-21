# Review — MDC-04 Integrity-path action bars

**Verdict: APPROVED** (with advisories)

Scope judged: MDC-04 hunks only. The working tree mixes archive-integrity-repair
(all of `ArchiveContentValidator.java`, `AggTradeBoundsDeriver.java`, most of the
integrity pipeline in `DataHandler.java`/`IntegrityProcessing.java` are new
uncommitted code), MDC-01..03, and possible user hand-edits — those were not
re-reviewed. `ArchiveContentValidator.java` and `AggTradeBoundsDeriver.java` are
untracked files, so "continue→if/else" conversions could not be diff-verified
against a baseline; current-loop semantics were verified directly instead.

## Verification performed

- `mvn -B -ntp -f market-data-collector/pom.xml clean verify` → **BUILD SUCCESS,
  19 tests, 0 failures** (re-run by reviewer).
- Every claimed bar exists, is a child of the threaded `validationProgress`
  (`"integrity-validation"` day bar), and is guarded by
  `progress == null ? null : tryStartChildStepProgress(...)`:

| bar | file:lines | steps | advance | finalize |
| --- | --- | --- | --- | --- |
| `aggtrades-cluster-parse` | `IntegrityProcessing.java:385-406` | `clusterSize` | `advanceSteps(parsedCluster.length)` on success | inner `try/finally` + `finishProgress`; `COMPLETED` on any successful fetch incl. empty EOF cluster, `FAILED` on error |
| `aggtrade-bounds-derive` | `AggTradeBoundsDeriver.java:133-153` | `aggTrades.length` | `advanceStep` per fed aggTrade (nulls consume step) | `try/finally`, `FAILED` default |
| `aggtrade-bounds-build` | `AggTradeBoundsDeriver.java:178-203` (`getAggTradeBounds`), `:228-255` (`getIdBounds`) | `klines.length` | `advanceStep` per kline, if/else on null first/last | `try/finally` |
| `documents-validate` | `ProcessingValidator.java:154-218` (`validateIdsInBatches`) | `ids.size()` | `advanceSteps(batchIds.size())` per batch | bar created after empty-ids early return; `try/finally`; early `return`s inside batch loop finalize `FAILED` with partial steps |
| `documents-fetch` | `DataHandler.java:1275-1314` (`fetchDocsInBatches`) | `ids.size()` | `advanceSteps(end - start)` per batch, null-doc batch still advances | `try/finally`; fetch-error `return` finalizes `FAILED` |
| `documents-recover` | `DataHandler.java:921-981` (`recoverKlines`), `:1027-1094` (`recoverAggTradesCluster`) | `idsToRecover.size()` | `advanceSteps(batchIds.size())` on EVERY batch exit path (empty batch, parse fail, place fail, success) — verified against `git diff`, all `continue` paths advance exactly once before continuing | `recoverOutcome = COMPLETED iff fullyRecovered` |
| `documents-compare` | `ArchiveContentValidator.java:186-227` (`compareKlinesDay`), `:255-296` (`compareAggTrades`) | `refKlines.length` / `aggTrades.length` | `advanceStep` once per item at loop bottom; `storedDoc == null → continue` correctly converted to `if (storedDoc != null) {...}` so skipped docs still advance | `try/finally`; `expectedDoc == null` early return finalizes `FAILED` |
| `kline-bounds-check` | `ArchiveContentValidator.java:325-396` (`checkBoundsDisjointness`) | `refKlines.length` | `advanceStep` once per outer `i` at `:370`, unconditional — inner `j`-loop `continue`s consume no step (correct, they are not steps) | `try/finally` |

- **Exactly-once advancement**: verified in all loops. The recover loops keep
  `continue` for per-id failures but advance per *batch* (`batchIds.size()`),
  so each requested id consumes exactly one step. Compare/bounds loops advance
  at loop bottom unconditionally. No double-advance, no skipped iteration.
- **Finalize on all paths**: every bar uses the `outcome` variable +
  `try/finally` + `finishProgress` pattern; early returns inside the inner try
  still hit `finally`. Bars are created only after empty-input early returns
  (`validateIdsInBatches:144`, `recoverKlines:899`, `recoverAggTradesCluster:1008`,
  `fetchDocsInBatches:1264`), so no zero-step ghost bars except the documented
  EOF cluster-parse bar.
- **No duplication vs MDC-03**: `documents-place`/`documents-replace` live only
  in `DocumentWriteSupport`; `klines-archive-*`/`aggtrades-archive-*` only in
  `DataHandler` fetch/parse helpers; `remote-repaired-report-update` only in
  `DateHandler`. Grep confirms the new bar names appear only in the five MDC-04
  files. `replaceKlinesDocs`/`replaceAggTradesDocs` correctly delegate to the
  MDC-03 `documents-replace` bar (`DataHandler.java:1190-1196, 1226-1232`).
- **Progress threading**: all `IntegrityProcessing` call sites pass
  `validationProgress` (`:282, :322, :341, :354, :421, :436, :447, :459, :478,
  :489, :507, :555, :577, :592, :615, :629, :641, :680, :725`). Backward-compat
  overloads delegate with `null` (`ProcessingValidator.java:102,119`,
  `DataHandler.java:888,997,1112,1142`, `AggTradeBoundsDeriver.java:94,121,166,216`).
- **Style**: `ProcessingResult<T>` everywhere, `// SECTION` comments,
  one-param-per-line signatures, no streams/lambdas/var/enhanced-for,
  `catch` on new line, `this.`-style consistent with the file. Import sections
  correct (`TerminalProgressSupport` under `// own` in all three files; the
  `RemoteConfigurations`-under-`// sdk` oddity in `ProcessingValidator.java:17`
  is pre-existing, not MDC-04).

## Advisories (non-blocking)

1. **Bar volume / flicker**: `MDC_CLUSTER_SIZE` defaults to 200,000
   (`CollectorPerformanceConfigurations.java:45`). A busy day can produce
   ~5-15 aggTrades clusters, each spawning ~5 sequential child bars
   (cluster-parse, bounds-derive, documents-validate, documents-fetch,
   documents-compare, plus recover/replace when needed) — roughly 30-90 child
   bar lifecycles per day on top of the ~6 kline-phase bars. This matches the
   plan's explicit "per-cluster fetch/validate/recover/compare/replace"
   granularity and the every-action rule, and bars are sequential siblings
   under the day bar rather than simultaneous, so the 8-row cap is not
   exceeded at once. Borderline but per-spec — no redesign demanded. If
   flicker proves objectionable in the manual `$ validate-integrity` run,
   collapsing per-cluster bars into one `cluster-processing` bar with
   `advanceSteps` is the fallback, at the cost of losing per-action
   attribution.
2. **Step-count weight**: `documents-compare` (aggTrades) and
   `aggtrade-bounds-derive` use `totalSteps = aggTrades.length` (up to 200k)
   with one `advanceStep` per item — up to ~200k progress-controller calls
   per cluster. Presumably throttled by the core renderer, but worth watching
   in the manual run; `advanceSteps(batchSize)` would be cheaper if it becomes
   a problem.
3. **`aggtrades-cluster-parse` totalSteps is the configured `clusterSize`**,
   not the actual cluster length — the final partial cluster and the
   terminating empty cluster complete below 100%. Documented as cosmetic in
   the report; acceptable.
4. **Working-tree hygiene**: `dev_tests/IntegrityProgressDevTest.java` and
   `dev_tests/in_memory/Recording*.java` are modified in the tree although the
   MDC-04 report claims dev-test stubs were untouched — presumably MDC-05
   work-in-progress or user edits. Not an MDC-04 defect, but the eventual
   commit split must keep them out of the MDC-04 commit.
5. Manual `$ validate-integrity` run still pending per the step table
   (nested bars render only under the real terminal controller).
