# Section — Architecture & Rendering Design + Public API

Initiative: `nested-progress-bars` · Repo: `/home/main/Projects/Repositories/own/sdks/core`
Status: PLANNING DRAFT — awaiting user approval gate.
Evidence base: `research/core-progress-internals.md` (all `path:line` below are under
`core/src/main/java/io/github/dp3510/core/` unless noted), `research/ecosystem-progress-audit.md`,
`orch/inbox/T-0001.md`.

---

## 1. Recommended architecture

### 1.1 Decision: refined Option D — "one footer block, N progress rows, single channel owner"

The user mandate is true simultaneous nesting: the parent bar stays live and keeps
updating while inner bars run (`orch/inbox/T-0001.md` §Assignment items 2–3). Evaluating
the four documented options (`research/core-progress-internals.md` §3, lines 346–373):

- **Option A (registry, only top-of-stack renders)** — REJECTED. Parents freeze while a
  child runs; violates "parent stays live while inner bars run" and "bars update
  independently".
- **Option C (suspend parent to scrollback, resume after)** — REJECTED. Parent does not
  stay live; flicker and loss of independent updates; worst fit for the mandate.
- **Option B (N footer rows via per-session leases)** — viable but rejected in its pure
  form: it requires generalizing the three process-wide static leases
  (`ConsoleController.ACTIVE_FOOTER_OWNER`/`ACTIVE_CAPTION_OWNER`/`ACTIVE_METRICS_OWNER`,
  `ConsoleController.java:22–35`) into per-row leases and giving every session its own
  wrapper/lease identity. That multiplizes the most delicate terminal code for no gain.
- **Option D (composite renderer multiplexing N sessions)** — CHOSEN, refined into a
  hybrid: **N rows inside ONE footer block owned by ONE channel**. The multiplexing
  happens one level below `LxTerminalProgressRendererInt`: each `TerminalProgress`
  session keeps its own per-session state machine, render queue, blink driver and
  `LxTerminalProgressRendererInt` (a thin row adapter), while a single shared
  `NestedProgressFooterController` aggregates all live rows and owns the single
  underlying channel — either the interactive console footer lease or the pre-terminal
  `TransientProgressFooterController` wrapper. This is Option B's visual result (N
  simultaneous rows) with Option D's ownership model (one lease, one wrapper, one
  repaint path), so the process-wide singleton gates are preserved rather than
  multiplied.

Why this shape:

- The single-session gates are all *channel* gates, not *session* gates:
  `TransientProgressFooterController.INSTALLED_WRAPPER` (`:21–22`, `:242–243`),
  `ConsoleController.ACTIVE_FOOTER_OWNER` (`:24`), and the footer-block geometry in
  `TerminalInputStream` (`footerLineDrawn`/`metricsLineDrawn`/`captionLineDrawn`,
  `:554–556`, `:598–604`, `:626–660`). One channel serving N rows satisfies all three
  without weakening their mutual-exclusion guarantees.
- `TerminalProgress` is already fully per-session and thread-safe (`STATE_LOCK`,
  `RENDER_LOCK`, coalescing render queue, `:24–25`, `:80–87`; research §2.2). No change
  to its update/completion math is needed — only constructor wiring (parent id +
  finalization listener) and one callback invocation.
- The erase/redraw math already counts *rows*, not sessions: `appendEraseSequenceUnsafe`
  sums `metricsLineDrawn + captionLineDrawn + footerLineDrawn` (`TerminalInputStream.java:569–596`).
  Replacing the boolean `footerLineDrawn` with a progress-row *count* is a minimal,
  local change.
- Logging keeps working through the existing, proven protocol: every app write already
  erases-then-redraws the footer (`ConsoleController.writeChunk` `:238–270`;
  `TransientProgressFooterController.writeAppChunk` `:292–330`), and `ProcessingResult`
  output flows through `LogOutput`/`System.out` untouched. A multi-row block only
  changes the *height* of the erased region, not the discipline.
- Session-file capture (`TerminalSessionCaptureController.captureDirectWrite`,
  called from `TransientProgressFooterController.writeRaw` `:378` and
  `ConsoleController.writeRawString` `:903`) is byte-oriented and row-agnostic: N rows
  per frame simply produce N sanitized lines in `terminal-session.log`. Ordering becomes
  deterministic again because there is exactly one writer (the footer controller)
  instead of N competing sessions (research §3 item 10 concern resolved by design).

