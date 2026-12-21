# Core section — nested progress bars capability

Scope: core-side capability only. Consumer adoption (MDC, feature-engine, QRE, infra-plane,
SDKs) is covered by sibling sections. Grounded in `research/core-progress-internals.md`
and `research/ecosystem-progress-audit.md`.

## 1. Chosen design

**Chosen: refined Option B/D — true parent-child sessions rendered through a single
composite display owner (hybrid of "true parent-child composite footer" and
"composite renderer multiplexing").**

The mandate requires nested bars: a parent stays live while child bars run, logging must
keep working, ecosystem-wide. Options A (stack, top-only renders) and C (suspend/resume)
violate "parent stays live" — the parent bar would disappear or freeze while children run.
That leaves real multi-row rendering. Pure Option B (rework `TerminalInputStream`,
`ConsoleController` leases, `TransientProgressFooterController` wholesale) has the largest
blast radius; we contain it with Option D's key idea: **one composite display object owns
the single footer slot**, and each `TerminalProgress` session keeps its untouched state
machine and per-frame `TerminalFooterLine` output.

Concretely:

- `TerminalProgressController` replaces the single `activeProgress` field with an ordered
  session registry (`CONTROLLER_LOCK`-guarded `List<TerminalProgress>` plus a
  parent-linkage map). Sessions are created with an implicit parent = innermost
  (deepest) non-final session, or an explicit parent via new overloads. There is no
  hard depth cap in the model; the display layer applies a visible-row cap (see risks).
- Every session still resolves a renderer through `LxTerminalProgressRendererResolverInt`,
  but the resolver now returns a **per-session facade** of one shared
  `TerminalProgressDisplayController` (new class, `tools/progress/`). The facade
  implements `LxTerminalProgressRendererInt`: `render(line)` records
  `sessionId → latest TerminalFooterLine` in the display's ordered map and asks the
  display to rebuild+push the whole block through the ONE real backend renderer
  (`InteractiveTerminalProgressRenderer` for the console, `PreTerminalProgressRenderer`
  pre-terminal, `SimpleTerminalProgressRenderer` headless/narrow — unchanged fallback
  chain). `commitFinal`/`renderCaption`/`clearCaption`/`isLive` delegate with the same
  per-session routing.
- Because all sessions share one composite owner, the existing single-owner machinery is
  preserved: `ConsoleController.ACTIVE_FOOTER_OWNER` stays a single lease held by the
  composite's interactive backend; `TransientProgressFooterController.INSTALLED_WRAPPER`
  stays a single process-wide wrapper. **No new leases, no new stream wrappers.** Only the
  *payload* grows from one `TerminalFooterLine` to a block of N lines.
- New `TerminalFooterBlock` (terminal/tools) carries an ordered `List<TerminalFooterLine>`
  (root→leaf order). `TerminalInputStream` gains N progress rows (it already draws
  metrics/caption/progress rows, proving multi-row blocks work; erase math
  `appendEraseSequenceUnsafe`/`eraseFooterUnsafe` must count a dynamic progress-row count
  instead of the single `footerLineDrawn` flag). `ConsoleController` gains block-level
  `renderFooterBlock`/`commitFooterBlock` overloads alongside the existing single-line
  methods (which delegate as a 1-line block — backward compatible). The pre-terminal
  `TransientProgressFooterController` learns to emit/erase a multi-line frame (its
  `writeAppChunk` erase/redraw discipline already redraws the whole footer on every app
  write — it just needs the frame body to be N lines and the cursor math to know the
  height).
- Final-line protocol is unchanged per session: a completing child commits its live frame
  out of the block, prints its colored final line to `System.out.println` (which triggers
  erase→write→redraw of the remaining parent rows through the installed wrappers), and
  `LogOutput.print(..., consoleOutput=false)` still reaches the file sink. Parents keep
  rendering; when the last session finalizes, the composite commits the real footer and
  releases the lease — same lifecycle as today.
- Caption policy: only the innermost (top) session's caption occupies the caption row
  (single caption lease preserved); ancestor captions are suppressed while a descendant
  is live. Pre-terminal scrollback captions keep today's permanent-line behavior for the
  session that owns the display at caption time. Documented, not silently dropped.
- Logging guarantee: unchanged by construction — app writes still flow through
  `ConsoleOutputStream.writeChunk` / `FooterAwareOutputStream.writeAppChunk`, which erase
  the whole block and redraw it; `TerminalSessionCaptureController.captureDirectWrite`
  still sees every byte. Multi-line frames sanitize to readable lines in
  `terminal-session.log` (ordering nondeterministic across sessions — acceptable,
  documented).
