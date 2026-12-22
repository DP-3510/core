# Review — prog-02 (implementation, round 1)

- Step: `prog-02` — Width-budget defaults tripling (A-prog-1)
- Stage: implementation
- Review round: 1
- Date: 2026-12-22
- Reviewer: independent reviewer subagent
- Verdict: **APPROVED**

## Evidence inspected

Actual diff (`git diff`) of the three declared touch files:

1. `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressLineBuilderModule.java`
   - `DEFAULT_TERMINAL_WIDTH` 80 → 240 (line 22), `MAX_LINE_WIDTH` 120 → 360
     (line 31). Rationale comment added (lines 18-21). All other constants
     unchanged: `PROGRESS_NAME_MAX_LENGTH=24`, `PROGRESS_DESCRIPTION_MAX_LENGTH=48`,
     `PROGRESS_PERCENT_WIDTH=13`, `PROGRESS_ETA_WIDTH=9`,
     `FIXED_COLUMNS_OVERHEAD=53`, `MIN_BAR_WIDTH=10`,
     `MIN_DESCRIPTION_WIDTH=8`, `MIN_LINE_WIDTH=71`, `WRAP_SAFETY_MARGIN=1`,
     `MIN_TERMINAL_WIDTH=13`.
2. `core/src/main/java/io/github/dp3510/core/modules/ProgressModule.java`
   - No-arg ctor defaults `TERMINAL_PROGRESS_DEFAULT_WIDTH` 80 → 240
     (line 33), `TERMINAL_PROGRESS_MAX_LINE_WIDTH` 120 → 360 (line 36).
     `MIN_WIDTH=13`, `MIN_LINE_WIDTH=71`, `NAME_MAX_LENGTH=24`,
     `DESCRIPTION_MAX_LENGTH=48`, `BLINK_PERIOD_MS=500`,
     `MAX_VISIBLE_ROWS=8` unchanged. Full 8-arg ctor and public field
     signatures untouched.
3. `core/src/main/java/io/github/dp3510/core/builders/env/modules/ProgressModuleBuilder.java`
   - `parseInt("TERMINAL_PROGRESS_DEFAULT_WIDTH", 240)` (line 105),
     `parseInt("TERMINAL_PROGRESS_MAX_LINE_WIDTH", 360)` (line 108).
     All other parse defaults unchanged (13/71/24/48/500/8). Validation
     block (`validateInputArgs`, lines 40-91) untouched.

Commands run by reviewer:

- `git diff` on the three files — inspected in full (only defaults +
  comments changed; no signature/API changes).
- `grep -rn '\b(80|120)\b'` over `tools/progress/`, `terminal/`,
  `modules/ProgressModule.java`, `builders/env/` — remaining literal
  hits: `ConsoleControllerModule.java:62,81` (console fallback width,
  see observations) and the new rationale comment itself. No other
  progress-related default sites exist.
- `grep` for `DEFAULT_TERMINAL_WIDTH|MAX_LINE_WIDTH|MIN_LINE_WIDTH|
  DEFAULT_WIDTH` across `core/src/main/java` — all consumers resolve
  through `resolveDefaultTerminalWidth()`/`resolveMaxLineWidth()`/
  `resolveMinLineWidth()` which prefer the latched `ProgressModule`
  values and fall back to the (now updated) constants. No duplicated
  hardcoded 80/120 in the progress path.
- `mvn -q compile -DskipTests` (reviewer-run): FAILS with ~200 errors —
  ALL are the expected mid-rework breakage from contract-01
  (`LxCommandInt` signature change, deleted
  `LxInterruptibleCommandInt`/`LxNonInteractiveCommandInt`,
  `TerminalProgressCommandAdapter` engine-04b known break). Zero errors
  in `ProgressModule.java`, `ProgressModuleBuilder.java`, or
  `TerminalProgressLineBuilderModule.java`. Per ruling C3-B2 the
  consolidated mvn gate is test-05; inspection-based acceptance applies.
- `git status core/src/test` — no test files modified; stale-default
  assertions (`ProgressModuleBuilderTest`, `ModulesIsCustomFlagTest`
  `== 80`, wiring tests) correctly left for prog-03.

## Acceptance criteria check (progress-bar-fix.md §4, prog-02)

