# Review — CNV-01 (round 1)

- Step: CNV-01 — progress-vs-`MESSAGE` convention documentation
- Stage: docs
- Review round: 1
- Date: 2026-12-15
- Reviewer: reviewer-subagent

## Verdict: APPROVED

## Evidence inspected

- `docs/2.0.0/usage/progress-and-messages.md` (NEW, 109 lines) — read in full.
- `plan/execution-management/sections/13-progress-message-convention.md` — §2 convention spec, §5 doc deliverables, CNV-01 block.
- `plan/execution-management/STATUS.md` — CNV-01 row + CNV-02 row.
- Cross-link targets: `docs/2.0.0/README.md` (doc map), `docs/2.0.0/usage/logging-and-diagnostics.md`, `docs/2.0.0/usage/README.md`, `docs/2.0.0/components/TerminalProgress.md`, `docs/2.0.0/components/ProcessingResult.md`.
- Live API verification against `core/src/main/java`:
  - `interfaces/LxProgressControllerInt.java` — `startProgress`/`startStepProgress` overloads (with/without explicit `LxProgressSessionInt` parent) exist.
  - `interfaces/LxProgressSessionInt.java` — `advanceStep()`, `complete()`, `completeInterrupted()`, `completeFailed()` all present.
  - `interfaces/LxProgressTaskInt.java` — `ProcessingResult<Boolean> processing(LxProgressSessionInt)` matches the doc's anonymous-class example exactly.
  - `tools/progress/TerminalProgressRunnerModule.java` — ctor takes `LxProgressControllerInt`; `processing(String, long, String, LxProgressTaskInt) -> ProcessingResult<Boolean>` overload exists (line 72); internally calls `startStepProgress` (line 82) and finalizes in `finally` — the doc's "runner owns session" claim is accurate.
  - `terminal/tools/TerminalProgressCommandAdapter.java` — exists, `implements LxInterruptibleCommandInt` → "interrupt-aware for `$` commands" claim accurate.
  - `core/ModuleManager.java:460` — `getTerminalProgressController()` returns `LxProgressControllerInt`.
  - `tools/debugging/ProcessingResult.java:144,201,208` — `successWithoutOutput`/`errorWithoutOutput` exist.
- Anchor check: `TerminalProgress.md` has `## Nested sessions` (→ `#nested-sessions`) and `## Recommended usage patterns` (→ `#recommended-usage-patterns`) — both anchors used by the new page resolve.
- Drift verification: `grep -rn "LogStatus.MESSAGE" core/src/main/java` → **41 hits / 23 files** (was 25 hits / 13 files at audit time). New hits concentrated in `execution/` and `modules/perf/` — the implementer's "41 MESSAGE sites" claim is accurate; the re-audit flag for CNV-02 is legitimate. The retry MESSAGE now lives at `tools/network/NetworkRequestSenderModule.java:421` (NET-01/NET-03 landed; `HttpRequestSender` is gone).
- `git status`: no commits (HEAD `295d4cd`); new page is untracked `??`; cross-link edits sit inside files already modified by earlier initiative steps — consistent with the initiative's no-commit workflow.

## Spec conformance (sections/13 §2, §5, CNV-01 block)

- Decision table: all 5 rows present, matching §2 (milestone→MESSAGE, advancing progress→nested bar, anomaly→WARNING, routine→INFO, failure→ERROR/EXCEPTION/SECURITY). Channel column correctly uses the **current** name `LxProgressControllerInt` where the spec's older draft said `LxTerminalProgressControllerInt` — correct choice, verified against live code.
- Five rules: all present and faithful to §2 rules 1–5; rule 2 correctly adds the owner-preference guidance (`TerminalProgressRunnerModule` / `TerminalProgressCommandAdapter`) backed by real classes; rule 4 points at the quiet factories as §5.1 required.
- GOOD/BAD pair: present; GOOD example compiles conceptually against the real API (verified signatures); BAD example illustrates MESSAGE-per-iteration.
- Nested-bars semantics section: accurate — implicit innermost-parent attach vs explicit `LxProgressSessionInt` parent matches `LxProgressControllerInt` overloads; per-session finalization "never cascades" consistent with runner's `finally` finalize.
- Scope note: consumer-layer consumability + CNV-02 re-audit flag — verified necessary (see drift evidence above).
- Cross-links: `usage/progress-and-messages.md` → `../components/TerminalProgress.md`, `../components/ProcessingResult.md` (×2), `#nested-sessions`, `#recommended-usage-patterns` — all resolve. Inbound: `docs/2.0.0/README.md` Conventions row, `usage/logging-and-diagnostics.md:7`, `components/TerminalProgress.md:245-251` ("When to use progress vs `MESSAGE`" section), `components/ProcessingResult.md:54` (MESSAGE row rule + link) — all present and correct.

## Findings

No blocking findings. All acceptance criteria met: full decision table + 5 rules + annotated example each way + links resolve.

## Non-blocking observations

1. `docs/2.0.0/usage/README.md` guide table lists every usage guide but omits the new "Progress and messages" page — the page is reachable via the root doc-map Conventions row and three component/usage pointers, but a row in the usage index would complete discoverability. Candidate for DOC-08/DOC-10 index sweep or a CNV-02-adjacent touch-up.
2. The BAD example is illustrative pseudo-code: `return;` inside the `for` loop makes it technically malformed even as an anti-pattern sketch. Acceptable as-is; tightening to a `continue`/collect-then-log shape would read cleaner.
3. Rule 5 names "the task-log API" without a link; `components/TaskLogging.md` / `logging/per-task-logs.md` exist and could be linked.
4. Sibling-doc staleness confirmed as other steps' debt, not CNV-01's: `TerminalProgress.md` still uses pre-rename `LxTerminalProgress*`/`LxTerminalProgressTaskInt`/`TerminalProgressRunner` names in its examples (lines 76–297) — owned by the in-flight components-docs steps (DOC-03/FND-10 scope). CNV-01's own additions to that file use current names.
5. Heads-up for CNV-02 (not this step): its STATUS row says the edit lands on post-move `tools/network/HttpRequestSenderModule.java`, but the actual landed class is `NetworkRequestSenderModule.java` (retry MESSAGE at line 421, reworded by NET-03). CNV-02 must also re-audit all 41 current sites, not just flip the one known site — the page's scope note already says this.

## Follow-up

No further review pass required for CNV-01. Unblocks CNV-02 (still gated on its own `depends_on`); DOC-03 may now link to the page.
