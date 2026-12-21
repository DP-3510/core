# Review — CORE-08 (docs + version decision)

- Step: CORE-08 — Docs & release notes (`docs/1.5.0/components/TerminalProgress.md`, `core/pom.xml` version decision)
- Stage: EXECUTE / review round 1
- Date: 2026-12-15
- Reviewer: independent reviewer subagent
- Verdict: **CHANGES_REQUESTED**

## Evidence inspected

- `docs/1.5.0/components/TerminalProgress.md` — full `git diff` vs HEAD (only file changed by this step under `docs/`; plan-tree files are untracked/ignored plan state).
- `core/src/main/java/io/github/dp3510/core/interfaces/LxTerminalProgressControllerInt.java` — all 8 signatures verified verbatim, including the two parent-aware overloads `(String, String, LxTerminalProgressInt)` and `(String, long, String, LxTerminalProgressInt)` and `fetchActiveStates()`.
- `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressController.java` — registry semantics: `SESSIONS` list in start order (root→leaf), `fetchInnermostSessionUnsafe` picks max depth (latest wins ties), explicit parent identity-checked against live registry entries else `LogStatus.WARNING` "parent progress is not a live session of this controller" (lines 347–351), `hasActiveProgress`/`fetchActiveState`/`fetchActiveStates` over purged registry, shared lazily-created `TerminalProgressDisplayController` (lines 396–403).
- `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressDisplayController.java` — `MAX_VISIBLE_PROGRESS_ROWS = 8` (line 28), collapse summary built as `"… +" + hiddenRowCount + " more"` (lines 30–31, 414), caption owner = session that most recently called `renderSessionCaption` (line 300), suppressed ancestor captions never re-emitted (comment lines 297–299; `SessionFrame.captionLine` stored but never re-pushed by `rebuildAndPushBlock`), last-session finalize commits real footer and drops backend (lines 248–258).
- `core/src/test/java/io/github/dp3510/core/tools/progress/TerminalProgressDisplayControllerTest.java` — `testVisibleRowCapCollapsesAncestorsIntoSummaryRow` (lines 143–161) pins the exact collapse layout.
- `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgress.java` — caption rendered once per session via `renderCaptionOnce`/`captionHandled` latch (lines 52–54, 939–983); blank description → null caption line.
- `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalInputStream.java` — `appendProgressRowsUnsafe` renders `block.getLines()` in order, index 0 first/topmost (lines 685–695).
- Version decision: `git log --oneline -10 -- core/pom.xml` shows version advances are dedicated single-file commits (`4e251a3` "Advanced core to 1.5.1 beta snapshot.", `6670665` "Updated beta snapshot version." — each `core/pom.xml | 2 +-` only). `core/pom.xml` still `1.5.1-beta-01-SNAPSHOT`; `core/src/main/resources/core-version.properties` is `core.version=${project.version}` under `<filtering>true</filtering>` (pom line 94); `MainConfigurations.CORE_VERSION = CoreVersion.get()` (`configs/MainConfigurations.java:9`). CHANGELOG accumulates under `## [1.5.1] - Unreleased`. No pom change needed — rationale verified.
- Scope check: `git status` shows this step touched only `docs/1.5.0/components/TerminalProgress.md` plus plan-tree files; all other modified/untracked sources belong to CORE-01..07 (uncommitted initiative work), not this step.

## Findings

### Blocking

1. **Doc misstates which sessions collapse and where the summary row sits** — `docs/1.5.0/components/TerminalProgress.md`, "Nested sessions" → "Row cap" bullet:

   > "Deeper ancestors collapse into a trailing `… +N more` summary row"

   Implemented behavior (`TerminalProgressDisplayController.buildFooterBlock`, lines 385–402; pinned by `testVisibleRowCapCollapsesAncestorsIntoSummaryRow`): with >8 live lines, the **earliest/root-most (shallowest) ancestors** collapse — `hiddenRowCount = size - 7` takes the FIRST entries of the root→leaf list — and the `… +N more` summary line is emitted as **`visibleLines.get(0)`, the first/topmost progress row** of the block, followed by the leaf-most 7 rows. `TerminalInputStream.appendProgressRowsUnsafe` renders index 0 first, so the summary appears at the top of the progress block, not trailing at the leaf end. The doc's "deeper ancestors" and "trailing" both describe the wrong end of the stack. Fix: reword to state that the outermost/earliest ancestors collapse into a leading `… +N more` summary row above the leaf-most visible rows (e.g. "the root-most ancestors collapse into a `… +N more` summary row shown above the remaining leaf-most rows").

## Verified accurate (no change needed)

- Registry semantics, implicit parent = deepest non-final, explicit-parent WARNING rejection for foreign/finalized/foreign-controller handles.
- Parent-aware overload signatures in doc examples match the interface exactly.
- `fetchActiveState()` = innermost; `fetchActiveStates()` = full root→leaf stack; `hasActiveProgress()` = any non-final.
- Caption policy wording ("latest-rendered … caption row", suppressed captions not re-emitted, blank description → no caption) matches `renderSessionCaption`/`captionHandled` implementation.
- No interrupt cascade, child may outlive parent, lazy final-session purge, last-final commit/lease release — all match code and CORE-06 notes.
- Backward-compat deltas (nesting instead of "already active" rejection; `fetchActiveState` semantics) match section spec §1 and implementation.
- Degraded modes paragraph (simple-renderer facades, pre-terminal multi-row frames via the same footer wrapper) matches CORE-04/05 implementation.
- Bootstrap correction ("if another session happens to be live when bootstrap starts, the bootstrap bar nests under it") matches `CoreStarterProgressTest.testBootstrapProgressNestsUnderActiveSession` evidence in STATUS.md.
- Version decision: keeping `1.5.1-beta-01-SNAPSHOT` is correct per repo convention (dedicated pom-only bump commits) and `CORE_VERSION` auto-loads the filtered `project.version`; no pom change required.

## Non-blocking observations

- The implicit-parent bullet's "not merely the most recently started one" is accurate for differing depths; among equal-depth siblings the latest start does win the innermost slot (`>=` tie-break in `fetchInnermostSessionUnsafe`). The doc's "display order is start order" caveat covers this acceptably.
- The Limitations bullet repeats the cap without positional detail — acceptable once the Nested-sessions bullet is corrected.

## Re-review

One focused re-review of the corrected row-cap sentence is sufficient; no re-verification of code needed.
