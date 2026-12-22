# review-impl-a.md — IMPL-A (W1-A) terminal hardening, review round 1

**Step:** IMPL-A / W1-A — terminal session-capture secret masking (SEC-A1/A2/A3,
SEC-B2/B3 edges), conc-L1/L2/L3/L6/L8, conc-M1/M2/M5 (S1 command-thread cap),
S4/API-M5 BC break (`fetchInteractiveInput` default true→false).
**Date:** 2026-12-22
**Verdict (round 1): CHANGES_REQUESTED → Verdict (round 2, re-review): APPROVED**

## Round-2 re-review (2026-12-22) — APPROVED

Both round-1 blockers verified fixed by direct inspection:

- **B1 fixed:** `TerminalConcurrencyGateModule.releaseCommandPermit()`
  (lines ~97-110) is now a CAS `while(true)` loop mirroring
  `tryAcquireCommandPermit` — no lambda (grep for `->` in the file is
  empty). Correctness verified: `current <= 0` early-returns (unbalanced
  release is a no-op, counter can never go negative); CAS guarantees no
  lost update under concurrent acquire/release.
- **B2 fixed:** the `ApprovalAnswerCaptureInt` seam
  (`TerminalModule.java:195-208`) now calls
  `recordSessionInput(sanitizeCaptureText(maskedAnswerLine), …)` —
  approval answers get spec-mask + SecretScrubber + the sensitive
  dash-flag value layer, matching the other three capture kinds.
  New regression test `testApprovalAnswerWithSpecUndeclaredSensitiveFlagIsMasked`
  (TerminalModuleTest.java:1025-1117) proves `--password s3cr3t-flag`
  with a spec-undeclared flag is masked to `--password ***` in the
  capture while the command still receives raw input.

**Verification evidence (produced by this reviewer, round 2):**
`cd core && mvn -q test -Dtest='*Terminal*,*MetaFlag*,*Command*,*Input*,*Chain*,*Approval*,*Concurrency*'`
— BUILD SUCCESS (exit 0). Surefire reports fresh from this run: **102
report files, 998 tests, 0 failures, 0 errors, 0 skipped**. The earlier
IMPL-B `AsyncFileLogSinkModuleTest` compile blocker is resolved (testCompile
now passes). The previously reported IMPL-C stats-command test failures
are resolved: `SecurityStatsCommandTest` 3/3 and
`RootProtectionStatsCommandTest` 3/3 green — IMPL-C scope, now passing.

No new findings. All round-1 non-blocking observations stand as noted
(heuristic-masking residual limits, claim→start window interrupt
visibility, theoretical Error-path permit leak, deferred formal
configurations field for TERMINAL_MAX_CONCURRENT_COMMANDS).

---

## Round-1 record (superseded — kept for audit trail)

## Evidence inspected

- `git diff` of `terminal/**` (TerminalModule, TerminalCommandControllerModule,
  TerminalChainExecutorModule, TerminalApprovalControllerModule,
  TerminalCommandLineParserModule, CommandInputStreamModule,
  TerminalProgressCommandAdapter, ~30 available_commands files) +
  `interfaces/commands/LxCommandInt.java`; untracked new files read in full:
  `terminal/engine/TerminalConcurrencyGateModule.java`,
  `TerminalConcurrencyGateModuleTest.java`.
- `plan/core-audit/reviews/audit-security.md`, `audit-concurrency.md`,
  `plan/release-2.0.0/STATUS.md`, `PLAN.md`.
- Every `recordSessionInput` call site traced (TerminalModule.java:830,838,858,
  884,898 + approval seam :195-202 — the ONLY funnel into
  `FileLoggingControllerModule.recordTerminalSessionInput`, verified by grep).
- `Output.isSensitiveName` (Output.java:497-542) and `SecretScrubber.scrub`
  (tools/security/SecretScrubber.java:66-82) semantics verified.
- `maskSensitiveValuesInAnswer` (TerminalApprovalControllerModule.java:609-705)
  read in full to confirm it only masks the pending command's spec-declared
  sensitive flags.
- S4 cross-check: `grep fetchInteractiveInput` across all 33 `LxCommandInt`
  implementers — exactly 4 `return true` (LogsAuditCommand:151-153 [new this
  diff], EnvVarInspectCommand:179-181 and EditEnvironmentVariableCommand:239-241
  [pre-existing explicit overrides at HEAD, verified via `git show HEAD:`],
  TerminalProgressCommandAdapter:295-300 [new]); all other built-ins explicit
  `false` or rely on the new default. The 3 stdin-reading commands
  (LogsAudit/EnvVarInspect/EditEnvironmentVariable, found via
  getScanner/nextLine grep) are all covered. New sec-wave stats commands
  (SecurityStats/RootProtectionStats/FileLoggingStats) declare explicit false.
- Concurrency gate: acquire/release pairing traced on all paths —
  chain executor acquire→thread-start→`runChainSafely` finally release;
  pre-start RuntimeException catch releases; command controller acquire→
  claim/deny/start-failure/safety-net all release or transfer to
  `executeCommand` finally. Shared counter between chain+command threads is
  non-blocking CAS — no deadlock possible; chain segment dispatch acquires its
  own permit via `startCommand` (fail-fast, never waits).