- Interruption: no automatic parent→child cascade (each `TerminalProgress` keeps its own
  `interrupted` flag; `TerminalProgressCommandAdapter`/`TerminalProgressRunner` operate on
  the handle they were given). A child may outlive a completed/interrupted parent; the
  registry drops final sessions lazily. Flagged as an open question below.
- Non-TTY/headless: resolver still yields `SimpleTerminalProgressRenderer`-backed facades —
  sessions track state, no visible bar, exactly today's degraded behavior. Pre-terminal
  (`consoleAttached=false`/`System.console()==null` paths) likewise unchanged.

Why not the others: A/C fail the "parent stays live" requirement; pure B without the
composite-owner containment would require per-row leases and N stream wrappers —
rejected. This design keeps `TerminalProgress` (1126 lines of delicate state/render
code), `TerminalProgressLineBuilder`, blink driver, and final-line protocol untouched.

Backward compatibility: all existing `startProgress`/`startStepProgress` signatures and
`LxTerminalProgressInt` methods keep identical semantics per session. Behavioral deltas
(called out for reviewers): (1) a second start while a session is active no longer returns
the WARNING "already active" error — it becomes a nested child of the innermost session
(this is the point of the initiative; consumers that relied on rejection, e.g.
`TerminalProgressSupport.hasActiveProgress` guards, will now get real bars — consumer
sections must re-audit); (2) `fetchActiveState()` returns the innermost session's state;
(3) new `fetchActiveStates()` exposes the full stack root→leaf.

## 2. Public API design

`interfaces/LxTerminalProgressControllerInt.java` — additive overloads + one query
(`TerminalProgressController` is the only production implementer; tests use the injected
resolver/lineBuilder constructor, unchanged):

```java
// existing — unchanged signatures, unchanged per-session semantics
ProcessingResult<LxTerminalProgressInt> startProgress(String progressName);
ProcessingResult<LxTerminalProgressInt> startProgress(String progressName, String progressDescription);
ProcessingResult<LxTerminalProgressInt> startStepProgress(String progressName, long totalSteps);
ProcessingResult<LxTerminalProgressInt> startStepProgress(String progressName, long totalSteps, String progressDescription);
boolean hasActiveProgress();              // true when ANY registered session is non-final
TerminalProgressState fetchActiveState(); // innermost (deepest) non-final session state, else null

// NEW — explicit parent linkage; parentProgress == null means "attach to innermost",
// same as the implicit rule used by the 2/3-arg overloads above
ProcessingResult<LxTerminalProgressInt> startProgress(
    String progressName,
    String progressDescription,
    LxTerminalProgressInt parentProgress
);
ProcessingResult<LxTerminalProgressInt> startStepProgress(
    String progressName,
    long totalSteps,
    String progressDescription,
    LxTerminalProgressInt parentProgress
);

// NEW — full stack snapshot, root -> leaf order; empty list when nothing is live
public List<TerminalProgressState> fetchActiveStates();
```

`interfaces/LxTerminalProgressInt.java` — **unchanged**. No suspend/resume; parent stays
live by virtue of remaining registered and re-rendering when a child frame commits.

New/changed internal signatures (not on public interfaces unless noted):

- `terminal/tools/TerminalFooterBlock.java` (NEW, `final class`, same style as
  `TerminalFooterLine`): `List<TerminalFooterLine> getLines()` (unmodifiable, root→leaf),
  `int getVisibleWidth()` (max allocated width), constructor validates non-empty.
- `terminal/tools/ConsoleController.java`: `renderFooterBlock(TerminalFooterBlock block,
  Object owner)` / `commitFooterBlock(Object owner)` — additive; existing
  `renderFooterLine`/`commitFooterLine` delegate with a single-line block.
- `tools/progress/TransientProgressFooterController.java`: internal frame body becomes a
  line list; public surface (`render`/`commit`/`writeAppChunk`/`ensureInstalled`) unchanged
  in signature — multi-line support is internal, driven by the block handed to it.
- `tools/progress/TerminalProgressDisplayController.java` (NEW): owns the resolved real
  backend renderer + ordered `sessionId → TerminalFooterLine/caption` map; rebuilds a
  `TerminalFooterBlock` (capped to `MAX_VISIBLE_PROGRESS_ROWS`, excess ancestors collapse
  to a `… +N more` summary line — constant TBD, default proposal 8); exposes
  `registerSession/unregisterSession/renderSessionFrame/commitSessionFinal/
  renderSessionCaption/clearSessionCaption`, all returning `ProcessingResult<Boolean>`.
- `tools/progress/NestedTerminalProgressSessionRenderer.java` (NEW): per-session
  `LxTerminalProgressRendererInt` facade bound to `(displayController, sessionId)`.
