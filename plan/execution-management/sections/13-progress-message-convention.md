# Section 13 — Progress bars vs `LogStatus.MESSAGE` reporting convention

Scope owner: planner for observability/logging sections (10–14). Implements confirmed requirement
13: PREFER (nested) progress bars over `LogStatus.MESSAGE` for progress-style reporting;
MESSAGE stays valid for genuine milestones; core is refactored accordingly and the convention
is documented.

## 1. Requirement (confirmed, STATUS item 13)

"PREFER nested progress bars over `LogStatus.MESSAGE` for progress-style reporting — MESSAGE is
NOT banned; genuine milestones/messages stay MESSAGE, but anything that is progress (steps
advancing, items processed, stages completing) should render as (nested) progress bars instead
of spammed MESSAGE lines. Refactor core for this reason; document the convention in core docs."

## 2. The convention (to be documented)

Decision table — every reporting call site classifies as exactly one:

| Situation | Channel | Example |
|---|---|---|
| Milestone / lifecycle transition (started, stopped, completed, enabled, installed, banner) | `LogStatus.MESSAGE` | `"<=== L0 CORE STARTED ===>"`, `"File logging was started in directory [...]"` |
| Progress that ADVANCES (per step, per item, per file, per retry-with-count) | nested progress bar via `LxTerminalProgressControllerInt` | per-task bars, per-file audit scan, per-day download |
| Expected-but-notable anomaly (not found, retrying, degraded mode) | `LogStatus.WARNING` | `"Retrying the HTTP request; attempts left [N]."` |
| Routine detail | `LogStatus.INFO` | module built, value parsed |
| Failure | `LogStatus.ERROR` / `EXCEPTION` / `SECURITY` | unchanged |

Rules:

1. **Never emit one MESSAGE line per loop iteration.** If a loop reports progress, it MUST own a
   progress session (`startProgress`/`startStepProgress`, explicit parent where a parent exists).
2. A progress session MUST be finalized exactly once (`complete()`/`completeInterrupted()`/
   `completeFailed()`); leaked RUNNING sessions corrupt `fetchActiveStates()` and the footer.
3. MESSAGE remains the channel for ONE-TIME semantic events even inside progressed work
   (e.g. `"<=== L2 X STARTED ===>"` banners, layer-completion lines) — banners are milestones,
   not progress.
4. High-frequency/bulk paths use `ProcessingResult.successWithoutOutput`/`errorWithoutOutput`
   and NEVER MESSAGE (strict-output-commands convention).
5. When both a bar and a file record are wanted, the bar is terminal-facing and the file record
   goes through the normal `ProcessingResult`→sink path or the task-log API (Section 11) — they
   are independent channels.

## 3. Core `LogStatus.MESSAGE` audit — all 25 call sites

Grep evidence: `grep -rn "LogStatus.MESSAGE" core/src/main/java` → 25 hits in 13 files.
Classification (C = convert, K = keep):

| File:line | Message | Class | Rationale |
|---|---|---|---|
| `tools/adapters/VaultServerAdapter.java:86` | "Secrets were fetched successfully." | K | one-time milestone per fetch call |
| `tools/debugging/FileLoggingController.java:128` | "File logging was started in directory [...]" | K | lifecycle milestone |
| `tools/debugging/FileLoggingController.java:145` | "File logging was stopped successfully." | K | lifecycle milestone |
| `tools/debugging/TerminalSessionCaptureController.java:241` | "Terminal session capture was started in file [...]" | K | lifecycle milestone |
| `tools/debugging/TerminalSessionCaptureController.java:317` | "Terminal session capture was stopped." | K | lifecycle milestone |
| `tools/progress/TerminalProgress.java:493` | final comment message | K | bar finalization report (already bar-backed) |
| `tools/progress/TerminalProgress.java:495` | final bar message | K | bar finalization report |
| `tools/other/HttpRequestSender.java:172` | "Retrying the HTTP request; attempts left [N]." | **C** | progress-style counter inside retry loop → convert (see §4) |
| `tools/performance/PerformanceMonitor.java:116` | "performance monitor was started; refresh interval..." | K | lifecycle milestone |
| `tools/performance/PerformanceMonitor.java:130` | "performance monitor was stopped." | K | lifecycle milestone |
| `tools/performance/PerformanceMonitor.java:244` | "performance monitor was stopped because ..." | K | lifecycle milestone |
| `terminal/.../status/LogsAuditCommand.java:113` | "Log audit finished for run directory [...]" | K | command-completion milestone |
| `terminal/.../status/PerfStatsCommand.java:41` | "Performance monitor was enabled." | K | state-change milestone |
| `terminal/.../status/PerfStatsCommand.java:51` | "Performance monitor was disabled." | K | state-change milestone |
| `terminal/.../main/GcCommand.java:46` | "Garbage collection invoked, freed heap [...]" | K | command result milestone |
| `terminal/tools/ConsoleController.java:198` | "console stream controller was installed..." | K | lifecycle milestone |
| `terminal/tools/ConsoleController.java:868` | "console was switched to raw mode." | K | state-change milestone |
| `terminal/TerminalCommandController.java:168` | "Interrupt was requested for the terminal command [...]" | K | user-action milestone |
| `loaders/remote/secrets/NetworkSecretsLoader.java:142` | "Remote network secrets were loaded successfully." | K | load-completion milestone |
| `main/CoreStarter.java:96` | "<=== L0 CORE STARTED ===>" | K | canonical banner (bootstrap-log-unification) |
| `main/CoreStarter.java:105` | "Core basic bootstrap completed. Full bootstrap is disabled." | K | bootstrap milestone |
| `main/CoreStarter.java:182` | "<=== L0 CORE LAYER LOGS ENDS HERE ===>" | K | canonical banner |
| `main/CoreStarter.java:183` | "Core bootstrap completed successfully." | K | bootstrap milestone |
| `main/ModuleManager.java:483` | "The TERMINAL module was set." | K | module-registration milestone |
| `main/ModuleManager.java:498` | "The TERMINAL module was initialized. Wait until it is enabled." | K | init milestone |

