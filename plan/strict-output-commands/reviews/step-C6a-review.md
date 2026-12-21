# Review — STEP C6a (log-audit engine package)

- Step: C6a — `core.tools.debugging.audit` package + `ProcessingResult` quiet fabrics + `FileLogSink.ANSI_COLOR_PATTERN` visibility.
- Stage: EXECUTE / impl review, round 1.
- Date: 2026-12-15.
- Reviewer: independent reviewer agent (did not write this code).

## Verdict: APPROVED

## Evidence inspected

Files read in full:

- `core/src/main/java/io/github/dp3510/core/tools/debugging/audit/LogEntry.java`
- `.../audit/LogLineParser.java`
- `.../audit/LogFileReader.java`
- `.../audit/LogAuditStatistics.java`
- `.../audit/LogAuditVisitorInt.java`
- `core/src/main/java/io/github/dp3510/core/tools/debugging/ProcessingResult.java` (full file + `git diff`)
- `core/src/main/java/io/github/dp3510/core/tools/debugging/FileLogSink.java` (diff + write/strip path, lines 78-122, 190-273)
- Tests: `LogLineParserTest` (9), `LogFileReaderTest` (5), `LogAuditStatisticsTest` (7)
- Spec: `plan/strict-output-commands/sections/commands-and-output.md` §"$ log-audit"; `research/00-index.md:16,28`; `PLAN.md:71`.

Verification I produced myself:

- `mvn -B -ntp -f core/pom.xml test -Dtest='LogLineParserTest,LogFileReaderTest,LogAuditStatisticsTest,ProcessingResultTest,FileLogSinkTest'` → **BUILD SUCCESS, 28 tests, 0 failures** (21 audit + ProcessingResultTest + FileLogSinkTest 5/5). Ran once, no flakes, no retry needed.
- Live suppression evidence in the same surefire output: `LogLineParserTest` emitted exactly ONE console line (`Variable [line] is null.` for the null-line case, which intentionally uses the printing `error` fabric); the other 8 parse results — 6 `successWithoutOutput` + 2 `errorWithoutOutput` — printed nothing. `LogFileReaderTest` likewise shows only the deliberately-printing visitor/parser-error results; all per-line accumulate/visit results were silent.

## Checklist results

### 1. ProcessingResult quiet fabrics — VERIFIED CORRECT

- `outputSuppressed` is a `private final boolean` set only via the new 7-arg private constructor; the two quiet fabrics (`successWithoutOutput` :144-150, `errorWithoutOutput` :201-214) are the ONLY callers passing `true`. All pre-existing factories delegate with `false` — no leak into normal results.
- The flag short-circuits the constructor before `tryOutPut()`/`tryOutPutWithStackTrace()` (:84-88). Those are the ONLY emission paths; `printOutput` → `LogOutput.print` fans out to console AND file sinks, so suppression covers both sinks by construction.
- `ProcessingResult` overrides no `equals`/`hashCode`/`toString` — the flag cannot affect equality or string rendering.
- Payload intact: `getData()`, `getLog()` (lazy `logBuilder`), `getStackTrace()`, `getCreatedAt()` all still work on suppressed results — confirmed by audit tests asserting `getData()`/`getLevel()` on quiet results.
- `dataOutput=false` on quiet fabrics means even `getLog()` consumers won't get a data dump — consistent with per-line use.
- Design necessity confirmed: without suppression every scanned log line would emit a new `ProcessingResult` log record (infinite-ish amplification while auditing the very sink being written). Correct and minimal.

### 2. LogLineParser regex vs real format — VERIFIED

- `ProcessingResult.logBuilder` (:232-238) emits `"[%s] [%s]\t%s\t%s"` where the level segment is `getColoredPrefix` output e.g. `ESC[32m[INFO]     ESC[0m` — i.e. `[LEVEL]` + padding spaces + tab.
- `FileLogSink.write` (:91) runs every output through `stripConsoleColors` → `ANSI_COLOR_PATTERN` before writing, so file lines are `[yyyy-MM-dd] [HH:mm:ss.SSS]\t[INFO]     \tmsg` — exactly what `HEADER_PATTERN` (`^\[(\d{4}-\d{2}-\d{2})\] \[(\d{2}:\d{2}:\d{2}\.\d{3})\]\t\[([A-Z]+)\]\s*\t(.*)`) matches. `\s*` correctly absorbs the padded spaces; `(.*)` preserves the message including embedded tabs.
- Independent corroboration: the surefire console output of the test run itself shows real emitted lines `[2026-12-15] [01:00:34.198]\t[ERROR]    \tVariable [entry] is null.` — same shape the parser consumes.
- ANSI strip in the parser (via now-public `FileLogSink.ANSI_COLOR_PATTERN`, FileLogSink.java:21) correctly handles session-capture/foreign lines that bypass FileLogSink stripping. `ANSI_COLOR_PATTERN` visibility change is exactly the spec-preferred option.
- Timestamp decision (parse printed wall time as-is, do NOT re-apply TOGGLE_TIME_HOURS) is correct: `logBuilder` already subtracts the toggle before printing; re-applying would double-shift. Constant offset is harmless for gaps; hour-histogram shift is documented in code comments. Reasonable.