- COMMAND_LOCK restructure verified: slot claim is pure field writes;
  `COMMAND_INPUT_STREAM.clear()` + `ModuleManager.setScanner()` now outside the
  monitor before `Thread.start()` (happens-before edge documented); clear in
  `executeCommand` finally runs BEFORE slot release (can't wipe next command's
  lines — next command does its own pre-start clear). INPUT_LOCK in
  CommandInputStreamModule.writeLine now only does queue mutation + notify;
  ProcessingResult built after release. No missed shared state found under
  COMMAND_LOCK (only the three `activeInputCommand*` fields + tracker
  registration, which was already the design).
- L6 bound verified: `appendContinuationFragment` caps 64 fragments /
  16384 chars; overflow drops pending with WARNING log + console message and
  re-seeds with current fragment — fail-safe, declared policy.
- Parser scrub coverage: token-cap `describe()`, invalid command name, and
  unexpected bare token all `SecretScrubber.scrub`'d.
- Verification run (evidence produced by THIS reviewer): `mvn -q compile -o`
  clean; full `mvn test` BLOCKED by IMPL-B's in-flight
  `AsyncFileLogSinkModuleTest.java:662` unchecked-cast -Werror failure
  (out of IMPL-A scope — flagged to orchestrator). Workaround: compiled all
  254 test sources minus that file with javac (clean) and ran the scoped
  suite via JUnit Platform Launcher: **749 tests, 0 failures** across all
  *Terminal*/*MetaFlag*/*Command*/*Input*/*Chain*/*Approval*/*Concurrency*
  classes, including TerminalConcurrencyGateModuleTest (5), the 3 new
  TerminalModuleTest capture tests, and +2 approval-controller tests.
- Diff scope: all IMPL-A changes inside `terminal/**`,
  `interfaces/commands/LxCommandInt.java`, and the four named test files.
  `CommandSetterModuleTest` 29→32 + new stats-command assertions belong to the
  sec-wave (IMPL agent) additions — shared file, consistent. No out-of-scope
  edits found in IMPL-A's claimed domain.

## Blocking findings

### B1 — Lambda in new production code (style rule violation)
`terminal/engine/TerminalConcurrencyGateModule.java:99`:
`IN_FLIGHT.updateAndGet(current -> current > 0 ? current - 1 : 0);`
DP-3510 style (protocol Appendix A): "Production code must not use: …
lambdas". The file is new — fix with a CAS while-loop or synchronized
decrement, no `IntUnaryOperator`.

### B2 — `approval-answer` capture misses the flag-value masking layer; a
sensitive `--flag value` answer can still persist unmasked
The step's own contract (TerminalModule.java:985-993 javadoc) states NO
capture kind may persist an unmasked secret and claims
`sanitizeCaptureText`/`maskSensitiveFlagValues` coverage on ALL kinds — but
the approval seam (`TerminalModule.java:195-202`) receives only
`SecretScrubber.scrub(maskSensitiveValuesInAnswer(answer, docs))`
(TerminalApprovalControllerModule.java:386). `maskSensitiveValuesInAnswer`
masks ONLY flags resolving to the pending command's spec-declared sensitive
args; with unresolvable docs (SEC-B3 degradation) or a `--change-args` patch
naming a sensitive flag that isn't in the pending spec, `--password s3cr3t`
(space-separated form, no `=`/`:`) survives `SecretScrubber` (which needs a
key+separator) and is persisted verbatim as `approval-answer`. The other
three kinds all get `maskSensitiveFlagValues`, whose whole purpose is this
unresolvable-spec gap. Fix: route the `ApprovalAnswerCaptureInt` seam through
`TerminalModule.sanitizeCaptureText` (it is an anonymous class inside
TerminalModule and can call the private static directly), or apply the flag
mask in the controller before capture. Add a test: approval answer
`--password s3cr3t` with unresolvable docs must not reach
terminal-session.log.

## Non-blocking observations

- Parser error echoes `flagToken` raw in "Unknown argument […]" /
  "Missing value for argument […]" (TerminalCommandLineParserModule.java:489,
  500). `flagToken` is split at `=` so it cannot carry an inline value, but a
  secret typed in flag position echoes verbatim; consistent with the
  heuristic limits already accepted (SEC-B1 class). Optional hardening.
- Positional secrets and short flags (`-p value`) on invalid/unroutable lines
  remain unmasked — inherent limit of name-heuristic redaction; same class as
  SEC-B1, documented in code comments.
- `interruptActiveCommand`/`waitForActiveCommand` during the claim→start
  window see `isAlive()==false` and report "no active command" — microsecond
  window, benign; slot-claimed semantics for input routing are correct.
- Permit could leak only on an `Error` (not `RuntimeException`) thrown
  between acquire and `Thread.start()` in either executor — theoretical;
  Errors there are already catastrophic.
- `TERMINAL_MAX_CONCURRENT_COMMANDS` is env-resolved live but has no formal
  `TerminalConfigurationsModule` field (documented deviation; agent-C config
  wave may supersede). Stats command prints effective value + in-flight
  count (TerminalStatsCommand.java:98-102) — verified.
- `fetchLastSegmentOutcomes` snapshot + single-thread javadoc adequately
  addresses conc-L3 within the documented contract.
- IMPL-B's `AsyncFileLogSinkModuleTest.java:662` unchecked-cast currently
  breaks `mvn test` testCompile for the WHOLE module — orchestrator should
  ensure IMPL-B's fix lands before the W5 gate; not an IMPL-A defect.

## Re-review required

Yes — after B1 and B2 are fixed (both small, localized changes).
