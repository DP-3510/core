# Section — progress-bar fix (NON-BREAKING): synced blink + triple default length

Author: planner-B. Status: DRAFT for critic loop.
Evidence: `research/core-terminal-inventory.md` §2.6 (blink threads, bar
length math, env knobs), §3 (sync implication), §4 (ambiguity note);
`research/prior-art-and-external.md` §2.7 (blink is Java-driven, not ANSI);
direct reads of `tools/progress/TerminalProgressModule.java` (938 lines),
`tools/progress/TerminalProgressLineBuilderModule.java`,
`tools/progress/TerminalProgressDisplayControllerModule.java`,
`modules/ProgressModule.java`,
`builders/env/modules/ProgressModuleBuilder.java`,
`terminal/tools/TerminalFooterLineValidator.java`.
NOTE: progress classes live under `core/src/main/java/io/github/dp3510/core/tools/progress/`
(consumer-facing `LxProgress*Int` in `interfaces/progress/`) — NOT under
`terminal/tools/progress/` as the mandate shorthand suggested.

This section is deliberately independent of the breaking contract work —
it can land first or in parallel (touches domains do not overlap).

## 1. Problem statement (evidence)

### 1.1 Blink phase drift

Every `TerminalProgressModule` session starts its OWN daemon blink thread
`"terminal-progress-blink-" + PROGRESS_ID` (`TerminalProgressModule.java:547-571`)
running `driveBlinkLoop` (`:591-630`): `Thread.sleep(resolveBlinkPeriodMillis())`,
flip `volatile boolean frontierCellFilled` (`:51`), `renderAcceptedState`.

With nested bars (root→leaf sessions under
`TerminalProgressControllerModule`/`TerminalProgressDisplayControllerModule`),
each session's thread started at a different time → phases drift → frontier
cells (`#`/`.` blink, `TerminalProgressLineBuilderModule:277-283`) flip
out of phase. The render coalescing (`RENDER_LOCK`, `:790-843`) is per-session
and unrelated to phase.

### 1.2 "Triple default progress bar length" — ambiguity resolution

Current length math (`TerminalProgressLineBuilderModule.java:269-272`):

```
effectiveWidth = clamp(terminalWidth - 1, MIN_LINE_WIDTH=71, MAX_LINE_WIDTH=120)
descriptionWidth = min(DESCRIPTION_MAX_LENGTH=48, effectiveWidth - 53 - 10)
barWidth       = effectiveWidth - FIXED_COLUMNS_OVERHEAD(53) - descriptionWidth
```

Env knobs (`ProgressModule.java:19-26`, builder `:103-110`):
`TERMINAL_PROGRESS_DEFAULT_WIDTH=80` (fallback assumed width),
`MIN_WIDTH=13`, `MIN_LINE_WIDTH=71`, `MAX_LINE_WIDTH=120`,
`NAME_MAX_LENGTH=24`, `DESCRIPTION_MAX_LENGTH=48`, `BLINK_PERIOD_MS=500`,
`MAX_VISIBLE_ROWS=8`.

Interpretation candidates and verdict:

| Candidate | Verdict |
|---|---|
| Triple the `#` glyph count directly (`barWidth × 3`) | REJECTED — plain text would exceed `effectiveWidth`/`terminalWidth`; `TerminalFooterLineValidator.validateWidth` (`:73-99`) requires `allocatedVisibleWidth <= terminalWidth`; wrap corruption. |
| Remove a `terminalWidth/3` cap | NO-OP — no `/3` cap exists in current code (research §2.6 noted a *prior plan* proposed it; it was never implemented or was superseded by `MAX_LINE_WIDTH=120`). |
| **Triple the default/effective width budget** (`DEFAULT_WIDTH` 80→240, `MAX_LINE_WIDTH` 120→360) | **CHOSEN — see below** |

**Chosen interpretation (ASSUMPTION A-prog-1, flagged for critic veto):**
"triple default progress bar length" = triple the assumed/effective width
budget so bars render ~3× longer by default, keeping env knobs authoritative:

- `TERMINAL_PROGRESS_DEFAULT_WIDTH`: 80 → **240** (fallback width used by
  `SimpleTerminalProgressRendererModule` and `resolveDefaultTerminalWidth()`
  when no probe exists — `TerminalProgressModule.java:71`,
  `TerminalProgressLineBuilderModule.java:37-49`).
- `TERMINAL_PROGRESS_MAX_LINE_WIDTH`: 120 → **360** (cap applied to probed
  widths — `LineBuilder:269`; on terminals wider than 120 cols, bars grow up
  to ~3×; on ≤120-col terminals nothing changes).
- `MIN_LINE_WIDTH=71` unchanged (floor, not a default).