### 3. LogFileReader — VERIFIED

- Streams via `Files.newBufferedReader` + `readLine()` loop inside try-with-resources — no whole-file load; memory bounded by one pending `LogEntry`.
- Continuation folding: a record stays pending until the next header or EOF; non-header lines increment `continuationCount` only when a record is pending, otherwise route to `visitor.visitUnparsable(line)`. Matches spec ("continuations attach to record").
- Unparsable counting delegated to visitor (`visitUnparsable` default no-op success in the interface; `LogAuditStatistics` counts). Correct separation.
- Visitor error propagation: both `visit` and `visitUnparsable` failures abort with `ProcessingResult.error` — verified by `testReaderStopsWhenVisitorFails`.
- `recordCount` increments once per flushed entry including the EOF flush — counts visited records, not lines. Correct.
- `validateInputArgs` follows the boolean-validator convention with its own error logs; outer catch returns `EXCEPTION` result. Style-conformant.

### 4. LogAuditStatistics math — VERIFIED (edge cases traced)

- Single error: `errorEventCount=1`, `errorGapCount=0`, `min/max=-1`, `avg=-1` (guarded :87-92), `longestErrorBurst=1`. Correct.
- Adjacent errors: burst increments per consecutive ERROR/EXCEPTION, resets on any non-error — `testErrorGapsBurstAndFreeWindow` asserts burst=3, gaps 2000/3000, avg 2500. Correct.
- Empty/all-info file: gaps all -1/0, `getLongestErrorFreeGapMillis` trailing-candidate path returns full span (test asserts 5000). Correct.
- `timestampMillis=-1` (regex-valid but unparseable date, e.g. month 99): excluded from first/last/histogram/error-gap timing but still counted in totals, levels, top-messages, and burst length. Sensible.
- Top-10: count-desc then key-asc tie-break, `subList` capped at `TOP_MESSAGES_LIMIT=10`; normalization collapses `[...]` contents and digit runs to `#` per spec. Verified by test.
- `long[24]` histogram indexed by `LocalDateTime.getHour()` in system zone; `getHourlyHistogram()` returns a defensive clone; `getLevelCounts()` returns a copy. Good encapsulation.

### 5. Style conformance — conformant

- `ProcessingResult` everywhere; boolean validators log their own concrete errors then caller returns higher-level error; try/catch bodies; `for (int i…)`/`while` loops; no streams/lambdas/`var`/Optional; anonymous `Comparator` used instead of lambda — all per DP-3510 style.
- Import headers keep the `// java // mvn // core // sdk // own` section comments (empty sections preserved).
- Getters/setters one-liners with `this.`; `// VARIABLES → CONSTRUCTORS → GETTERS & SETTERS → VALIDATORS → …` ordering respected in LogFileReader/LogAuditStatistics.

## Non-blocking observations (do NOT hold the step)

1. **No dedicated suppression test.** Nothing asserts that a quiet fabric writes nothing to console/file sinks; evidence is code inspection (single emission path short-circuited) plus observed silence in the test run. A future `ProcessingResultTest` case capturing `LogOutput` would harden this. Not required by C6a acceptance.
2. **No `errorWithoutOutput` Throwable variant.** `LogLineParser`'s outer catch (:71) and `LogFileReader`'s catch use the printing `error(...)` fabric — an unexpected exception per line could print, but exceptions are rare/non-per-line in practice. Acceptable.
3. **`previousErrorTimestampMillis` updated unconditionally** (LogAuditStatistics.java:241): on out-of-order timestamps the stored "previous" can move backwards, skewing the next gap; and a `timestampMillis=-1` error does not close an open error-free run (:250 is inside the `>= 0` guard). Both require corrupt/edge input; gaps remain non-negative and counts stay correct.
4. **`// IMPL` section label** in LogAuditStatistics (:207) is not one of the canonical section names (`READ/WRITE/DELETE/OTHER/TOOLS`) — cosmetic.
5. **`getTopMessages()` returns `Map.Entry` views** into the live `topMessageCounts` map — read-only consumers (C6b command) are fine; mutation post-read would corrupt. Acceptable for internal engine use.
6. **Shared dirty tree:** `FileLogSink.java`'s diff also contains T-0002 deferred-failure work (`deferredFailureException`, `emitDeferredFailure`) — outside C6a; C6a's contribution there is only the `public` modifier on `ANSI_COLOR_PATTERN`. Commit splitting is E10's concern (already flagged in STATUS for T-0002).

## Follow-up

No re-review required for C6a itself. C6b (`LogsAuditCommand`) consumes this engine; observations 1–3 may be revisited there if the command surfaces the stats.