### 1.2 Class-level change list

**New files (all under `core/src/main/java/io/github/dp3510/core/`):**

| File | Role |
|---|---|
| `interfaces/LxNestedTerminalProgressControllerInt.java` | Public nested-start API; extends `LxTerminalProgressControllerInt`. |
| `interfaces/LxTerminalProgressFinalizationInt.java` | Internal callback contract: `processing(TerminalProgress finalizedProgress)` invoked once when a session reaches a final state; used by the controller for registry cleanup + child cascade. |
| `interfaces/LxTerminalProgressFooterChannelInt.java` | Internal contract for the single underlying footer channel (interactive or pre-terminal): block render/release, caption, liveness, width. |
| `interfaces/LxNestedProgressRendererResolverInt.java` | Extends `LxTerminalProgressRendererResolverInt`; adds channel resolution + row-renderer factory methods. Default resolver implements it; legacy resolvers still work (see §3.4). |
| `tools/progress/NestedProgressFooterController.java` | Aggregates live rows (`LinkedHashMap<progressId, row>`), owns caption policy, lazily acquires the channel, performs block repaints under one lock. Owned 1:1 by `TerminalProgressController`. |
| `tools/progress/NestedProgressRowRenderer.java` | Per-session `LxTerminalProgressRendererInt` adapter: `render`→`updateRow`, `commitFinal`→`removeRow`+repaint, caption→footer controller. |
| `tools/progress/ConsoleFooterChannel.java` | `LxTerminalProgressFooterChannelInt` over `ConsoleController`; implements `LxTerminalLeaseOwnerInt` (the single footer+caption lease owner). |
| `tools/progress/PreTerminalFooterChannel.java` | `LxTerminalProgressFooterChannelInt` over the single `TransientProgressFooterController`; captions become scrollback lines. |

**Modified files:**

| File | Change |
|---|---|
| `tools/progress/TerminalProgressController.java` | `activeProgress` (`:19`) → ordered registry `LinkedHashMap<String, TerminalProgress>`; `startProgressInternal` (`:229–262`) always creates a session (no more WARNING rejection at `:244–254`), records `parentProgressId`, resolves a row renderer; new `LxNestedTerminalProgressControllerInt` methods; `hasActiveProgress`/`fetchActiveState` redefined (§3.3); finalization listener → registry purge + descendant cascade. |
| `tools/progress/TerminalProgress.java` | Constructor (`:57–91`) gains `parentProgressId` + `LxTerminalProgressFinalizationInt` (package-private signature — only the controller calls it); `completeWithMode` (`:427–521`) invokes the listener after the existing final-line protocol; new getters `fetchParentProgressId()`/`fetchProgressId()`. Render pipeline, blink driver (`startBlinkDriver`/`driveBlinkLoop`, uncommitted `progress-frontier-blink` work at `:47–50`,`:552–615`), caption-once logic untouched. |
| `tools/progress/TerminalProgressRendererResolver.java` | Implements `LxNestedProgressRendererResolverInt`: same environment detection (`:25–56`), but returns `NestedProgressRowRenderer`s bound to the supplied `NestedProgressFooterController` and a matching channel. |
| `tools/progress/TerminalProgressLineBuilder.java` | New overload adding a row label/prefix (session `progressName` + depth indent) so N rows are distinguishable; existing `processing(state, width[, frontierCellFilled])` signatures preserved (uncommitted frontier-cell overload at `:154–187` kept intact). |
| `tools/progress/TransientProgressFooterController.java` | Multi-row body: `render`/`commit` keep single-row semantics; new `renderBlock(List<TerminalFooterLine>)`/`releaseBlock()`; erase/redraw sequences become height-aware (§2.2). `INSTALLED_WRAPPER` guard unchanged — still exactly one wrapper process-wide, now legitimately shared by all rows. |
| `terminal/tools/ConsoleController.java` | `footerLineColoredText`/`footerLineActive` (`:52–53`) → ordered `List<TerminalFooterLine>` block + single `footerBlockOwner`; new `renderFooterBlock(List, owner)`/`commitFooterBlock(owner)`; `renderFooterLine`/`commitFooterLine` delegate as singleton-block wrappers (internal class, tests exist — keep both paths green). Caption lease methods unchanged (single caption row, see §2.3). |
| `terminal/tools/TerminalInputStream.java` | `footerLineDrawn` → `progressRowsDrawn` count; `hasDrawnFooterRowUnsafe` (`:554–556`), `appendEraseSequenceUnsafe` (`:569–596`), `markFooterRowsErasedUnsafe` (`:598–604`), `appendRedrawSequenceUnsafe` (`:626–660`) updated for N progress rows. Erase math already row-count-based — minimal delta. |
| `main/ModuleManager.java` | `initTerminalProgressController` (`:423–437`) / `setTerminalProgressController` (`:415–421`) register the controller under `LxNestedTerminalProgressControllerInt.class` as well; new `getNestedTerminalProgressController()` getter beside `getTerminalProgressController()` (`:411–413`). |
| `tools/progress/TerminalProgressRunner.java` | New overload `processing(LxTerminalProgressInt parentProgress, ...)` that uses `startChildProgress`-family methods when the injected controller is a `LxNestedTerminalProgressControllerInt`, else falls back to the legacy single start (backward compat for test doubles). |
| `terminal/tools/TerminalProgressCommandAdapter.java` | Optional constructor/factory accepting a parent `LxTerminalProgressInt` so interruptible commands can nest under a caller's bar; `interrupt()`/`finalizeProgress` (`:199–222`,`:269–292`) unchanged — cascade handles descendants. |