Effect on a real 200-col terminal: today `effectiveWidth=120` →
`barWidth≈18`; after: `effectiveWidth=199` → `barWidth≈98` (~5×, bounded by
real width — "~3×" is the budget tripling, actual gain varies with terminal
width; on the 80-col default assumption: `effectiveWidth 79→239`? NO —
clamp is `min(max(w-1,71),360)`; for the DEFAULT_WIDTH=240 fallback path
`terminalWidth=240` → `effectiveWidth=239`, `barWidth≈178` vs today's 10 —
roughly triple-plus). Constants `DEFAULT_TERMINAL_WIDTH`/`MAX_LINE_WIDTH` in
`TerminalProgressLineBuilderModule:18,27` updated to match; `ProgressModule`
field defaults `:31-34` and builder parse defaults `:103-106` updated.
`MIN_LINE_LAYOUT_FLOOR` (`ProgressModuleBuilder:21-24` = 53+10+8=71) unchanged;
validation `maxLineWidth >= minLineWidth` still holds (360 ≥ 71).

**Why this is the most defensible reading**: the user's phrasing "triple
default progress bar length" most plausibly refers to the observed symptom —
bars look ~1/3 of what they could be (the 120-col `MAX_LINE_WIDTH` cap on
wide terminals, and the 80-col fallback assumption). Tripling the width
budget is the only interpretation that (a) respects `terminalWidth`
validation, (b) keeps every knob env-overridable, (c) matches "default"
(the knobs' defaults change, user overrides still win). If the user instead
meant "exactly 3× glyph count", that requires a layout redesign
(barWidth independent of effectiveWidth) — documented as rejected
alternative; critic/user may veto A-prog-1 at the gate.

Side effect to document: `SimpleTerminalProgressRendererModule` (non-terminal
output) will emit ~239-char padded lines instead of ~118 — acceptable
(log-file lines get longer); flagged for critics.

## 2. Design — shared blink clock

### 2.1 New class `TerminalProgressBlinkClockModule`

Package `io.github.dp3510.core.tools.progress` (same package as sessions —
package-private subscriber contract, no public API surface added).

Process-wide shared ticker, singleton via `static shared()` (same pattern as
`InterruptibleInputStreamModule.SHARED_STATES`,
`InterruptibleInputStreamModule.java:29` — process-singleton visual
infrastructure is precedented):

```java
final class TerminalProgressBlinkClockModule {
    interface BlinkSubscriber {           // package-private
        void onBlinkTick(boolean frontierCellFilled);
        boolean isBlinkSubscriberAlive(); // session final / renderer dead -> false
    }

    static TerminalProgressBlinkClockModule shared();
    void subscribe(String sessionId, BlinkSubscriber subscriber);  // starts ticker lazily
    void unsubscribe(String sessionId);                          // idempotent
    boolean fetchPhase();                                        // current blink phase
    // internals: synchronized LinkedHashMap<String,BlinkSubscriber> SUBSCRIBERS;
    // single daemon thread "terminal-progress-blink-clock";
    // tick: sleep(resolvePeriodMillis()) -> phase=!phase -> for each entry:
    //   if (!subscriber.isBlinkSubscriberAlive()) remove; else subscriber.onBlinkTick(phase)
    // exits when SUBSCRIBERS empty; next subscribe() restarts (epoch guard vs double-start)
}
```

- **Period**: resolved per tick via the same lazy `ProgressModule.
  TERMINAL_PROGRESS_BLINK_PERIOD_MS` lookup moved from
  `TerminalProgressModule.resolveBlinkPeriodMillis()` (`:577-589`) into the
  clock — env/module changes honored without restart; absent module → 500 ms
  (`BLINK_PERIOD_MILLIS` constant moves to the clock).
- **Phase read at frame build**: `buildFooterLine` (`:529-545`) replaces
  `this.frontierCellFilled` with
  `TerminalProgressBlinkClockModule.shared().fetchPhase()` — every session
  samples the SAME phase → all frontier cells in a composite
  `TerminalFooterBlock` flip together. Final frames keep the `'#'` pin
  (`finalFrame || phase`, `:538`).
- **Tick → render trigger**: `onBlinkTick` on `TerminalProgressModule` does
  exactly what `driveBlinkLoop`'s tail did (`:614-624`): skip while
  `RENDER_LOCK` busy/pending, skip when `!hasFrontierCell(state)`, skip when
  `state.isFinal()` or `!RENDERER.isLive()`; else
  `renderAcceptedState(currentState, false)`. `frontierCellFilled` field and
  `blinkDriverStarted` field DELETED; `startBlinkDriver()`/`driveBlinkLoop()`/
  `resolveBlinkPeriodMillis()` DELETED from `TerminalProgressModule`.
- **Lifecycle**: subscribe in `renderInitial()` (`:407-421`, replacing
  `startBlinkDriver()`); unsubscribe when the final frame commits
  (`completeWithMode` after `finalRenderCommitted`, `:779-843` path) and in
  `deactivateLiveFrameSafely`. `isBlinkSubscriberAlive()` returns
  `!state.isFinal() && RENDERER != null && RENDERER.isLive()` — dead sessions
  are also reaped by the clock each tick (belt & suspenders; unsubscribe is
  the primary path).
- **Threading invariants preserved**: one ticker total (vs N today);
  `STATE_LOCK`/`RENDER_LOCK` discipline unchanged; no `ProcessingResult`
  inside locks; tick callback does NOT hold the clock's monitor while calling
  subscribers (collect-then-callback or CopyOnWriteArrayList snapshot —
  subscribers may call back into progress rendering which never touches the
  clock monitor, but snapshot iteration is simplest and safest); daemon
  thread; interrupt → clean exit.
- **Non-interactive renderers**: `SimpleTerminalProgressRendererModule`
  sessions subscribe too but `isLive()` is false → ticks skip rendering;
  harmless. `PreTerminalProgressRendererModule` (FooterAwareOutputStream)
  sessions DO blink today via their own threads → they get synced phase for
  free.

### 2.2 Classes changed

| File | Change |
|---|---|
| `tools/progress/TerminalProgressBlinkClockModule.java` | NEW (~120 lines) |
| `tools/progress/TerminalProgressModule.java` | delete blink driver (~85 lines), subscribe/unsubscribe, phase read in `buildFooterLine` |
| `tools/progress/TerminalProgressLineBuilderModule.java` | constants `DEFAULT_TERMINAL_WIDTH` 80→240, `MAX_LINE_WIDTH` 120→360 |
| `modules/ProgressModule.java` | field defaults for the two knobs |
| `builders/env/modules/ProgressModuleBuilder.java` | parse defaults `:103-106` for the two knobs |
| `docs/2.0.0/arguments/progress/TERMINAL_PROGRESS_DEFAULT_WIDTH.md`, `..._MAX_LINE_WIDTH.md` | new defaults + rationale |

Alternative considered and rejected: ticker owned by
`TerminalProgressControllerModule` (it tracks `SESSIONS`) — rejected because
blink is a RENDER concern shared by all renderer types and the display
controller only sees pushed frames; a static clock matches the
`InterruptibleInputStreamModule.SHARED_STATES` precedent and covers
controller-less session creation paths.

## 3. Env/config consistency (protocol §7 + §11)

- No NEW env vars — reuses `TERMINAL_PROGRESS_BLINK_PERIOD_MS`,
  `TERMINAL_PROGRESS_DEFAULT_WIDTH`, `TERMINAL_PROGRESS_MAX_LINE_WIDTH`.
- `$ term-stats` (owned by planner-A `config-01`) prints effective values —
  automatically reflects new defaults.
- Docs: the two changed-default argument pages + `docs/2.0.0/terminal/README.md`
  progress section note "bars may render up to ~360 cols on wide terminals".
- `ProgressModuleBuilderTest`/`ProgressModuleWiringTest` assertions on
  defaults MUST be updated (see verification-publication-docs.md).

## 4. Steps

### Step prog-01 — Shared blink clock + session rewiring
- id: prog-01
- stage: implementation
- title: TerminalProgressBlinkClockModule + TerminalProgressModule blink rewire
- goal: §2.1-2.2 — single ticker, shared phase, per-session render triggers, lifecycle subscribe/unsubscribe; per-session blink threads eliminated.
- depends_on: [] (fully independent of contract/engine/editor work)
- touches: [tools/progress/TerminalProgressBlinkClockModule.java (new), tools/progress/TerminalProgressModule.java]
- inputs: [sections/progress-bar-fix.md §2, TerminalProgressModule.java:24,51-52,407-421,529-545,547-630,779-843]
- outputs: [clock module + rewired session]
- acceptance:
  - No `terminal-progress-blink-<id>` threads remain (thread-dump assertion authored in prog-03, runs at test-05). INSPECTION-based until test-05 (ruling C3-B2 — progress classes compile independently but the consolidated mvn gate is test-05).
  - Two concurrent sessions flip frontier cells in the SAME tick (deterministic test: inject clock, assert both frames share phase).
  - Blink period still honors `TERMINAL_PROGRESS_BLINK_PERIOD_MS`.
  - Final frames pin `#`; dead sessions unsubscribed (no leak — subscriber map empties).
- size: one class group (1 new + 1 reworked)

### Step prog-02 — Width-budget defaults tripling
- id: prog-02
- stage: implementation
- title: DEFAULT_TERMINAL_WIDTH 80→240, MAX_LINE_WIDTH 120→360 across constant/module/builder
- goal: §1.2 chosen interpretation — three coordinated default changes + comment rationale.
- depends_on: [] (independent; can land before/parallel to prog-01 — different files except none overlap: prog-01 touches TerminalProgressModule+new file; prog-02 touches LineBuilder constants + ProgressModule + Builder — DISJOINT, same wave OK)
- touches: [tools/progress/TerminalProgressLineBuilderModule.java (constants only), modules/ProgressModule.java, builders/env/modules/ProgressModuleBuilder.java]
- inputs: [sections/progress-bar-fix.md §1.2]
- outputs: [new defaults]
- acceptance:
  - Default-build inspection: progress line renders up to ~239 cols on the fallback path and ~199 on a probed 200-col terminal; `barWidth` roughly triples vs before on wide terminals.
  - `ProgressModuleBuilder` still rejects `MAX_LINE_WIDTH < MIN_LINE_WIDTH`; env overrides unchanged behavior.
  - mvn gates deferred to test-05 (ruling C3-B2).
- size: one concern (constant defaults in 3 files)

### Step prog-03 — Progress tests rewrite + blink-sync test
- id: prog-03
- stage: tests
- title: Update progress test suite for clock + new defaults
- goal: `TerminalProgressModuleTest` blink-driver tests rewritten against clock (no per-session thread assertions); NEW shared-phase test (two sessions same tick); width-math tests updated for new defaults; `TerminalProgressNestingTest`/`NestedTerminalProgressSessionRendererModuleTest`/`TerminalProgressDisplayControllerModuleTest` verified green.
- depends_on: [prog-01, prog-02]
- touches: [core/src/test/java/io/github/dp3510/core/tools/progress/*, core/src/test/java/io/github/dp3510/core/builders/env/modules/ProgressModuleBuilderTest.java, core/src/test/java/io/github/dp3510/core/builders/env/modules/ModulesIsCustomFlagTest.java, core/src/test/java/io/github/dp3510/core/TerminalProgressModuleWiringTest.java, core/src/test/java/io/github/dp3510/core/CoreStarterModuleProgressTest.java] (critic round-3 C3r2-3 + C3r3-B3: the bare `tools/progress/*` glob missed the builder test, the is-custom flag test asserting `TERMINAL_PROGRESS_DEFAULT_WIDTH == 80`, and the two core-root wiring tests — all now explicit)
- inputs: [sections/progress-bar-fix.md, existing 11 progress test files + the 3 out-of-package files above]
- outputs: [updated/new tests]
- acceptance: progress test suite green — executed at test-05 via `mvn -f core/pom.xml test -Dtest='TerminalProgress*,Nested*,PreTerminal*,Transient*,Simple*,ProgressModule*,CoreStarterModuleProgressTest'` (exact invocation finalized at test-05; this step authors the tests). Stale-default assertion checks REQUIRED (critic round-3): `ProgressModuleBuilderTest` updated for 80→240/120→360 defaults; `CoreStarterModuleProgressTest` + `TerminalProgressModuleWiringTest` verified against new width math; any test asserting old `DEFAULT_WIDTH=80`/`MAX_LINE_WIDTH=120` or per-session blink threads is rewritten, none left stale.
- size: one test class group

## 5. Open questions / assumptions (progress)

- **A-prog-1 (FLAGGED FOR VETO)**: "triple default progress bar length" interpreted as tripling the width BUDGET defaults (`DEFAULT_WIDTH` 80→240, `MAX_LINE_WIDTH` 120→360), not 3× glyph count. Rationale §1.2. If vetoed, fallback = add explicit `TERMINAL_PROGRESS_BAR_WIDTH` knob — requires layout redesign, would need re-plan.
- **A-prog-2**: shared clock is process-wide static (precedent: `InterruptibleInputStreamModule.SHARED_STATES`); alternative controller-owned ticker rejected (§2.2).
- **Q-prog-1**: should `MIN_LINE_WIDTH` also rise (71 stays — it's a degenerate-layout floor, not a default)? Assumed yes-stays.
- **Risk R-prog-1**: ~239-char lines in non-terminal (Simple renderer / log) output — cosmetic, documented.
- **Risk R-prog-2**: clock snapshot-iteration vs subscriber mutation — spec requires snapshot or CopyOnWriteArrayList; implementer must not hold clock monitor during callbacks.
- **Concurrency invariant (protocol §3)**: shared mutable blink phase is a single volatile boolean written by ONE thread — race-free by construction; subscriber map under one monitor; no check-then-act on security decisions. jcstress not required (single-writer volatile), but the shared-phase test is mandatory.
