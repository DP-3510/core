# R1 — Terminal output hierarchy research (2026-12-22)

Full report delivered by research agent; key conclusions persisted here.

## Current state
Enhanced-mode footer region already renders, top→bottom:
metrics row → progress rows (≤8 + collapse) → TAB-completion rows → input row.
Single composition point: TerminalInputStreamModule.appendRedrawSequenceUnsafe
(:968-989). Documented invariant "metrics → progress → completion → input"
(plan/terminal-rework/sections/line-editor.md §2.3; docs/2.0.0/usage/terminal.md).

## Gap vs spec "line 0 = input, bars on top, metrics upper"
- Ordering ALREADY satisfied structurally; not codified as tested invariant.
- "Line 0" pinned-to-physical-bottom would need DECSTBM scroll-region rework —
  major change, interpretation fork.
- Metrics is single-row only; "all bars" capped at 8 (+N more collapse);
  no SIGWINCH/resize re-probe; pre-terminal/non-TTY have no hierarchy (by design).

## Orchestrator ruling
Spec describes CURRENT ordering — implement as codify+verify wave:
byte-level ordering test, docs region diagram, optional resize re-probe.
Pinned-bottom scroll-region interpretation deferred (would need explicit user
request — it is a major rework, recorded here for veto).

## Design details for implementer
- Files: terminal/tools/TerminalInputStreamModule.java (composition :911-1046),
  tools/.../ConsoleControllerModule.java (leases/render), tools/progress/*,
  tools/performance/PerformanceMonitorModule+PerformanceLineBuilderModule.
- Test strategy: byte-level emission-order test via package-private
  ConsoleControllerModule ctor + captured ORIGINAL_OUT; lease independence;
  multi-row input wrap erase math; commit/deactivate paths.