**Explicitly NOT changed:** `LxTerminalProgressInt` (fully backward compatible — no new
methods needed by callers), `LxTerminalProgressControllerInt` (base interface
untouched), `LxTerminalProgressRendererInt` (row renderer implements it as-is),
`TerminalProgressState`/`Status`/`Mode`, `LogOutput`, `TerminalSessionCaptureController`
(byte-oriented, row-agnostic), `FileLoggingController`, metrics row, blink driver,
frontier cell, `recordSessionEntry` (uncommitted `perf-stats-session-file` work —
orthogonal append path, no interaction).

### 1.3 Session model

- The controller holds an **ordered registry** of sessions (`LinkedHashMap` keyed by
  `progressId`, insertion order = visual row order = start order). Final sessions are
  purged lazily on every registry access; no explicit removal protocol needed.
- **Nesting is explicit, not positional**: a session started through the parent
  overloads records `parentProgressId`; plain `startProgress`/`startStepProgress`
  starts a new *root* session even while others are live (replaces today's WARNING
  rejection at `TerminalProgressController.java:244–254`). Rows render in start order;
  depth indentation is derived from the parent chain (see §2.1 label policy).
- Sibling/parallel bars are first-class: sessions are independent objects; the
  registry imposes no single-active constraint. Parallel updates are safe because each
  `TerminalProgress` serializes its own state/render and the footer controller
  serializes block repaints.

---

## 2. Rendering strategy

### 2.1 Row composition and labels

Each live session contributes exactly one `TerminalFooterLine` row to the block, in
registry order. To keep rows distinguishable at a glance (today a bar shows no name —
`TerminalProgressLineBuilder` emits only `[###…] NN %`, research §2.3), the line
builder gains an overload that prepends a label segment built from
`state.getProgressName()` plus depth indentation (`"  "` per ancestor level, capped).
The label is part of the colored text so it inherits row coloring rules; exact format
(`"name "`, `"name · "`, bracketed) is an open polish point (§6) — the mechanics do not
depend on it. Single-session (depth 0, sole row) output must remain byte-identical to
today for backward visual compatibility — i.e., the label is only added when the
session is nested (has a parent or siblings exist); decided per repaint by the footer
controller which knows the registry shape. *Simpler alternative if preferred:* always
label rows when `activeSessionCount > 1`.

### 2.2 Interactive path (console streams installed)

- `ConsoleFooterChannel` is the **single** `LxTerminalLeaseOwnerInt` for the whole
  block (`FOOTER_OWNER = this`, mirroring `InteractiveTerminalProgressRenderer:29`).
  It calls new `ConsoleController.renderFooterBlock(List<TerminalFooterLine>, owner)`.
- `ConsoleController` stores `List<TerminalFooterLine> footerLines` (ordered) instead
  of the single `footerLineColoredText`. Lease semantics unchanged: one live owner,
  stale-lease reclaim via `isLeaseOwnerAlive()` (`ConsoleController.java:907–922`),
  `footerSessionAlive=false` after final release (same pattern as
  `InteractiveTerminalProgressRenderer:88–116`).
