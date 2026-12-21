# Review — pfb-01 / pfb-02 (progress-frontier-blink)

- Step ids: pfb-01 (implementation), pfb-02 (tests)
- Stage: EXECUTION / review round 1
- Date: 2026-12-14
- Verdict: **APPROVED**

## Evidence inspected

- `git diff` of the working tree in `/home/main/Projects/Repositories/own/sdks/core`:
  - `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgress.java` (+111)
  - `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressLineBuilder.java` (+17)
  - `core/src/test/java/io/github/dp3510/core/tools/progress/TerminalProgressLineBuilderTest.java` (+64)
  - `core/src/test/java/io/github/dp3510/core/tools/progress/TerminalProgressTest.java` (+43)
- Full reads of `TerminalProgress.java` (lines 1–945), `TerminalProgressLineBuilder.java` (full), `TerminalProgressController.java` (renderer/start path, lines 230–301), `TerminalProgressState.isFinal()` (line 76), `SimpleTerminalProgressRenderer.isLive()` (false), `InteractiveTerminalProgressRenderer.isLive()`, `PreTerminalProgressRenderer.isLive()`.
- Verification re-run by reviewer: `cd /home/main/Projects/Repositories/own/sdks/core && mvn -B -ntp -f core/pom.xml -q test -Dtest='TerminalProgress*Test'` → exit 0; surefire reports show 0 failures/errors across all matched suites (TerminalProgressLineBuilderTest 46, TerminalProgressTest 42, TerminalProgressControllerTest 19, TerminalProgressRunnerTest 11, TerminalProgressRendererBehaviorTest 8, TerminalProgressModuleWiringTest 3, TerminalProgressRendererResolverLifecycleTest 3, TerminalProgressCommandAdapterTest 13, plus PreTerminal/TransientProgress/Bootstrap/Starter suites all green).

## Findings

### Blocking

None.

### Verified correct

1. **Blink driver lifecycle** (`TerminalProgress.java:552-615`): started once under `STATE_LOCK` via `blinkDriverStarted` guard; thread is named (`terminal-progress-blink-<id>`), `setDaemon(true)` before `start()`; loop breaks on `InterruptedException`, `state == null || state.isFinal()`, and `!RENDERER.isLive()` — covers every `complete*()` path because `completeWithMode` swaps `this.state` to a final `TerminalProgressState` (`isFinal()` = status != RUNNING) before committing. `SimpleTerminalProgressRenderer.isLive()` is false so non-live renderers self-terminate on the first tick.
2. **No post-final live frame**: the blink tick captures `this.state` (volatile). If a `complete*()` lands between the `isFinal()` check and `renderAcceptedState`, the stale frame carries a lower `updateSequence` than the final state and is dropped by the `stateToRender.getUpdateSequence() < this.state.getUpdateSequence()` skip in `renderState` (line 777); if the final frame is already pending, the `!this.pendingRenderFinal` guard (line 793) drops the live frame, and the final-frame branch overwrites any pending live frame. Ordering is safe.
3. **RENDER_LOCK/pending interaction**: the tick skips rendering while `renderOperationActive || pendingFooterLine != null` under `RENDER_LOCK` (lines 599-602), so blink frames never queue behind in-flight renders; dedup via `lastRenderedColoredText` still works because the alternating `#`/`.` colored text always differs from the last rendered frame.
4. **Frontier cell logic** (`TerminalProgressLineBuilder.java:179-185`): `frontierCellActive = frontierCellFilled && filledCells < barWidth`; `filledText`/`emptyText` counts stay balanced (`filled+1`, `empty-1`), so total bar width, percent text, ETA suffix width math (`plainText.length() + etaSuffix.length() <= terminalWidth`), and padding are unaffected. Plain and colored paths share the same `filledText`/`emptyText`, so the frontier cell is consistent in both; colored frontier takes the segment color (YELLOW live / RED failure / GREEN n/a since COMPLETED is always 100%).
5. **`hasFrontierCell` equivalence** (`TerminalProgress.java:617-633`): `percentValue < 100` is exactly equivalent to `filledCells < barWidth` for positive bar widths under `RoundingMode.DOWN` — no divergence between the driver's gate and the builder's gate.
6. **Final-frame pinning**: `buildFooterLine(stateToBuild, finalFrame)` forces `frontierCellFilled = true` for final frames (line 543), `completeWithMode` passes `true` (line 474), and the fallback final-message line passes literal `true` (line 753) — steady `#` frontier on partial final bars in both plain and colored text, per plan.
7. **Backward compatibility**: the 2-arg `processing(state, terminalWidth)` overload delegates with `false`, so frontier is never active for existing callers; all pre-existing call sites and tests are unchanged in behavior.
8. **Style**: anonymous `Runnable` (no lambda), try/catch with `ProcessingResult` returns, `ProcessingResult<Boolean>` payloads, parameters one per line, 4-space indent, `catch` on new line, comments explain intent. Validators untouched.
9. **Tests**: deterministic — no real-time sleeps; phase coverage at builder level (on/off/empty-bar/full-bar/final-pin), plus `TerminalProgressTest` coverage of the final `#` pin through `commitFinal` and the `renderInitial` → update → complete lifecycle. The anonymous `TerminalProgressLineBuilder` stub correctly overrides the new 3-arg overload.

### Non-blocking observations

- `catch (Throwable t)` in `driveBlinkLoop` (line 612) is broader than the usual `catch (Exception e)`; it is a deliberate top-level thread guard and `ProcessingResult.error(LogStatus, String, Throwable)` supports it — acceptable, noted only.
- `startBlinkDriver` sets `blinkDriverStarted = true` before `blinkThread.start()`; if `start()` threw (e.g., thread limit), the flag would stay true and retry would be skipped. Practically unreachable; the start failure is logged as EXCEPTION and the bar still works without blink.
- The autonomous toggle/stop of the driver thread itself has no direct unit test (would require real-time waits); coverage is at builder level plus lifecycle smoke, consistent with the documented deviation and the no-sleeps test convention.
- Minor: double blank line at `TerminalProgress.java:634-635`.
- Blink driver only starts via `renderInitial()` (the controller path, `TerminalProgressController.java:256`). Direct `new TerminalProgress` + `updatePercent` usage without `renderInitial` renders live frames without blink — matches the documented deviation; production path always goes through the controller.

## Conclusion

All acceptance criteria for pfb-01/pfb-02 are satisfied: correct blink mechanism with safe lifecycle and locking, correct frontier cell rendering in plain and colored text, steady `#` on final frames, backward-compatible overload, DP-3510 style, deterministic tests, and independently re-verified green test run. **APPROVED.** pfb-03 (`mvn clean verify`) remains pending as the dedicated verify step.
