# Review ur-12 — Direct System.out/err channel disposition

**Verdict: CHANGES-NEEDED** (one factual fix in the canonical inventory;
the per-site work itself is correct and complete)

Scope: verify the 29-site disposition table in
`plan/universal-registry/research/log-channel-inventory.md` §2.3 against
the live tree on `dev`, spot-check classifications, confirm comment-only
diffs, and re-run the debugging/progress test subset.

## 1. Coverage — COMPLETE

`grep -rnE "System\.(out|err)\.(print|println|printf|write|flush|append)"`
over `core/src/main/java` reproduces exactly **29 emission sites across
the same 10 files** listed in §2.1/§2.3:

- EditEnvironmentVariableCommand 10, TerminalModule 4,
  EnvVarInspectCommand 4, LogOutputModule 2, ConsoleLogSinkModule 2,
  LogsAuditCommand 2, ClearCommand 2, RuntimeDegradedModeModule 1,
  TerminalProgressModule 1, LoadNetworkSecretsCommand 1 = 29.

§2.3 splits LogOutputModule into two rows (reporter :162, command output
:182), giving 11 rows; site counts sum to 29. No site is missing, none
invented. The plan's "41 sites" figure was already superseded by the
canonical 29-site enumeration documented in §2 — acceptable.

## 2. Spot-checks — classifications hold

- `EditEnvironmentVariableCommand` (all 10), `EnvVarInspectCommand` (4),
  `LogsAuditCommand` (:283,:297): every call is a Scanner prompt,
  banner, or interactive validation feedback inside `processing()` loops.
  Genuinely interactive; STREAM-LEVEL-ONLY correct per the
  Scanner-prompt style rule.
- `TerminalModule` :352 "Terminal enabled.", :366 `INPUT_PROMPT`,
  :424/:426 invalid-input feedback: terminal-thread UI, not log events.
  Real failures in the same methods already go through
  `ProcessingResult.error` (:346,:356,:369,:383,:429). Correct.
- `ClearCommand` :25-26 ANSI `\033[H\033[2J\033[3J` + `flush()`: terminal
  control, correct.
- `TerminalProgressModule` :488: ANSI final render; the flattened
  `LogOutputModule.print(finalColoredLine, ...)` at :489 feeds the file
  route, so the stream write is the console-only ANSI twin. Correct —
  and this is exactly the "must not be escaped by Output.format" case.
- `ConsoleLogSinkModule` :17,:19 and `LogOutputModule` :162 (stream-
  failure reporter) / :182 (`printCommandOutput`): these ARE the
  pipeline's own stream writes / deliberate bypasses per §1.3-§1.5.
  SINK-INTERNAL / FORBIDDEN correct; :162 must keep bypassing
  (OUTPUT_LOCK deadlock rule).
- `RuntimeDegradedModeModule` :75: preallocated-constant OOM
  last-resort inside a `catch (Throwable)` around the emergency
  reporter; documented exception, correct.
- `LoadNetworkSecretsCommand` :19 banner: borderline (a command banner
  could arguably route through `printCommandOutput`), but it is
  interactive-command UX consistent with the banner/prompt class —
  defensible, noted for the record.

## 3. "0 migrated" — DEFENSIBLE

I looked for dodged migrations honestly. None of the 29 sites emits a
routine log event: prompts/ANSI/clear/progress-render are interactive
terminal I/O (style rule explicitly keeps `System.out` there), and the
four debugging-module sites are the pipeline itself. Lifecycle-adjacent
lines ("Terminal enabled.", command banner) are one-shot interactive UI,
not operational events — and routing them through ProcessingResult would
write them to the file sink, which is arguably worse. The spec's
"classify AND migrate" is satisfied: migration was applied where the
channel warranted it (none did); every site has a recorded, verified
disposition.

## 4. Diffs — comment-only confirmed

`git diff` on the touched files: ClearCommand, EditEnvironmentVariable-
Command, EnvVarInspectCommand, LogsAuditCommand, LoadNetworkSecrets-
Command, ConsoleLogSinkModule, TerminalProgressModule each show exactly
one added `// ... (ur-12 ...)` comment line and nothing else.
TerminalModule/LogOutputModule diffs vs HEAD also contain earlier
steps' work (ur-07 registry, ur-11 rewire); the ur-12 additions within
them are comment-only (:351,:422 TerminalModule; :174-176
LogOutputModule; :486-487 TerminalProgressModule). No behavior change.
RuntimeDegradedModeModule untouched (header comment pre-existed).

## 5. DEFECT — §2.3 aggregate totals are wrong (must fix)

The per-row table is correct, but the summary lines miscount:

- Actual per-row dispositions: **24 STREAM-LEVEL-ONLY** (10+4+4+2+2+1+1),
  **3 SINK-INTERNAL** (LogOutputModule:182 + ConsoleLogSinkModule:15,17),
  **2 FORBIDDEN** (LogOutputModule:162 reporter + RuntimeDegradedModeModule:75).
  24+3+2 = 29. ✓
- Header status note (:25-29) claims "4 SINK-INTERNAL ... 1 FORBIDDEN
  (RuntimeDegradedModeModule OOM)" — wrong on both counts; it omits
  LogOutputModule:162 from FORBIDDEN.
- §2.3 totals paragraph (:170-175) claims "**4 SINK-INTERNAL**
  (LogOutputModule:182 + ConsoleLogSinkModule:15,17 + LogOutputModule:162
  counted FORBIDDEN — see table), **1 FORBIDDEN**" — self-contradictory:
  it lists :162 inside the SINK-INTERNAL parenthetical while labeling it
  FORBIDDEN, and "1 FORBIDDEN" contradicts the two FORBIDDEN rows.

Fix: update both summaries to **24 STREAM-LEVEL-ONLY, 3 SINK-INTERNAL,
2 FORBIDDEN** (or explicitly state the :182 dual-label convention). The
canonical catalog feeds ur-13/ur-17, so the aggregates must be right
even though every per-site row is.

## 6. Tests

`mvn -B -ntp -f core/pom.xml test -Dtest='io.github.dp3510.core.tools.debugging.**'`
— exit 0; surefire reports show 0 failures/errors across the
debugging + progress packages (e.g. TerminalProgressModuleTest 42,
TerminalProgressNestingTest 14, FileLogSinkModuleTest, audit tests all
green). Claim of green tests holds for this subset; full-suite claim
(546) not re-run but no evidence against it.

## Required change

1. Correct the two aggregate-count statements in
   `log-channel-inventory.md` (header status note ~:25-29 and §2.3
   totals ~:170-175) to 24 STREAM-LEVEL-ONLY / 3 SINK-INTERNAL /
   2 FORBIDDEN, matching the per-row table.

## Orchestrator resolution (post-review)
Aggregate counts corrected in log-channel-inventory.md (header note + §2.3 totals): actual = 24 STREAM-LEVEL-ONLY / 3 SINK-INTERNAL / 2 FORBIDDEN. Per-site table was already correct. **Verdict upgraded: APPROVED.**
