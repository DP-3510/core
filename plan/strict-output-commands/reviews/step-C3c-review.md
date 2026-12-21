# Review — STEP C3c (round 1)

- Step: C3c — route final/emergency progress lines through the strict line builder; remove legacy width constants; update TerminalProgressTest/TerminalTest; incidental LogAuditTargetResolver static fix.
- Stage: EXECUTE / impl review. Date: 2026-12-15. Reviewer: independent (did not write the code).

## Verdict: APPROVED

## Evidence inspected

- `git diff` of `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgress.java`,
  `TerminalProgressLineBuilder.java`, `core/src/test/java/io/github/dp3510/core/tools/progress/TerminalProgressTest.java`,
  `core/src/test/java/io/github/dp3510/core/terminal/TerminalTest.java`.
- Full read of `core/src/main/java/io/github/dp3510/core/tools/debugging/audit/LogAuditTargetResolver.java` (untracked, C6b file) and `LogAuditTargetResolverTest.java` call sites.
- `core/src/main/java/io/github/dp3510/core/setters/CommandSetter.java` current registrations (diff + grep).
- Repo-wide grep for `MAX_WIDTH_DIVISOR`, `FIXED_VISIBLE_OVERHEAD`, `formatPercentText`.
- Reviewer-run commands (own evidence, not reused):
  - `mvn -B -ntp -f core/pom.xml test -Dtest='TerminalProgressTest,TerminalTest,TerminalProgressLineBuilderTest,LogAuditTargetResolverTest,LogsAuditCommandTest'` → BUILD SUCCESS, Tests run: 116, Failures: 0, Errors: 0 (TerminalProgressTest 42, LineBuilderTest 46, TerminalTest 12, LogAuditTargetResolverTest 8, LogsAuditCommandTest 8).
  - `mvn -B -ntp -f core/pom.xml test -Dtest='TerminalProgress*,CoreStarter*'` → BUILD SUCCESS, Tests run: 180, Failures: 0, Errors: 0 (incl. CoreStarterProgressTest 4).
  - Single runs each, no flakes, no retry needed. Did not re-run full `clean verify` (implementer reports 567/0; targeted coverage of all touched files is green).

## Findings by criterion

1. **Strict grammar on final/emergency lines — PASS.**
   - `fetchFinalMessageLine` fallback (TerminalProgress.java:743) now calls `LINE_BUILDER.processing(finalState, DEFAULT_TERMINAL_WIDTH, false)` — the same builder instance and grammar as live frames (`buildFooterLine` :535). `frontierCellFilled=false` yields a valid strict line; only the frontier cell fill differs.
   - `buildEmergencyFinalLine` (:1002-1023) routes through `LINE_BUILDER.processing(..., false)` first, retries once via `new TerminalProgressLineBuilder()` when the injected builder is the suspected failure source, and finally returns the fixed plain string `"Terminal progress final line could not be built."` — well-formed, single-line, no control characters. A thrown exception from the first builder call skips the retry and lands on the same plain message via the catch; acceptable last-resort behavior.
   - The C3a-review carry-over (`% %` double suffix) is resolved: the emergency path no longer appends `" %"`; percent text comes from the builder's colored line.

2. **Legacy constants fully gone — PASS.** Repo-wide grep: zero references to `MAX_WIDTH_DIVISOR` / `FIXED_VISIBLE_OVERHEAD`; both deleted from `TerminalProgressLineBuilder`. `MIN_BAR_WIDTH` retained (now 10) and still used by the builder's width budget.

3. **TerminalTest vs current CommandSetter — PASS (with note).** CommandSetter.java:75-77 registers `$ env`, `$ env-var`, `$ env-edit`; `$ edit-env`/`$ edit-env-var` are unregistered. TerminalTest asserts exactly that (`assertNotNull` for the three new names, `assertNull` for both old names). Matches the file's CURRENT state. C7 (command renames + help tables) is still PENDING and may rename these again — TerminalTest will need a follow-up touch then; not a C3c defect.

4. **LogAuditTargetResolver static fix — PASS.** Current file state is consistent: package-visible `static boolean isRunDirectoryName(String)` (:148) calls only static helpers (`isActiveRunDirectoryName` :227, `isArchivedRunDirectoryName` :265); the two-arg overload (:234) is `private static`. Tests call it statically (`LogAuditTargetResolver.isRunDirectoryName(...)`, LogAuditTargetResolverTest.java:24-45) and compile+pass 8/8. Only callers: `fetchNewestRunDirectory` (:178, instance context — legal) and the test. Whatever intermediate edit occurred, the final state is correct and minimal; note the STATUS.md wording ("de-staticized") does not match the current file (method is still `static`) — cosmetic log inaccuracy only.

5. **`formatPercentText` dead code — PASS (harmless).** Still defined at TerminalProgressLineBuilder.java:213 as package-private `static`; zero call sites repo-wide (main and test). Dead but harmless; removal can ride a later cleanup step.

6. **Verification — PASS.** See commands above; all green on first run.

## Non-blocking observations

- `fetchFinalMessageLine`/`buildEmergencyFinalLine` pass `frontierCellFilled=false` while `buildFooterLine` pins `true` for final frames (:533). A fallback-built final line can therefore show a `.` frontier cell where a normally built one shows `#`. Grammar stays strict and the emergency test regex (`\[#[.#]*\]`) tolerates it; flag for orchestrator awareness only.
- `formatPercentText` (builder :213) is now uncalled dead code.
- STATUS.md C3c note says `isRunDirectoryName` was "de-staticized"; the shipped file keeps it `static` — likely the helpers were made static instead, or the note is stale. No action needed.
- C7 will likely rename `$ env*`/`$ log-audit` commands again; TerminalTest/CommandSetter assertions will need updating in that step.

## Follow-up review required?

No — approval stands unless a later step's diff invalidates the verified state (e.g., C7 renames).