- `tools/progress/TerminalProgressRendererResolver.java`: returns the session-facade
  wiring instead of a bare renderer when a display controller is supplied; resolver
  interface unchanged — add an overload `processing(TerminalProgressDisplayController)`
  on `LxTerminalProgressRendererResolverInt` as a `default` method delegating to
  `processing()` so external resolver implementations keep compiling.
- `tools/progress/TerminalProgressController.java`: registry replaces `activeProgress`;
  `startProgressInternal` gains parent resolution + display-controller lookup (created
  lazily per controller, shared by all sessions it spawns); `hasActiveProgress`/
  `fetchActiveState` re-implemented over the registry; `fetchActiveStates` added.
  `ModuleManager`/`CoreBootstrapProgressController` need no signature changes (bootstrap
  bar becomes the root session naturally).

All new public methods follow DP-3510 style: `ProcessingResult<T>` returns,
`validateInputArgs` per-arg validators placed after getters/setters, try/catch with
`LogStatus.EXCEPTION`, messages ending with periods, no streams/lambdas/`var`/enhanced-for.

## 3. Step table

Build/verify (repo root `/home/main/Projects/Repositories/own/sdks/core`, pom at
`core/pom.xml` — verified to exist):
`mvn -B -ntp -f core/pom.xml clean verify`; focused:
`mvn -B -ntp -f core/pom.xml -Dtest=<TestClass> test`.

| id | title | target files | dependencies | description | verification |
| --- | --- | --- | --- | --- | --- |
| CORE-01 | Freeze public API additions | `core/src/main/java/io/github/dp3510/core/interfaces/LxTerminalProgressControllerInt.java`, `core/src/main/java/io/github/dp3510/core/interfaces/LxTerminalProgressRendererResolverInt.java` | — | Add the two parent-aware starter overloads, `fetchActiveStates()`, and a `default` resolver overload accepting the display controller. Compile-only change plus javadoc-free contract comments; no behavior. | `mvn -B -ntp -f core/pom.xml -DskipTests compile` (expect failure until CORE-06 implements — land together or gate behind step ordering; alternatively land signatures + `TerminalProgressController` stubs returning `ProcessingResult.error` in same commit) |
| CORE-02 | Multi-row footer block geometry | `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalFooterBlock.java` (new), `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalInputStream.java`, `core/src/test/java/io/github/dp3510/core/terminal/tools/` (new/extended test) | — | Add `TerminalFooterBlock`; extend `TerminalInputStream` to track/draw N progress rows (dynamic `progressRowsDrawn` count) while keeping metrics/caption/input rows and erase/redraw math correct for 1..N rows. | `mvn -B -ntp -f core/pom.xml -Dtest='*TerminalInputStream*' test` plus `clean verify` |
| CORE-03 | ConsoleController block APIs | `core/src/main/java/io/github/dp3510/core/terminal/tools/ConsoleController.java`, tests under `core/src/test/java/io/github/dp3510/core/terminal/tools/` | CORE-02 | Add `renderFooterBlock`/`commitFooterBlock`; single-line methods delegate as 1-line blocks; lease ownership unchanged (still one `ACTIVE_FOOTER_OWNER`). | `mvn -B -ntp -f core/pom.xml -Dtest='*ConsoleController*' test` |
| CORE-04 | Pre-terminal multi-line footer | `core/src/main/java/io/github/dp3510/core/tools/progress/TransientProgressFooterController.java`, `core/src/test/java/io/github/dp3510/core/tools/progress/TransientProgressFooterControllerTest.java` | CORE-02 | Frame body becomes N lines; erase sequence + cursor math track footer height; `writeAppChunk` still erases/redraws whole block; `ensureInstalled`/`commit`/stream-restore ordering untouched. | `mvn -B -ntp -f core/pom.xml -Dtest=TransientProgressFooterControllerTest test` |
| CORE-05 | Composite display + session renderer facade | `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressDisplayController.java` (new), `core/src/main/java/io/github/dp3510/core/tools/progress/NestedTerminalProgressSessionRenderer.java` (new), `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressRendererResolver.java`, `core/src/main/java/io/github/dp3510/core/tools/progress/InteractiveTerminalProgressRenderer.java`, `core/src/main/java/io/github/dp3510/core/tools/progress/PreTerminalProgressRenderer.java`, `core/src/main/java/io/github/dp3510/core/interfaces/LxTerminalProgressRendererInt.java` (only if block payload must cross the interface — prefer keeping `TerminalFooterLine` per session and letting the display assemble the block internally), new unit tests | CORE-01, CORE-03, CORE-04 | Display controller owns one real backend renderer, keeps ordered `sessionId → latest line/caption`, rebuilds capped `TerminalFooterBlock`, commits real footer when last session finalizes; per-session facade implements `LxTerminalProgressRendererInt` and routes frames. Caption policy: innermost session only. | `mvn -B -ntp -f core/pom.xml -Dtest='*TerminalProgressDisplay*,*NestedTerminalProgress*' test` |
| CORE-06 | Controller session registry + nesting | `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressController.java`, `core/src/test/java/io/github/dp3510/core/tools/progress/TerminalProgressControllerTest.java` | CORE-01, CORE-05 | Replace `activeProgress` with ordered registry + parent links; implicit parent = innermost non-final; explicit parent via new overloads (validate parent is a live session owned by this controller, else WARNING error); all sessions share the controller's display controller; `hasActiveProgress`/`fetchActiveState`/`fetchActiveStates` over registry; lazy removal of final sessions; keep id generation, name/description validation, `renderInitial` timing. | `mvn -B -ntp -f core/pom.xml -Dtest=TerminalProgressControllerTest test` |
| CORE-07 | Nested lifecycle, logging & regression tests | `core/src/test/java/io/github/dp3510/core/tools/progress/` (new `TerminalProgressNestingTest.java` or extend existing), `core/src/test/java/io/github/dp3510/core/terminal/tools/` | CORE-06 | Cover: parent live while child runs (block contains both rows), child completes → parent row remains and re-renders, last final → lease released; orphan child after parent completes; `advanceSteps`/`markInterrupted`/`completeFailed` per session; app `System.out.println` between frames still produces readable scrollback + redraw (footer controller test seam); headless resolver → Simple facade, no visible output, state still correct; blink threads exit when their session finalizes. | `mvn -B -ntp -f core/pom.xml -Dtest='TerminalProgress*Test' test` |
| CORE-08 | Docs & release notes | `docs/1.5.0/components/TerminalProgress.md`, `core/pom.xml` version bump decision | CORE-07 | Document nesting semantics (implicit/explicit parent, stack order, caption policy, row cap, interruption non-cascade, degraded modes). Version bump per repo convention (`-SNAPSHOT`, coordinate with `MainConfigurations.CORE_VERSION` if that constant tracks progress changes — check before bumping). | `mvn -B -ntp -f core/pom.xml clean verify` (full suite green) |

