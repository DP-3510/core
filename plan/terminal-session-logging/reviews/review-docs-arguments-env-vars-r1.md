# Review — docs-arguments-env-vars (round 1)

- Step id: `docs-arguments-env-vars`
- Stage: docs
- Review round: 1
- Date: 2026-12-12
- Verdict: **APPROVED** (REVIEWED-ACCEPTED)

## Evidence inspected

- `docs/1.5.0/arguments/file-logging/FILE_LOGGING_TERMINAL_CAPTURE.md` (new, 74 lines).
- `docs/1.5.0/arguments/file-logging/FILE_LOGGING_TERMINAL_SESSION_FILE_NAME.md` (new, 68 lines).
- `docs/1.5.0/arguments/README.md` lines 91-92 — both rows present after `FILE_LOGGING_EXCEPTION_OUT_PUT` (line 90), in `| Variable | Default | File |` format.
- Format reference: `docs/1.5.0/arguments/file-logging/FILE_LOGGING_ALL_IN_ONE_FILE_NAME.md` — identical section skeleton (Name / Type / Category / Required when / Default / Purpose / Example / Used by / Stored in / Related variables).
- Implementation cross-check (REVIEWED-ACCEPTED step):
  - `core/src/main/java/io/github/dp3510/core/configs/FileLoggingConfigurations.java:33-34` — no-arg defaults `true` / `"terminal-session.log"`.
  - `core/src/main/java/io/github/dp3510/core/builders/env/configurations/FileLoggingConfigurationsBuilder.java:84-85` — `parseBoolean(..., true)` / `parseString(..., "terminal-session.log")`; `:51-59` session-name validity + `must differ from FILE_LOGGING_ALL_IN_ONE_FILE_NAME`; `:64-77` shared `isValidFileName` (non-empty, no `/` `\`, not `.`/`..`).
- Normative spec: `plan/terminal-session-logging/sections/terminal-session-capture.md` §3 (`startWithResult`/`stopInternal` wiring), §4 (env surface), §5 (verbatim secrets decision), §8 (security notes).

## Findings

None blocking.

Non-blocking observations:

1. The "Used by" tables cite `FileLoggingController.startWithResult()`/`stopInternal()` installing `TerminalSessionCaptureController`, but the wiring is not yet in the code (grep shows `TerminalSessionCaptureController` referenced only by itself). This is accurate to the approved plan §3 and owned by the pending `file-logging-lifecycle-wiring` / `terminal-io-capture-hooks` steps; the docs step's `depends_on` is only `file-logging-config-surface`, so documenting the contract ahead of wiring is per plan, not a defect.
2. `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME.md` adds the collision-rejection rule beyond the ALL_IN_ONE page's text — this matches builder lines 56-59 and plan §4 exactly.

## Verification evidence (reviewer-produced)

- Read all four doc files and both implementation files in full; `grep -n 'FILE_LOGGING' docs/1.5.0/arguments/README.md` → rows at lines 91-92 with correct defaults.
- Cross-checked every factual claim in the new pages against builder/configs/plan §3-§5-§8: defaults, ANSI-stripped mirror, `[user-input:<kind>]` format, best-effort failure policy, verbatim-secrets warning with `=false` opt-out, `$ rebuild-conf` lifecycle restart, file-name rules, and collision rejection — all accurate.
- No verification commands beyond file reads/greps were needed for a docs-only step.

## Re-review required?

No. Step may proceed to publication queue.
