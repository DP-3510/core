# Request: centralized terminal input gate (public seam)

**Status:** REQUEST — description only, do NOT implement yet.
**Requested by:** user, 2026-12-24, during ui-designer A3 work.
**Consumer affected today:** `apps/ui-designer` terminal dock
(`UiDesignerTerminalBridge` mirrors the private pipeline over public
seams as an interim measure).

## Problem

`TerminalModule.processTerminalInput` is **private** and is the single
canonical path for terminal input: interactive-command guard →
`writeCommandInput`/`writeSecretCommandInput` (masked secret lane,
consume-and-destroy marker) → `fetchCommandLineParser().parse` →
routability → `fetchApprovalController().approveChain` →
`fetchChainExecutor().execute`.

Any non-stdin frontend (UI terminal dock, IDE integration, remote
control, test harnesses) currently must **mirror this pipeline by
hand** over public seams. The ui-designer bridge already demonstrates
the cost: it had to replicate ordering, secret-lane semantics, and
approval fallback — and still diverges where seams are private
(session-capture writes, continuation accumulation, approval prompt
surfacing on the originating frontend).

## Requested change

Expose a **public, frontend-agnostic input gate** on Core's terminal
surface, e.g.:

```java
// sketch — exact shape TBD by Core maintainers
public interface LxTerminalInputGateInt {
    ProcessingResult<Boolean> submitLine(String line, TerminalInputSource source);
}
```

Requirements the gate must preserve (all currently inside the private
method and easy to get subtly wrong):

1. Interactive-command guard BEFORE parsing (`$`-prefix vs argument
   lines).
2. Secret lane: `isSecretInputExpected()` → `writeSecretCommandInput`
   + `consumeSecretInputExpected()` semantics — the pending marker
   must clear for ALL frontends, not just the submitting one.
3. Real parser → routability → approval chain → executor, same order
   and same null-approvals fallback as `processTerminalInput`.
4. Session-capture writes (`recordSessionInput`) and continuation
   accumulation should be part of the gate so no frontend diverges.
5. Frontend attribution: the gate should know which frontend submitted
   (stdin / ui-dock / future) so output and approval prompts can be
   routed back to the origin — or honestly broadcast.
6. Thread-safety: gate must be safe for concurrent submission from
   multiple frontend lanes (today stdin is single-lane; UI dock adds a
   second producer).

## Interim state (until implemented)

`ui-designer` ships `UiDesignerTerminalBridge` +
`UiDesignerTerminalDock` mirroring the pipeline over public seams
(`fetchCommandLineParser`, `fetchApprovalController`,
`fetchChainExecutor`, `isSecretInputExpected`,
`writeSecretCommandInput`). Documented divergences: no
session-capture writes, no continuation accumulation, approval prompts
surface on console only. When the Core gate lands, the bridge should
be replaced by a thin adapter onto it.

## Acceptance (for the future implementation)

- One public entry point all frontends use; `processTerminalInput`
  becomes a stdin adapter over the gate.
- Secret answers behave identically from every frontend (masked lane,
  marker cleared globally).
- Existing terminal behavior byte-identical for stdin users.
- Tests cover: secret lane from non-stdin frontend, concurrent
  submission ordering, approval routing.
