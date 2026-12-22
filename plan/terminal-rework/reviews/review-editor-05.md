# Review — editor-05 (escape-sequence robustness: bounded poll + pushback)

- Step: editor-05, stage: implementation, review round 1
- Date: 2026-12-22
- Reviewer: independent reviewer subagent
- Verdict: **APPROVED**

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalInputStreamModule.java`
  (full file read, 1444 lines; editor-05 regions :26-27 constants, :454-547
  escape/UTF-8 parsing, :549-584 `waitForInputByte`, :1370-1386
  `resolveEscapeSequenceTimeoutMs`; editor-02/03/04 surfaces re-verified
  intact at :52-119 fields, :267-299 seams, :398-441 `processKey`,
  :682-877 history/continuation, :1048-1289 completion)
- `git diff HEAD -- .../TerminalInputStreamModule.java` (983 lines; the
  cumulative editor-02..05 delta — editor-05 portion confirmed additive:
  only `available()`-gate → `waitForInputByte()` swaps, `-1` EOF guards,
  `skipSequenceTail` pushback, `waitForInputByte` +
  `resolveEscapeSequenceTimeoutMs` + 2 new constants; all prior-step code
  present and semantically unchanged)
- `core/src/main/java/io/github/dp3510/core/modules/TerminalConfigurationsModule.java`
  (:20 field decl, :33 default 100, :47/:57 ctor) — knob declared by config-01
- `core/src/main/java/io/github/dp3510/core/builders/env/modules/TerminalConfigurationsModuleBuilder.java`
  (:57 `>= 1` validation, :95 env parse default 100)
- `core/src/main/java/io/github/dp3510/core/terminal/tools/InterruptibleInputStreamModule.java`
  (:48-75 `read()` semantics — blocks only while `bufferSize < 1`; the
  `available() > 0` fast-path guarantee therefore makes the follow-up
  `read()` non-blocking in practice; single consumer, no drain race)
- Spec: `plan/terminal-rework/sections/line-editor.md` §2.7 (:355-380,
  decision revision = bounded poll), §3 knob table (:401), §4 editor-05
  step (:471-486); `research/prior-art-and-external.md` §4 risk 1;
  `STATUS.md` editor-05 agent notes (:2627-2660)
- Reviewer-produced verification: `cd core && mvn -q compile -o` →
  **EXIT 0** (reproduces implementer claim); `grep -n -e '->' -e '::'` on
  the touched file → **zero matches** (zero lambdas/method-refs/streams).
- Harness evidence (7/7 PASS incl. ~99 ms max probe latency) is
  implementer-produced (`/tmp/esc-harness`, not committed); not
  independently reproduced — assessed for plausibility below.

## Acceptance criteria check

1. **Split `ESC`+`[`+`A` across pump deliveries triggers history-up** —
   SATISFIED by construction: both follow-up bytes go through
   `waitForInputByte()` (`:466`, `:478`), which polls `available()` in
   `min(10 ms, remaining)` slices to a `nanoTime` deadline — a sequence
   arriving in separate deliveries within the grace window now parses.
   Implementer harness t1 covers this (60 ms slices).
2. **Lone ESC + `x` inserts `x`, swallows ESC** — SATISFIED:
   non-`[` second byte → `pushedBackByte` + return (`:473-476`); `x` is
   reprocessed as a normal key at `readNewLine` top (`:321-324`).
   Harness t2/t3 cover in-grace and post-grace cases.
3. **Monitor hold bounded; no new threads/locks** — SATISFIED:
   `waitForInputByte` (`:558-584`) has fast-path `available()>0`, else a
   `nanoTime` deadline loop with `Thread.sleep(min(10ms, remaining))`,
   `remainingMillis < 1` break, `InterruptedException` → flag restore +
   `false`, `IOException` propagates to `processKey`'s catch boundary
   (`:443-449`, consistent with file convention). No new threads/locks;
   everything stays inside the existing `CONSOLE_CONTROLLER` monitor.
   Worst-case hold ≈ timeout per wait (≈100 ms default; ≈300 ms for a
   full 3-byte sequence — see adjudication b).
4. **`skipSequenceTail` improvement over old swallow-all** — VERIFIED:
   old code looped `while (INPUT_STREAM.available() > 0)` consuming every
   buffered byte until `~`/drain; new code (`:510-521`) terminates on
   `~`, `-1`, or pushes back the first byte outside `[0-9;]` — strictly
   safer, spec-verbatim per §2.7.
5. **`readMultiByteChar` continuation via bounded wait** — VERIFIED
   (`:532-544`): `-1` guard added, non-`10xxxxxx` → `pushedBackByte`
   (pre-existing semantics retained), timeout ends truncated char.
6. **`resolveEscapeSequenceTimeoutMs` lazy lookup, fallback 100** —
   VERIFIED (`:1370-1386`): identical pattern to
   `resolveHistoryMaxSize`/`resolveCompletionMaxRows`; absent module,
   `<= 0`, or exception → `DEFAULT_ESCAPE_SEQUENCE_TIMEOUT_MS = 100`;
   knob confirmed declared by config-01 in both module and builder.
7. **Regression: editor-02/03/04 surfaces untouched** — VERIFIED via
   diff + full-file read: TAB handler, continuation machinery, history
   storage/suppression all present and unchanged by the editor-05 delta
   (the cumulative diff vs HEAD shows them as earlier-step additions;
   nothing in the escape-parsing region references them).
8. **Style/conventions** — DP-3510 style conformed: UPPER_SNAKE fields,
   `Unsafe` suffix convention respected (no Unsafe methods added),
   exceptions converted at `processKey` boundary via `ProcessingResult`,
   zero lambdas confirmed by grep, comments document the §2.7 rationale
   and the R-editor-2 bounded-hold trade-off.

## Judgment-call adjudications

- **(a) `skipSequenceTail` pushback leaves `A` literal for `ESC[1;5A`
  modified arrows — ACCEPTABLE.** Spec §2.7 is verbatim: "terminated by
  `~` or a non-`[0-9;` byte pushed back". The consequence — `ESC[1;5A`
  fires `moveCursorHome()` AND inserts a literal `A` on reprocess — is a
  real UX quirk (modified arrow keys were never supported; old code
  silently swallowed the `A`). Inserting the byte is arguably *more*
  honest than silent loss, and the spec explicitly chose pushback over
  swallow. Non-blocking observation: a future step could recognize the
  `1;<mod>` parameter grammar, but that is out of scope here.
- **(b) Per-byte grace ≈3×timeout worst case — ACCEPTABLE.** Each
  `waitForInputByte()` call gets its own bounded window; a 3-byte
  sequence can hold the monitor ≈300 ms worst case (2 waits in
  `processEscapeSequence` + per-byte waits in `skipSequenceTail`/
  `readMultiByteChar`). Every individual wait is hard-bounded by the
  knob; total hold is bounded by sequence length × timeout, and real
  terminal sequences are short. Matches the §2.7 "bounded poll per
  gate" reading. A pathological infinite digit stream could extend the
  tail loop, but that exposure is identical to the old `available()`
  loop and requires a hostile input source — not a regression.
- **(c) `pushedBackByte` single-slot invariant — VERIFIED SAFE.** It is
  always `-1` on entry to `processKey` (consumed and cleared at
  `readNewLine` top, `:321-324`), and within one `processKey` at most
  one writer fires a pushback before returning/breaking
  (`processEscapeSequence` second-byte path returns immediately;
  `skipSequenceTail` pushes once then returns; `readMultiByteChar`
  pushes once then breaks). No overwrite path exists.

## Findings

- **Blocking:** none.
- **Non-blocking observations:**
  1. `ESC[1;<mod><arrow>` modified-arrow sequences now surface the final
     letter as a literal insert (adjudication a) — spec-mandated, worth a
     docs note if user-facing surprises are reported later.
  2. `waitForInputByte`'s final sub-millisecond window can exit via the
     `remainingMillis < 1` break without one last `available()` check —
     a byte arriving in the last <1 ms degrades to the documented
     no-op; negligible and consistent with timeout semantics.
  3. Harness evidence (7/7, ~99 ms probe latency) is implementer-side
     only; the ~99 ms figure is plausible — `waitForInputByte` releases
     the monitor within one ≤10 ms poll slice of the deadline expiring,
     and `mvn compile` + zero-lambda claims were independently reproduced.

## Verification evidence produced by this reviewer

- `cd core && mvn -q compile -o` → EXIT 0 (BUILD SUCCESS).
- Lambda/method-ref grep on touched file → zero matches.
- Full-file inspection of all cited regions; `git diff HEAD` scoped to
  the step's touch domain; knob cross-checked in module + builder.

## Follow-up

No further review pass required for editor-05. Recommend orchestrator
proceed to the next dependent step (docs-01 / test-05 chain per
STATUS.md dependency table).
