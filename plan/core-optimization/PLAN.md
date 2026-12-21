# core-optimization

- created: 2026-12-13
- last-updated: 2026-12-13
- STATUS: APPROVED (user: implement audit findings on dev, review, push,
  merge main, update docs, sync docker-images directly on main, keep
  versions; then repeat pipeline for infra-plane-integration-sdk)

## 1. Goal

Implement the `core-audit` recommendations (plan/core-audit/AUDIT.md).
Grouped by file domain so no two steps edit the same files (Maven runs
are sequential — shared target/).

## 2. Steps

- op-01 `FileLogSink` batch: cached ANSI Pattern; relaxed flush policy;
  MIXED-mode per-filename try/catch (AUDIT H4, M5).
- op-02 Footer/sink I/O batch: single-StringBuilder repaint (one print+
  flush), `captureDirectWrite` fast-path when capture inactive, shutdown
  hook removed in restoreConsole (H3, M3). PTY spot-check required.
- op-03 Correctness misc: stop PerformanceMonitor in ShutdownController;
  HttpRequestSender null guards (M1, M2).
- op-04 `Terminal.stop()` unblock: wake the blocking INPUT_STREAM.read()
  so stop()/stopAndWait actually work (H1). Sequential after op-02 —
  shares TerminalInputStream.
- op-05 Stale footer/metrics lease reclaim (H2): ConsoleController +
  TerminalProgressController.
- op-06 Dedup: shared ANSI text helper (colors/padRight/visibleLength/
  repeatChars) across both line builders + TerminalProgress +
  TransientProgressFooterController; collapse 3 HTTP-client builders
  into one parameterized path (M6, M7).
- op-07 Docs: CHANGELOG + affected component docs.
- Publish: split commits on dev → push → merge+push main.
- docker-images: check env currency → commit directly on main + push.
- Deferred (flagged, not implemented): ModuleManager registry migration
  (H5 — architectural, needs user decision), status-command test wave
  (M8 — separate initiative), ModuleManager getter de-logging (changes
  established logging semantics — needs user decision).

## 3. Verification

`mvn -B -ntp -f core/pom.xml clean verify` per step; PTY harness spot-check
after op-02.
