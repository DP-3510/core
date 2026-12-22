# release-2.0.0 — close L0, first stable release

User directives 2026-12-22: fix ALL core-audit findings (accent: RAM leaks,
concurrency, security); BC breaks approved — `LxCommandInt.fetchInteractiveInput()`
default true→false AND env-var namespace prefixing; NEW terminal layout spec:
input line at bottom (line 0), progress bars above it, performance metrics top.
Then: gates green → stable version bump (non-SNAPSHOT) → release (explicit
request at publication stage).

Source findings: plan/core-audit/FINDINGS.md + reviews/audit-*.md (file:line).

## Waves

- W0 research: terminal render-region architecture → hierarchy design (R1).
- W1 parallel implementers (disjoint file sets):
  - A TERMINAL: session-capture secret masking (SEC-A1/A2/A3, B2/B3 approval
    edges), conc lows on terminal path (L1/L2/L3/L6/L8), S1 command-thread cap,
    B3 terminal lock fixes (M1/M2), pendingContinuation bound, S4 default flip
    + built-in command interactive-input audit.
  - B CORE-RUNTIME (non-terminal): progress display FINALIZED bound + DISPLAY_LOCK
    refactor (H1/H2), batch distributor bound (H3), metric-name bound (H4),
    registry tombstone eviction (M4), cancellation-token bound/unregister (M6),
    log output queue bound + OUTPUT_LOCK blocking-put policy (L4/M3),
    SHARED_STATES note (M7).
  - C CONFIG/API: B5 not-set guard, B6 env knobs→config modules + 4 missing
    stats commands + all-stats wiring + reload docs, S5 env-var CORE_ prefix
    rename (full inventory first), S6 typed accessor + consumer docs,
    API-L1 registry collision surface, L2 getExecutionWorkerPool removal,
    API-M4 compat note, B4 japicmp baseline/release hardening.
- W2: terminal output hierarchy implementation (after R1 design + user-visible
  review of approach if needed).
- W3: jcstress additions for audited surfaces (subset: controller await,
  input stream, progress display, metrics eviction, file sink close).
- W4: docs sweep — known-issues corrections (S2), migration BC entries,
  platform/usage pages, consumer-compat note.
- W5: gates — mvn clean verify, -Pconcurrency-tests, check-docs.sh.
- W6: release — version bump, tag, push (EXPLICIT user request required).

Invariant: max 4 parallel agents; every step independently reviewed.
