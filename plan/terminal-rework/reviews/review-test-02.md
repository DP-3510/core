# Review — test-02 (Editor feature test suite), round 1

- Step: test-02 — stage: tests — review round: 1 — date: 2026-12-22
- Reviewer: independent reviewer subagent
- Verdict: **APPROVED**

## 1. Evidence inspected

Files (all test-only, inside declared touches):

- `core/src/test/java/io/github/dp3510/core/terminal/tools/TerminalInputStreamModuleTest.java`
  (229 → 1408 lines; 6 pre-existing + 27 new `@Test` methods, `EditorHarness`,
  `StubCompletionProvider`, `awaitOutputSuffix`/`awaitOutputCount`/
  `countOccurrences`/`installTerminalConfigurations`/
  `uninstallTerminalConfigurations` helpers).
- NEW `core/src/test/java/io/github/dp3510/core/terminal/tools/TerminalCompletionProviderModuleTest.java`
  (456 lines, 15 tests; reuses `EngineTestFixtures` FakeTerminal/FakeCommand/
  RecordingMetaFlag).
- NEW `core/src/test/java/io/github/dp3510/core/builders/env/modules/TerminalConfigurationsModuleBuilderTest.java`
  (206 lines, 9 tests).

Spec sources: `sections/verification-publication-docs.md` §2.3 test-02 row,
`sections/line-editor.md` §2.1–2.7 + step acceptance editor-02..05,
`STATUS.md` test-02 implementer notes.

Commands run by reviewer (own evidence, not reused):

- `cd core && mvn -o -q test -Dtest='TerminalInputStreamModuleTest,TerminalCompletionProviderModuleTest,TerminalConfigurationsModuleBuilderTest'`
  → surefire reports: **57 tests, 0 failures/errors/skipped**
  (TerminalInputStreamModuleTest 33, TerminalCompletionProviderModuleTest 15,
  TerminalConfigurationsModuleBuilderTest 9) — matches implementer claim.
- `cd core && mvn -o test` (full suite) → **BUILD SUCCESS,
  Tests run: 1904, Failures: 0, Errors: 0, Skipped: 0** — independently
  reproduces the implementer's 1904-green claim exactly.
- `grep -- '->\|::'` on all three files → zero lambdas/method-refs/streams
  (only `->` inside comments).
- `git status` — test-02's footprint is the three declared files only;
  all other modified/untracked paths belong to sibling steps of the same
  uncommitted initiative.

## 2. Coverage vs spec — verified row by row

### TAB completion (line-editor.md §2.2–2.3)

- No-provider no-op: `testTabWithoutProviderIsNoOp` (TAB dropped, `xy` submits).
- Common-prefix → ambiguous → re-TAB → clear-on-mutation → refilter →
  exact+space: `testTabCompletionCommonPrefixAmbiguousExactFlow` — one
  dense test covering `he`→`hel` extension, second TAB renders `Shows help`/
  `Says hello` rows ABOVE the input row in candidate order, third TAB
  re-renders (count==2), typing `l` clears the list with `\u001B[2A` erase
  proof across the two drawn completion rows, TAB refilters to `hello`,
  next TAB hits exact-single and submits `"hello "` (appendSpace honored).
  Provider `seenLinePrefixes` assertions prove the evolving prefix queries.
- appendSpace=false: `testTabCompletionExactSingleWithoutAppendSpace`
  (`--dry-run` submits with no trailing space).
- Empty-result clears visible list: `testTabCompletionCandidateRowsClearOnEmptyResult`.
- Throwing provider ignored: `testTabCompletionThrowingProviderIsIgnored`
  (editor catches, `ab` submits; EXCEPTION log observed in mvn output is
  the expected emission, not a failure).
- Progress-block ordering: `testTabCompletionRowsComposeWithProgressBlock`
  asserts contiguous `progress-row-2\nalpha\nbeta\n> ` (metrics→progress→
  completion→input within one batch) and `\u001B[4A` erase across
  progress(2)+completion(2)+input geometry on submit.
- MAX_ROWS: `testTabCompletionMaxRowsDefaultCapAndOverflowRow` (absent
  module → default 8: `cand-08` present, `cand-09`/`cand-12` absent,
  `… +4 more` overflow row) and `testTabCompletionMaxRowsHonorsConfiguredCap`
  (configured 3 → `… +9 more`).

