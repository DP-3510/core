# Response: centralized terminal input gate + output tap — LANDED

**Status:** IMPLEMENTED in `core:2.0.3-SNAPSHOT` (main-dev), consumed by
`ui-sdk:0.0.1-SNAPSHOT` terminal dock. Supersedes
`inbox/REQUEST-terminal-input-gate.md`.

## What landed

### Input gate (the requested seam)

- `io.github.dp3510.core.interfaces.terminal.LxTerminalInputGateInt` —
  public frontend-agnostic gate: `submitLine(String, LxTerminalFrontendInt)`.
  Frontends declare themselves (`LxTerminalFrontendInt` — id + display
  label); no app-specific coupling anywhere in Core.
- `io.github.dp3510.core.terminal.tools.TerminalInputGateModule` — the
  gate implementation. Submitted lines enter the SAME canonical
  pipeline as stdin bytes (`processTerminalInput` ordering preserved:
  interactive-command guard → command/secret input write → parse →
  routability → approval → chain execution). Pending lines are
  requeued honestly when the terminal thread is not ready — never
  dropped, never blocking the caller.
- `TerminalModule.fetchInputGate()` exposes the gate; ui-sdk's
  `UiTerminalBridge` is now a thin adapter over it (the hand-mirrored
  pipeline was deleted — session-capture, continuation accumulation,
  secret char[] lane and approval prompting all come for free because
  the bytes travel the real stdin path).

### Output tap (the second half of "terminal sync")

- `io.github.dp3510.core.interfaces.terminal.LxTerminalOutputObserverInt`
  + `TerminalOutputEvent` — byte-exact observation of everything the
  terminal emits (stdout AND stderr), sequence-numbered, with an
  honest `droppedBeforeThis` counter when the bounded queue overflows.
- `io.github.dp3510.core.terminal.tools.TerminalSessionTapModule` —
  singleton install/observer registry; taps the `LogOutputModule`
  pipeline so UI scrollbacks see identical bytes to the real terminal.
- Observers are non-blocking by contract; a slow observer drops with a
  counted gap, never stalls console output.

### Drive-by production fix (same area, found via live jstack)

- `InterruptibleInputStreamModule.available()` no longer calls
  `BufferedInputStream.available()`: its monitor is held by the pump's
  reader thread for the entire blocking native read, so the
  terminal thread parked forever — dead input, dead Ctrl+C, dead
  `$ terminate`. For `BufferedInputStream` sources the method now
  reports pump-ring bytes only (bounded under-report, never a hang).
  This was the root cause of "terminal doesn't work at all".

## Tests

`TerminalSessionTapModuleTest` (13) + `TerminalModuleTest` (55) green;
full core suite 2606 tests — only failures were the `CoreVersionTest`
version pin, updated to `2.0.3-SNAPSHOT`.