- `TerminalInputStream` draws metrics row → caption row → **N progress rows** → input
  line (`appendRedrawSequenceUnsafe:626–660` loops the progress list). Erase
  (`appendEraseSequenceUnsafe:569–596`) counts `progressRowsDrawn` instead of the
  `footerLineDrawn` boolean; `markFooterRowsErasedUnsafe` resets the count. Because the
  cursor-up math is `rowsAboveCursor = … + drawnFooterRowCount` (`:581–590`), correct
  multi-row erase falls out of the count change with no new math.
- Every application write still flows through `ConsoleOutputStream.writeChunk`
  (`:238–270`): erase block → write bytes → on newline redraw block. `ProcessingResult`
  log lines, `Output.printSection`, command output — all unchanged; the block simply
  gets taller.

### 2.3 Caption policy (decision — see §6 Q2)

Recommended: **the live caption row shows only the topmost (most recently started
live) session's description.** `NestedProgressFooterController` caches the last
caption `TerminalFooterLine` per session; on any row-set or caption change it forwards
only the top session's caption to the channel's `renderCaption`/`clearCaption`
(interactive lease is single-owner — the channel owner replaces caption text under
the same lease, which `ConsoleController.renderCaptionLine` already supports for a
repeat owner; implementer must verify replace-vs-reject and, if reject, have the
footer controller suppress non-top forwards). Non-top sessions' descriptions remain
visible via their start `ProcessingResult` log lines. In the **pre-terminal** channel,
each session's `renderCaption` emits its caption once as a permanent scrollback line
(existing `PreTerminalProgressRenderer:128–158` behavior per session) — N sessions →
N scrollback caption lines, which is a *feature* for the session log.

### 2.4 Pre-terminal path (no console controller / bootstrap phase)

- `PreTerminalFooterChannel` owns the **one** `TransientProgressFooterController`
  (`INSTALLED_WRAPPER` singleton preserved — the channel is the only constructor
  caller, exactly as `PreTerminalProgressRenderer:33` does today).
- `TransientProgressFooterController` gains `renderBlock(List<TerminalFooterLine>)`:
  frame = `\r` + rows joined by `\n`, each row padded to `ALLOCATED_VISIBLE_WIDTH`
  (existing padding logic `:147–150`), cursor parked at the **top-left** of the block
  (`\u001B[<rows-1>A` after the last row). App-write erase upgrades from
  `FOOTER_ERASE_SEQUENCE = "\r\u001B[K"` (`:24`) to a height-aware
  `\r` + cursor-up(rows-1) + `\u001B[J`; `writeAppChunk` (`:292–330`),
  `redrawFooterUnderLock` (`:345–355`) and `commit` (`:175–217`) become
  row-count-aware. Mid-line skip (`cursorAtLineStart`, `:144–145`) applies to the
  block as a whole — unchanged semantics.
- `commitFinal` per session does **not** commit the wrapper; only `removeRow` +
  repaint. The wrapper/streams are restored only when the **last** row is removed
  (channel `releaseBlock` → existing `commit()`/`restoreInstalledStreams()` `:268–289`,
  preserving the documented ordering before console wrappers install, `:275–276`).

### 2.5 Non-TTY / narrow terminal / no-console fallback

Resolver returns no usable channel (narrow width, terminal enabled without console
streams, `System.console()==null`) → `NestedProgressFooterController` stays inactive →
`NestedProgressRowRenderer.isLive()` returns false and render calls are no-op
successes, exactly like `SimpleTerminalProgressRenderer` (`:25`,`:51–103`). Sessions
remain fully stateful: `fetchState`, updates, final scrollback lines via
`System.out.println` + `LogOutput.print` (`TerminalProgress.java:496–497`) still
work. "Always rendered" is honored to the extent the terminal allows — identical to
today's contract; non-TTY cannot draw live bars by definition. Flagged in §6 Q5.

### 2.6 Lifecycle of a repaint

`NestedProgressRowRenderer.render(line)` → `footerController.updateRow(key, line)` →
under `FOOTER_LOCK`: store row, lazily acquire channel via resolver on first use,
rebuild ordered row list, `channel.renderBlock(lines)`. Repaints are last-writer-wins
full-block writes; per-session render coalescing (`TerminalProgress:777–784`) already
bounds frequency. `commitFinal(line)` → `removeRow(key)` + repaint (parent rows
untouched) → returns; `TerminalProgress.completeWithMode` then prints the final
scrollback line itself (`:496–497`), which passes through the app-write protocol and
lands above the still-live block. When the last row commits, channel releases the
lease/wrapper.