Provider-side (TerminalCompletionProviderModuleTest, 15 tests): null
terminal→NONE, null/empty prefix→COMMAND_NAME full sorted list, prefix +
case-insensitive + single-`$`-sigil matching, no-match→COMMAND_NAME empty,
cursorOffset truncation, docs→displayText + appendSpace flags incl.
docs-less command, ARGUMENT context (`--name`,`-n`,`--value` then meta
`-y`,`--help`,`--change-args` in declared order; value-taking flags
appendSpace, `-y` doesn't; arg description→displayText), arg-value tokens
never completed (A-editor-2), unresolvable command→NONE, CHAIN_COMMAND
after `&&`/`&&*`/repeated operators, unresolvable chain command→NONE,
meta-flag tail swallow (`--change-args foo ` stays COMMAND_NAME),
configured cap 3 truncation in sorted order, absent-module default 64
(70 commands → 64), throwing `fetchCommandNames`→NONE, result DTO
immutability + null tolerance. Every §2.3 provider row covered.

### Continuation (line-editor.md §2.4)

- Deferred submit + fragment echo + logical line: `testContinuationDefersSubmitAndSubmitsLogicalLine`
  (`foo\`⏎ echoes `> foo\`+LF, NOTHING submitted — asserted via collector
  after awaiting the echo, which proves the Enter was fully processed —
  then `bar`⏎ submits exactly `"foobar"`; final fragment echoes `> bar`).
- `a \`+`b`→`a b`: `testContinuationPreservesSpaceBeforeBackslash`.
- `&&` space-pad ruling: `testContinuationAndOperatorGetsSpacePad`
  (`cmd1 &&\`⏎`cmd2` → `"cmd1 && cmd2"`).
- Non-operator `x&&` NOT padded: `testContinuationNonOperatorTrailingTokenIsNotPadded`
  (`"x&&y"`).
- Literal `\` cases: `testLiteralBackslashVariantsSubmitLiterally`
  (`x\ ` trailing space and mid-line `a\b` submit as typed).
- Logical-once history: `testContinuationHistoryStoresLogicalLineOnce`
  (fragments never entries; resubmit of recalled logical line is a
  consecutive dup → suppressed, proven by recall depth reaching `first`).

### History (line-editor.md §2.5)

- As-typed bare/`$`/chain recall: `testHistoryStoresAllLineKindsAsTyped`
  — the interleaved recall sequence was hand-traced and is correct
  (each resubmit becomes newest entry; successive 3×↑ walks land on
  `gc`, `$ gc`, `env-var FOO && env` in order).
- Consecutive dedup under cap: `testHistoryConsecutiveDuplicatesSuppressedUnderCap`
  (cap=3, `one two three three` → 3 recalls land on `one`; without dedup
  `one` would be evicted → recall would land on `two`). Correctly
  discriminating engineered variant.
- Non-consecutive dups: `testHistoryNonConsecutiveDuplicatesAreStored`
  (see non-blocking observation O1 — partially weak variant coverage).
- Env cap eviction: `testHistoryEnvCapEvictsOldestEntries` (cap=2 →
  recalls clamp at `two`).
- Absent-module default 100: `testHistoryAbsentModuleDefaultsTo100Entries`
  (105 submits, 105 recalls clamp at `l006`).
- Supplier suppression: `testHistoryInteractiveSupplierSuppression`
  (answer still submitted to pendingLine but not stored; flag flips
  gated on `awaitSubmittedCount` → deterministic, no race).
- Throwing supplier fails-SUPPRESS: `testHistoryThrowingSupplierFailsSuppress`.
- Approval flag suppression: `testHistoryApprovalFlagSuppression`
  (`setHistorySuppressed` true→`y` not stored, false→`cmd` stored).

### Escape robustness (line-editor.md §2.7)

- Split `ESC`/`[`/`A` across 3 chunked writes → history-up recall:
  `testSplitEscapeSequenceAcrossChunkedDelivery` (40 ms spacing < 100 ms
  default grace).
- Lone-ESC pushback: `testLoneEscapePushesBackFollowingByte` (`x` submitted
  clean, no literal garbage).
- Bounded timeout: `testLoneEscapeTimesOutWithoutHanging` (lone ESC +
  300 ms silence → editor continues, `y` submits) and
  `testIncompleteEscapeSequenceDegradesToNoOp` (`ESC [` + silence).
- UTF-8 split multibyte: `testUtf8MultibyteSplitAcrossChunkedDelivery`
  (`€` = E2 82 AC one byte per chunk, `\n` pushed back and submits `"€"`).

### Config builder (test-02 scope: parse/validate/defaults)

`TerminalConfigurationsModuleBuilderTest` (9 tests): absent env → all 9
spec defaults (100/8/64/100/16/64/3/300000/64, ARE_SET=true), explicit
override of all 9, partial env keeps remaining defaults, boundary `1`
accepted for every knob, `0`/negative/unparsable rejected per knob,
one-bad-knob all-or-nothing failure, `buildDefaultPreset` defaults.
`$ rb-modules` reload path correctly stays in test-03 per ruling C2.

## 3. EditorHarness quality

- Chunked delivery via `PipedInputStream`/`PipedOutputStream`; the test
  thread writes arbitrary byte chunks (`type`, `typeBytes`) — genuinely
  exercises the bounded-wait path, not a mocked stream.
- Real `ConsoleControllerModule` + `TerminalInputStreamModule`; collector
  thread drains `inputStream.read()` byte-wise into `submittedLines`
  (daemon, `join(3000)` on close, pipes closed in `close()`).
- Determinism: all positive assertions go through `awaitOutput*`/
  `awaitSubmittedCount` polling (10 ms slices, 3–20 s budgets) — no
  fixed sleeps for positive conditions. `pauseMillis` is used only for
  (a) chunk spacing inside the 100 ms escape grace (necessary to
  exercise split delivery) and (b) one 250 ms negative assertion in the
  continuation test — safe because the awaited `> foo\`+LF echo proves
  the Enter was fully processed before the emptiness check.
- ModuleManager hygiene: `@BeforeEach` snapshots
  `TerminalConfigurationsModule`, `@AfterEach` restores via
  remove/replace; `installTerminalConfigurations`/`uninstall…` handle
  the null-previous case; `releaseLeakedFooterLease` @AfterEach retained
  from the pre-existing harness. No cross-test leakage observed —
  full suite green including parallel steps' tests.

## 4. Judgment calls adjudicated

- (a) Recall-via-collector assertions: **ACCEPTABLE** — asserting on the
  collector's submitted lines is deterministic and tests the real
  Scanner-seam contract (one logical line per submit); scraping redraw
  suffixes for recall content would be brittle.
- (b) Dedup/cap engineered variants: consecutive-dedup-under-cap=3 is
  correctly discriminating (buggy no-dedup evicts `one` → different
  recall result). The non-consecutive variant is weaker — see O1.
  Env-cap and default-100 variants are correctly discriminating.
- (c) Behavioral bounded-hold assertion (lone ESC + late key completes,
  no hang): **ACCEPTABLE** — direct monitor-hold timing would be flaky;
  the observable contract (bounded degradation, editor keeps reading)
  is what the spec's acceptance requires. editor-05's own review already
  verified the bounded-wait implementation (10 ms slices, nanoTime
  deadline, knob-bounded hold).
- (d) 105-submit default-cap test ~1 s: acceptable; suite total for the
  class is ~2 s.

## 5. Findings

### Blocking

None.

### Non-blocking observations

- **O1 — `testHistoryNonConsecutiveDuplicatesAreStored` partially weak
  variant coverage** (`TerminalInputStreamModuleTest.java:1107-1126`).
  After `apple,banana,apple`, three `ESC[A` recalls land on the oldest
  entry `apple` in BOTH the correct impl ([apple,banana,apple] → idx0)
  and a suppress-nonconsecutive-dup buggy impl ([apple,banana] → idx0
  clamp). The test only catches a move-to-end dedup variant (history
  [banana,apple] → recall yields `banana`). A single `ESC[A` recall
  (newest entry) or two recalls would distinguish the suppress variant
  (correct → `apple`/`banana`; buggy → `banana`/`apple`). The spec row
  is still covered by an authored passing test and the real impl is
  already review-approved; recommend strengthening opportunistically,
  not a gate.
- **O2 — lone-ESC pushback path not isolated**
  (`testLoneEscapePushesBackFollowingByte`): if the 30 ms spacing ever
  exceeds the 100 ms grace under extreme scheduling stall, the ESC
  times out instead of pushing back — but the assertion (`"x"`
  submitted) passes identically, so the test is robust yet cannot
  distinguish the two paths. The UTF-8 test does prove pushback for
  continuation bytes, and `testSplitEscapeSequenceAcrossChunkedDelivery`
  proves in-grace assembly; combined coverage is adequate.
- **O3 — chunk-spacing pauses (30–40 ms) assume <100 ms grace**: a
  >60 ms scheduling stall on loaded CI could flake the split-escape and
  UTF-8 tests. Low probability; noted for the record.
- **O4 — style nit**: `java.util.function.BooleanSupplier` used
  fully-qualified at `:1190`/`:1240` instead of an import; harmless.
- **O5 — `awaitOutputSuffix` races in principle**: suffix checks the
  whole captured stream's tail; an interleaved unrelated write could
  transiently break the suffix, but all writes in these tests are
  editor-driven and awaited sequentially — 1904-test suite green.

## 6. Re-review

Not required — no blocking findings. O1 may be picked up by any future
touch of this file; it does not gate test-05.