**Result: 24 KEEP, 1 CONVERT.** Core today has no MESSAGE-in-loop violations; the refactor is
therefore small — one conversion + the documented convention + guardrails for NEW code
(execution framework, perf-module, network adapter).

## 4. The one conversion — `HttpRequestSender` retry message

`tools/other/HttpRequestSender.java:172` emits MESSAGE per retry attempt
("Retrying the HTTP request; attempts left [N]."). Options:

- **Chosen: downgrade to `LogStatus.WARNING`** (not a progress bar). Rationale: HTTP retries are
  exceptional, bounded (max attempts configured), and short-lived; a transient progress bar per
  request would flicker the footer for milliseconds-scale operations and nest unpredictably
  under whatever session happens to be innermost. WARNING matches the convention table row
  "expected-but-notable anomaly" and preserves the information. NOTE: the network-adapter
  initiative (NET-01) relocates this file to `tools/network/` — CNV-02 is ordered AFTER NET-01
  and edits the file at its post-move location (single `LogStatus` argument change). If the
  moved adapter later introduces a request-level progress session, the WARNING stays correct
  for retries regardless.
- Rejected: progress bar per request (overhead/noise for sub-second ops), silent INFO (loses
  anomaly visibility), keep MESSAGE (violates the new convention — it IS progress-style).

## 5. Documentation deliverables

1. **Convention doc** — new page `docs/<version>/usage/progress-and-messages.md` (or a section
   inside `docs/<version>/usage/logging-and-diagnostics.md` — implementer picks the better fit;
   proposal: dedicated page cross-linked from `components/TerminalProgress.md` and
   `usage/logging-and-diagnostics.md`). Contents: the §2 decision table, the 5 rules, a
   GOOD/BAD code example pair (loop with MESSAGE vs loop with `startStepProgress`), pointer to
   `successWithoutOutput` for bulk paths.
2. **`components/TerminalProgress.md` update** — add "When to use progress vs MESSAGE" section
   referencing the convention page.
3. **`components/ProcessingResult.md` update** — LogStatus guidance table gains the
   progress-vs-milestone rule.

## 6. Steps

### Step CNV-01 — MESSAGE-vs-progress convention documentation
- id: CNV-01
- stage: docs
- title: Write the reporting convention page and cross-link it
- goal: Convention documented with decision table, rules, and examples in `docs/<version>/`.
- depends_on: [DOC-01]  (docs planner's `docs/2.0.0/` skeleton + surviving-docs port must exist first — avoids colliding with REN-07's git-mv onto the same tree)
- touches: `docs/<version>/usage/progress-and-messages.md` (new) or section in `usage/logging-and-diagnostics.md`, `docs/<version>/components/TerminalProgress.md`, `docs/<version>/components/ProcessingResult.md`
- inputs: Section 13 §2, §5
- outputs: doc page(s) with GOOD/BAD examples
- acceptance: doc contains the full decision table + 5 rules + at least one annotated code example each way; links resolve
- size: one docs concern

### Step CNV-02 — Core MESSAGE audit refactor (24 keep + 1 convert)
- id: CNV-02
- stage: implementation
- title: Apply MESSAGE audit outcome: convert HttpRequestSender retry to WARNING, verify keeps
- goal: All 25 sites conform to the convention; only `HttpRequestSender.java:172` changes.
- depends_on: [CNV-01, NET-01]  (NET-01 moves `HttpRequestSender` to `tools/network/` FIRST — this step edits the file at its post-move location; if NET-01 lands second, the move carries this one-line change — orchestrator must not run them concurrently)
- touches: `tools/network/HttpRequestSenderModule.java` (post-rename/post-move name; ONE LogStatus arg change at the retry site — current location `tools/other/HttpRequestSender.java:172`), `tools/network/*Test.java` (if it asserts the status — check and update)
- inputs: Section 13 §3-§4 audit table
- outputs: single-line behavior change + test updates if needed
- acceptance:
  - `grep -rn "LogStatus.MESSAGE" core/src/main/java` still shows 24 hits, all classified KEEP in §3
  - Retry path emits WARNING; existing sender tests green
  - `mvn -B -ntp -f core/pom.xml clean verify` green
- size: trivial (one concern)

## 7. Open questions

- OQ-13.1 — Doc placement: dedicated `usage/progress-and-messages.md` (chosen) vs folding into
  `logging-and-diagnostics.md`. Confirm at review.
- OQ-13.2 — Should the convention ALSO apply a lint/test guard (e.g. a test scanning for
  MESSAGE inside loop constructs)? Rejected for v1 — static detection is unreliable; convention
  is documented + enforced by review. Revisit if violations appear.
- OQ-13.3 — Consumer repos (SDK/MDC/FE/etc.) have their own MESSAGE call sites outside this
  repo's scope; the convention doc is written to be consumable by them, but their refactors are
  out of scope for this initiative (core repo only + SDK repo per STATUS scope).
- OQ-13.4 — RESOLVED by critic round 1: CNV-02 `depends_on: [CNV-01, NET-01]` — the MESSAGE→WARNING
  edit lands on the post-move `tools/network/` file. No rebase ambiguity remains; do not run
  CNV-02 concurrently with NET-01.