### 2.7 Coexistence with uncommitted initiatives

- `progress-frontier-blink` (uncommitted diff in `TerminalProgress.java`,
  `TerminalProgressLineBuilder.java`): blink driver is per-session; each session's
  blink toggles only its own row's frontier cell → independent blinking rows for free.
  The new line-builder overload must keep the `frontierCellFilled` parameter.
- `perf-stats-session-file` (`recordSessionEntry`, `FileLoggingController`,
  `TerminalSessionCaptureController`, `PerformanceMonitor`): orthogonal append path
  to the session file; block frames and perf entries both flow through
  `captureDirectWrite`/writer lock — no interaction, ordering preserved.

---

## 3. Public API design

### 3.1 `LxTerminalProgressInt` — UNCHANGED

All existing methods keep signatures; callers need no changes for single bars. Child
bars are started through the *controller*, not the progress handle, matching today's
split (controller starts, progress updates).

### 3.2 `LxNestedTerminalProgressControllerInt` (NEW, `interfaces/`)

```java
public interface LxNestedTerminalProgressControllerInt extends LxTerminalProgressControllerInt {

    public ProcessingResult<LxTerminalProgressInt> startProgress(
        LxTerminalProgressInt parentProgress,
        String progressName
    );

    public ProcessingResult<LxTerminalProgressInt> startProgress(
        LxTerminalProgressInt parentProgress,
        String progressName,
        String progressDescription
    );

    public ProcessingResult<LxTerminalProgressInt> startStepProgress(
        LxTerminalProgressInt parentProgress,
        String progressName,
        long totalSteps
    );

    public ProcessingResult<LxTerminalProgressInt> startStepProgress(
        LxTerminalProgressInt parentProgress,
        String progressName,
        long totalSteps,
        String progressDescription
    );

    public List<TerminalProgressState> fetchActiveStates();
}
```

- Parent-first overloads of the existing names — no signature ambiguity, reads
  naturally, mirrors `LxTerminalProgressControllerInt` conventions.
- Validation: `parentProgress` must be non-null, non-final, and belong to this
  controller (identity check against registry values — a foreign/mock progress is
  rejected with `LogStatus.ERROR` "parent progress is not active in this controller").
- `fetchActiveStates()` returns non-final session states in row (start) order;
  getter-like accessor, plain return per style rules.
- `TerminalProgressController implements LxNestedTerminalProgressControllerInt`;
  `ModuleManager` registers it under both `LxTerminalProgressControllerInt.class` and
  `LxNestedTerminalProgressControllerInt.class` keys; consumers fetch via new
  `ModuleManager.getNestedTerminalProgressController()` or cast the existing getter.

### 3.3 Redefined base-interface semantics (documented, source-compatible)

- `startProgress(name[, desc])` / `startStepProgress(name, steps[, desc])`: **no
  longer reject** when sessions are active — each call creates a new root session.
  Behavioral change vs `TerminalProgressController.java:244–254`, mandated by the
  task; single-session call sites are unaffected (identical rendering).
- `hasActiveProgress()`: true when **any** registry session is non-final.
- `fetchActiveState()`: state of the **most recently started** non-final session
  (top row); still `null` when none — preserves the "null vs final" ambiguity noted
  in research §4; `fetchActiveStates()` is the unambiguous replacement.
- Consumer-side `TerminalProgressSupport.tryStartStepProgress` helpers (MDC
  `tools/progress/TerminalProgressSupport.java:47–50`, QRE identical copy) currently
  degrade to null on `hasActiveProgress()` — they will now *always* degrade while any
  bar lives. Rewiring them to the child API is the separate per-repo follow-up
  (`T-0001.md` scope boundary); noted as a required consumer change, not done here.

### 3.4 Internal contracts (new, `interfaces/` — `Int` suffix per style)

```java
public interface LxTerminalProgressFooterChannelInt {
    public ProcessingResult<Boolean> renderBlock(List<TerminalFooterLine> footerLines);
    public ProcessingResult<Boolean> releaseBlock();
    public ProcessingResult<Boolean> renderCaption(TerminalFooterLine captionLine);
    public ProcessingResult<Boolean> clearCaption();
    public boolean isLive();
    public int fetchTerminalWidth();
    public String fetchChannelName();
}

public interface LxNestedProgressRendererResolverInt extends LxTerminalProgressRendererResolverInt {
    public ProcessingResult<LxTerminalProgressFooterChannelInt> processingChannel();
    public ProcessingResult<LxTerminalProgressRendererInt> processing(
        NestedProgressFooterController footerController,
        String sessionKey
    );
}

public interface LxTerminalProgressFinalizationInt {
    public ProcessingResult<Boolean> processing(TerminalProgress finalizedProgress);
}
```

