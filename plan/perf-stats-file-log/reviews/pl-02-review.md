# REVIEW — pl-02

## Round 1 — CHANGES REQUESTED
- [Major] file-sink throw chained through ProcessingResult.error → same
  sink → escaped scheduled Runnable → scheduleAtFixedRate silently killed
  all future ticks. Required fix at source in LogOutput.print.
- [Minor] in-flight tick during stop() could emit a post-stop stats line.
- [Minor/accepted] stamp-then-write consumes interval on failure
  (intentional anti-spam).

## Round 2 — VERDICT: APPROVED
- LogOutput.print: fileSink.print wrapped in try/catch inside OUTPUT_LOCK,
  single System.err fallback line (FileLogSink.reportFailure precedent),
  no ProcessingResult recursion; console path untouched.
- writeStatsFileEntry: `active` re-checked before stamp+write.
- Regression test testMonitorKeepsTickingWhenFileSinkThrows verifies
  continued ticking (awaitOutputCount > first tick) + isActive() with a
  sink throwing on EVERY call; deterministic, state restored in AfterEach.
- Minor note (accepted): LogOutput catch emits one stderr line per
  failure — a persistently failing sink spams stderr once per tick; a
  once-only flag (reportFailure-style) is a possible future improvement.
- Style conformant. Build: 334 tests green.