## 4. Risks / open questions

- **Visible-row cap**: unbounded nesting depth vs terminal height. Proposal: cap live
  rows (default 8) with `… +N more` collapse; needs user confirmation of cap value and
  whether collapsed ancestors still count for `fetchActiveStates` (yes — model keeps all,
  only display caps).
- **Behavior change — no more "already active" rejection**: plain second starters now nest
  instead of erroring. `TerminalProgressSupport`-style guards in MDC/QRE/FE currently
  *skip* bar creation when one is active; after this change those guards must be removed
  or inverted in consumer sections, or nested bars will still not appear. Confirm this is
  intended (it follows from "every observable action gets its own bar, always").
- **Interruption propagation**: should `markInterrupted`/`completeInterrupted` on a parent
  cascade to children (e.g. `$`-command abort killing the whole tree)? Current proposal:
  no cascade; `TerminalProgressCommandAdapter.interrupt()` only marks its own session.
  Needs a product decision; a cascade option could be added later without breaking the API.
- **Sibling/concurrent sessions**: two bars started from different threads with no active
  parent both become children of the innermost session — ordering becomes start-order,
  not true concurrency semantics. MDC's parallel day path shares one reporter today; if
  consumers ever run truly parallel bars, display order may interleave. Acceptable for
  this initiative; document.
- **Blink-thread fan-out**: N sessions = N blink daemon threads each triggering composite
  rebuilds (~2N redraws/sec worst case). Harmless but wasteful; possible follow-up: shared
  blink tick in the display controller. Not blocking.
- **Session-log interleaving**: live frames from N sessions interleave in
  `terminal-session.log` (sanitized `\r`→`\n`); ordering nondeterministic. Final lines stay
  deterministic. Confirm acceptable.
- **Caption policy**: only innermost caption shown; pre-terminal permanent captions of
  ancestors suppressed while descendants live — loses some scrollback context vs today.
  Alternative (all captions as scrollback lines pre-terminal) rejected to avoid spam;
  confirm.
- **`LxTerminalProgressRendererInt` purity**: facades mean `isLive()`/`fetchRendererName()`
  semantics per session need care (facade `isLive` = session non-final AND display live).
  Resolver `default` overload keeps external `LxTerminalProgressRendererResolverInt`
  implementations source-compatible — verify no ecosystem repo implements it (audit found
  only core + tests).
- **Core version bump**: decide whether this lands as minor (`1.5.1-beta-0x`) and whether
  `MainConfigurations.CORE_VERSION` must move in the same commit (style rule: bump both
  together).