- ✅ Three coordinated default changes landed exactly as specified
  (constants + module no-arg ctor + builder parse defaults).
- ✅ `MIN_LINE_WIDTH=71` and `MIN_LINE_LAYOUT_FLOOR` (=53+10+8=71)
  unchanged; `MIN_WIDTH=13` and all other knobs unchanged.
- ✅ Validation coherence: defaults satisfy every `validateInputArgs`
  rule (`defaultWidth 240 ≥ 1`, `minLineWidth 71 ≥ floor 71`,
  `maxLineWidth 360 ≥ minLineWidth 71`); env-override rejection paths
  (`maxLineWidth < minLineWidth`, `minLineWidth < floor`) unchanged.
- ✅ Env knobs stay authoritative: `parseInt(env, newDefault)` semantics
  untouched — a set env var still wins; `resolve*()` methods prefer
  module values over constants. No env-var name or override path changed.
- ✅ NON-BREAKING: value-only changes + comments; no public signature,
  field, or API modification. `ProgressModule` ctor signatures intact.
- ✅ Width math sanity (inspection): probed 200-col terminal →
  `effectiveWidth = min(max(199,71),360) = 199`, `barWidth =
  199-53-48 = 98` vs previous ~19 (~5×, matching spec's own estimate);
  fallback path `DEFAULT_TERMINAL_WIDTH=240` → `effectiveWidth=239`,
  `barWidth≈138` vs previous ~10. Clamp bounds hold; `lineWidth ≤
  effectiveWidth ≤ maxLineWidth` invariant preserved.
- ✅ Stale test updates correctly deferred to prog-03 (its declared
  touches now include `ProgressModuleBuilderTest`,
  `ModulesIsCustomFlagTest`, `TerminalProgressModuleWiringTest`,
  `CoreStarterModuleProgressTest`).
- ✅ No scope creep: diff is confined to the three declared touch files
  for this step (other dirty files belong to contract-01/prog-01).

## Findings

No blocking findings.

## Non-blocking observations

1. **`ConsoleControllerModule.java:62,81` still defaults the console
   fallback width to `80`** (`this(..., 80)` and `terminalWidth < 1 ? 80`).
   This is the interactive-console probe-failure fallback, NOT the
   progress width budget — it is outside prog-02's declared touches and
   the spec never listed it. Effect: on a console where the stty width
   probe fails, interactive progress still assumes 80 cols (narrower,
   safe direction — lines validate against the same 80). Worth a
   follow-up note for docs-01/02 or a future step if the "triple default
   width" intent is meant to cover console fallback too. Not a defect
   of this step.
2. **Docs still document old defaults**: `docs/2.0.0/arguments/progress/
   README.md:22,25`, `TERMINAL_PROGRESS_DEFAULT_WIDTH.md:21,30`,
   `TERMINAL_PROGRESS_MAX_LINE_WIDTH.md:21,28`, and the
   `docs/reference/configuration/variables/progress/*` mirrors still say
   80/120. Spec §2.2 lists these pages as changed, but prog-02's
   `touches` correctly excludes docs — ownership sits with docs-01/02.
   Flagging so the docs steps do not miss the `docs/reference/`
   duplicates (verify against the ~40-file docs touches list at the
   docs gate).
3. **Implementer report inaccuracy (minor)**: the report claims
   `mvn compile` exit 0; reviewer-run `mvn compile` fails with ~200
   errors. The implementer's run was almost certainly incremental
   (only prog-02's changed files recompiled cleanly); the tree-wide
   compile is expected-broken mid-rework per C3-B2. prog-02's own files
   produce zero compile errors. Acceptance is inspection-based, so this
   does not affect the verdict — noted for evidence-log accuracy.
4. **Accepted plan risk (already adjudicated)**: the 240 fallback makes
   `SimpleTerminalProgressRendererModule`/`PreTerminalProgressRendererModule`
   emit up-to-239-col lines when no probe succeeds (spec R-prog-1,
   documented side effect). `TerminalFooterLineValidator` still bounds
   lines to the renderer's declared width, so no validation bypass.

## Re-review requirement

None — no fixes requested. Step may proceed to prog-03 (tests) which
depends on prog-01 + prog-02.