- `NestedProgressFooterController` is a concrete class in `tools.progress` (same
  package as the resolver — no package cycle; `interfaces/` already imports
  `tools.progress` types, e.g. `LxTerminalProgressInt` → `TerminalProgressState`).
- `LxNestedProgressRendererResolverInt` is optional: `TerminalProgressController`
  checks `RENDERER_RESOLVER instanceof LxNestedProgressRendererResolverInt`; the
  default `TerminalProgressRendererResolver` implements it. Injected legacy/test
  resolvers fall back to per-session `processing()` renderers — old behavior,
  degraded nesting (second session's lease render fails with WARNING, session still
  tracked). This keeps `TerminalProgressControllerTest`'s
  `RecordingTerminalProgressRendererResolver` seam working.
- `LxTerminalProgressFinalizationInt` implementations are supplied as anonymous
  classes by the controller (style: no lambdas).

### 3.5 Backward-compatibility story

- Source: all existing call sites compile unchanged; only *concurrent-start*
  semantics change (rejection → registration), which is the mandated feature.
- Binary: `LxTerminalProgressControllerInt`/`LxTerminalProgressInt` untouched;
  `TerminalProgress` constructor is package-private; `TerminalFooterLine` untouched
  (rows reuse it); `TerminalProgressLineBuilder.processing` 2- and 3-arg overloads
  preserved.
- Visual: single active session renders exactly one row, identical bytes to today
  (label suppressed when sole session — §2.1).
- Tests: existing suites (`TerminalProgressControllerTest`,
  `TransientProgressFooterControllerTest`, `TerminalProgressRendererBehaviorTest`,
  `ConsoleController`/`TerminalInputStream` tests) must stay green; the
  second-session-rejection test (`testSecondNonFinalSessionIsRejectedWithWarning`,
  research §2.8) is intentionally replaced by a nested-registration test.

---

## 4. Lifecycle / abort / completion semantics

| Event | Semantics |
|---|---|
| Child completes (`complete*`) | `commitFinal` removes only its row; block repaints with parent rows; final scrollback line prints via existing `completeWithMode` protocol (`TerminalProgress.java:470–516`); parent's row keeps updating. |
| Parent completes with live children | Controller finalization listener fires → **cascade**: every live descendant is finalized bottom-up (deepest first) via `completeInterrupted()` + WARNING log `"Child progress [x] was finalized because parent progress [y] reached a final state."` Chosen because a child that never reached its own terminal update did not complete; INTERRUPTED is the honest non-COMPLETED status. (Open Q1 — alternative: mirror parent's status.) |
| Parent aborted/`markInterrupted` + completes | Same cascade; children end INTERRUPTED — consistent. |
| `quit`/interrupt via `TerminalProgressCommandAdapter` | `interrupt()` marks its own session (`:232–251`); its `finally` finalization (`:199–222`) triggers the same cascade to descendants. Worker-thread interrupt does not directly mark children — cascade covers it deterministically. |
| Sibling/parallel sessions | Independent rows in start order; no mutual exclusion; updates thread-safe per session; block repaint serialized by `FOOTER_LOCK`. |
| Session final while others live | Row removed; if it was caption owner, caption reverts to new top session (§2.3). |
| Last session final | Channel `releaseBlock` → lease released / wrapper `commit()` + streams restored; `footerSessionAlive=false` enables stale-lease reclaim as today. |
| `fetchState()` on completed session | Unchanged — returns final state; `isFinal()` true. |
| Double completion | Unchanged — `completeWithMode` rejects when already final (`:468`). |
| Foreign/mock `LxTerminalProgressInt` as parent | Rejected: parent must be a registry member of this controller (§3.2). |

---

## 5. Step decomposition (proposal for the implementation machine)

Each step = one module boundary, fresh-context implementable. `touches` domains are
disjoint within a wave; cross-step file reuse is sequential via `depends_on`.

### Step N1 — progress-nested-api-types
- stage: implementation
- goal: Add the four new contracts (`LxNestedTerminalProgressControllerInt`,
  `LxTerminalProgressFinalizationInt`, `LxTerminalProgressFooterChannelInt`,
  `LxNestedProgressRendererResolverInt`) with exact signatures from §3.
- depends_on: []
- touches: `core/src/main/java/io/github/dp3510/core/interfaces/` (new files only)
- inputs: this section §3; `interfaces/LxTerminalProgressControllerInt.java`,
  `interfaces/LxTerminalProgressRendererInt.java`, `interfaces/LxTerminalLeaseOwnerInt.java`
- outputs: 4 new interface files
- acceptance: `cd /home/main/Projects/Repositories/own/sdks/core/core && mvn -q compile` passes; interfaces match §3 signatures; DP-3510 import-header/formatting.
- size: one class group (interfaces only)

### Step N2 — console-footer-block-rows
- stage: implementation
- goal: `ConsoleController` + `TerminalInputStream` render/erase/commit an ordered
  list of progress rows as one footer block (§2.2); `renderFooterLine`/`commitFooterLine`
  kept as singleton-block delegates.
- depends_on: [N1] (uses `TerminalFooterLine` only — technically independent of N1;
  marked dependent only to keep wave ordering simple — may run parallel to N3)
- touches: `core/src/main/java/io/github/dp3510/core/terminal/tools/ConsoleController.java`,
  `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalInputStream.java`,
  their tests under `core/src/test/java/io/github/dp3510/core/terminal/tools/`
- inputs: research §2.4 (leases `:22–35`, `renderFooterLine` `:278–348`,
  `commitFooterLine` `:356–431`, `TerminalInputStream` `:540–660`)
- outputs: multi-row block API + updated geometry + tests (2-row block draw/erase,
  app-write interleave, lease ownership)
- acceptance: `mvn -Dtest='*ConsoleController*,*TerminalInputStream*' test` passes;
  single-row behavior byte-identical; block of N rows erases/redraws correctly per
  row-count math.
- size: one module boundary (terminal footer geometry)

### Step N3 — preterminal-footer-block-rows
- stage: implementation
- goal: `TransientProgressFooterController` multi-row block support
  (`renderBlock`/`releaseBlock`, height-aware erase/redraw/commit, §2.4) while
  preserving `INSTALLED_WRAPPER` single-wrapper guard and stream-restore ordering.
- depends_on: [] (independent of N2 — different files)
- touches: `core/src/main/java/io/github/dp3510/core/tools/progress/TransientProgressFooterController.java`,
  `core/src/test/java/io/github/dp3510/core/tools/progress/TransientProgressFooterControllerTest.java`
- inputs: research §2.3 (`:21–22`,`:114–173`,`:175–217`,`:220–266`,`:268–289`,`:292–330`,`:345–355`,`:369–379`)
- outputs: multi-row API + tests (2+ rows, app-write interleave mid-block, commit only
  on last release)
- acceptance: `mvn -Dtest=TransientProgressFooterControllerTest test` passes;
  single-row path unchanged; second `ensureInstalled` still rejected.
- size: one class + its test

### Step N4 — footer-aggregator-and-channels
- stage: implementation
- goal: `NestedProgressFooterController` (row registry, caption policy §2.3,
  lazy channel acquisition, `FOOTER_LOCK` repaints), `NestedProgressRowRenderer`,
  `ConsoleFooterChannel`, `PreTerminalFooterChannel`, and
  `TerminalProgressRendererResolver` implementing `LxNestedProgressRendererResolverInt`.
- depends_on: [N1, N2, N3]
- touches: `tools/progress/` NEW files only +
  `tools/progress/TerminalProgressRendererResolver.java` + resolver tests
- inputs: §1.2, §2.1–2.6; N2/N3 channel-facing APIs
- outputs: aggregator + 2 channel impls + row renderer + resolver nested methods
- acceptance: `mvn -q compile` passes; unit tests with injected fake channel prove
  row add/update/remove ordering, top-caption forwarding, release-on-empty; resolver
  returns row renderer + correct channel kind per environment.
- size: one class group (footer aggregation layer)

### Step N5 — controller-registry-and-lifecycle
- stage: implementation
- goal: `TerminalProgressController` ordered registry + parent validation +
  `LxNestedTerminalProgressControllerInt` methods + redefined `hasActiveProgress`/
  `fetchActiveState`/`fetchActiveStates`; `TerminalProgress` constructor parent-id +
  finalization listener + callback in `completeWithMode`; descendant cascade;
  `ModuleManager` dual registration + `getNestedTerminalProgressController()`.
- depends_on: [N1] (may start parallel to N4; renderer wiring lands in N6)
- touches: `tools/progress/TerminalProgressController.java`,
  `tools/progress/TerminalProgress.java`, `main/ModuleManager.java`,
  `TerminalProgressControllerTest`/`TerminalProgressTest`/`TerminalProgressModuleWiringTest`
- inputs: §1.3, §3.2–3.3, §4; research §2.1–2.2, §3 items 6–7
- outputs: registry semantics, cascade, ModuleManager wiring, updated/added tests
- acceptance: `mvn -Dtest='TerminalProgress*Test,TerminalProgressModuleWiringTest' test`
  passes; second session registers instead of rejecting; cascade finalizes live
  descendants INTERRUPTED; single-session behavior identical.
- size: one module boundary (session registry + lifecycle)

### Step N6 — renderer-wiring-and-runner
- stage: implementation
- goal: `startProgressInternal` resolves row renderers via
  `LxNestedProgressRendererResolverInt` (fallback to legacy `resolveRenderer()`);
  `TerminalProgressLineBuilder` row-label overload (§2.1); `TerminalProgressRunner`
  parent-aware overload; optional `TerminalProgressCommandAdapter` parent support.
- depends_on: [N4, N5]
- touches: `tools/progress/TerminalProgressController.java` (wiring only),
  `tools/progress/TerminalProgressLineBuilder.java`,
  `tools/progress/TerminalProgressRunner.java`,
  `terminal/tools/TerminalProgressCommandAdapter.java`, related tests
- inputs: §2.1, §3.4–3.5; N4 aggregator API, N5 registry API
- outputs: end-to-end nested rendering path + runner/adapter conveniences
- acceptance: `mvn test` green; integration-style test (injected resolver + fake
  channel) shows parent+child rows simultaneously; legacy injected resolver still
  yields per-session renderers.
- size: one concern (wiring)

### Step N7 — docs-and-full-verification
- stage: docs+tests
- goal: Update `docs/1.5.0/components/TerminalProgress.md` (multi-row contract,
  nesting API, cascade semantics); full `mvn test` + `mvn -q compile`; record
  verification evidence.
- depends_on: [N6]
- touches: `docs/`, `core/src/test/` additions if gaps remain
- acceptance: `cd /home/main/Projects/Repositories/own/sdks/core/core && mvn test`
  fully green; doc reflects shipped behavior.
- size: one concern

Waves: {N1} → {N2, N3} (parallel) → {N4} ; {N5} parallel to N4 after N1 → {N6} → {N7}.

---

## 6. Open questions / decision points for the approval gate

1. **Cascade status for orphaned children** — recommended `completeInterrupted()` +
   WARNING (§4). Alternative: mirror the parent's final status, or `completeFailed()`.
   Needs user sign-off.
2. **Caption policy** — recommended top-session-only live caption + per-session
   scrollback captions in pre-terminal mode (§2.3). Alternative: suppress all
   non-top captions everywhere, or show N caption rows (requires second leased row —
   bigger `TerminalInputStream` change).
3. **Row label format & when shown** — recommended `progressName` + depth indent,
   shown whenever >1 live session (§2.1). Exact text format open.
4. **Auto-parenting vs explicit parent** — recommended explicit parent via new
   overloads; plain starts remain root siblings. Alternative: transparent
   auto-parent-to-top would require zero caller changes but makes "root vs child"
   implicit and could mis-nest unrelated parallel work. User rule says "nested at
   every layer" — consumers will call the child API deliberately; confirm.
5. **Non-TTY "always rendered"** — live bars impossible without a terminal; state +
   final scrollback lines still guaranteed. Confirm acceptable (matches today's
   contract).
6. **Max live rows** — deep nesting could exceed terminal height. Recommend a cap
   (e.g., newest N rows live, older collapse to scrollback) — value TBD; or no cap
   for v1 since realistic depth ≤ ~5.
7. **`TerminalProgressCommandAdapter` parent support** — included as optional in N6;
   confirm whether command-level nesting is wanted now or deferred (audit notes the
   adapter is currently unused in production — `ecosystem-progress-audit.md` §5.6).
8. **`fetchActiveState()` redefinition** — top-row semantics proposed; confirm no
   downstream caller depends on "the" singular active session (core has no such
   callers; consumer audit found only `hasActiveProgress` degrade checks).
