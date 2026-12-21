# Critic verdict — strict-output-commands

- Lens: CONTRACT IMPLEMENTABILITY + COMPLETENESS against the user's original request.
- Reviewed: PLAN.md + sections/{progress-format,commands-and-output,ecosystem-and-publication}.md + research/00-index.md + STATUS.md (plan dated 2026-12-14/15, STATUS IN_REVIEW).
- Code verified read-only in `/home/main/Projects/Repositories/own/sdks/core` and sibling repos under `/home/main/Projects/Repositories/own`.

## Verdict: CHANGES

The plan is largely faithful to the user's request and most core claims verify against real code, but the caption retirement misses two real edit points (ConsoleController, TerminalInputStream), and the ecosystem rename steps miss several hard-coded command-name references (core-test-layer tests, feature-engine startup validator/command-key arrays, a programmatic `fetchCommand` call in binance-data-collector, per-repo test files, repo docs). These will produce compile/test/startup failures or runtime NPEs if implemented as written.

## Verified-as-correct claims (no action needed)

- Percent: `TerminalProgressState.percent` is `int` (`TerminalProgressState.java:12`); `resolvePercentValue` STEPS divide scale is 4 at `TerminalProgressLineBuilder.java:228`; `formatPercentValue` uses `setScale(2).stripTrailingZeros()` (:214). Rendering-only 9-decimal change is implementable; the STEPS validator invariant at :111-115 compares int-to-int and stays valid.
- ETA: `buildEtaSuffix` (:266-320) and `formatEtaDuration` (:322-336) exist as described; replacing the append-if-fits rule with a reserved 9-char field is feasible.
- Caption IS on the renderer interface: `LxTerminalProgressRendererInt.java:18-22` declares `renderCaption`/`clearCaption`; impls = Simple, Interactive, PreTerminal, NestedTerminalProgressSessionRenderer (+ block-renderer sub-interface). Plan's "remove from interface and fix all impls" is the right call.
- Width math in `progress-format.md` is internally consistent (overhead 53, MIN_LINE_WIDTH 71, 80-col → desc 16/bar 10, ≥133-col → desc 48/bar 19 at the 120 cap).
- `Environment` is an immutable wrapper (`tools/Environment.java`); adding an overridden-key `Set<String>` carried through `with`/`withAll`/`system`/`of` is additive and feasible. `ModuleManager.setEnvironmentVariable` delegates to `environment.with` (`ModuleManager.java:70-90`).
- Log format: `ProcessingResult.logBuilder` (`ProcessingResult.java:189-195`) emits `[yyyy-MM-dd] [HH:mm:ss.SSS]\t<LEVEL-padded>\tmessage`; `FileLogSink` strips ANSI before writing (`FileLogSink.java:~205`), so the plan's header regex `\[([A-Z]+)\]\s*\t` matches real lines (level padding sits outside the brackets). MIXED-mode double-write dedupe (audit only `FILE_LOGGING_ALL_IN_ONE_FILE_NAME`, default `core.log`) matches `FileLogSink.fetchFileNames` (:159-180); `terminal-session.log` default confirmed (`FileLoggingConfigurations.java:34`).
- `Output.java` has NO table formatter (only reflective `format`/`formatSection`/`printSection`, :70-160); `isSensitiveName` is `private static` (:369) — plan's expose-or-wrap note is accurate.
- `Terminal.placeCommand` uses `putIfAbsent` (`Terminal.java:111`) — the QRE/MDC `modules-stats` silent-collision claim is real.
- `<run>` literal confirmed at `FileLoggingController.java:21` (`RUN_FOLDER_NAME`); collision suffix `-N`, archive names `yyyy.MM.dd-NN`/`!yyyy.MM.dd-NN` confirmed (:~245-260). `docs/1.5.0/components/FileLogging.md` has exactly 26 `<run>` occurrences.
- `docs/1.5.0/components/TerminalProgress.md` already exists (plan's "NEW doc … update" wording is sloppy but harmless).
- HelpCommand builds via `Output.formatSection` (`HelpCommand.java:~50`) — swapping to `formatTable`/`printTable` is a clean fit.

## Findings (severity-ordered)

### BLOCKING

1. **Caption retirement misses `ConsoleController.java` and `TerminalInputStream.java`.**
   - Evidence: the caption row is not only a progress-class concern. `ConsoleController` owns the live caption row: fields `captionLineColoredText`/`captionLineActive` (:60-61), getters (:124-125), `renderCaptionLine` (:709-783), `commitCaptionLine` (:787-866), `releaseCaptionLease` (:870-900), `ACTIVE_CAPTION_OWNER` lease logic. `TerminalInputStream` renders/erases the caption row during redraws (`captionLineDrawn` :37, redraw block :591-704). `InteractiveTerminalProgressRenderer.renderCaption` delegates to `CONSOLE_CONTROLLER.renderCaptionLine` (:197). Tests exercising it: `ConsoleFooterCompositionTest` (:1187 calls `commitCaptionLine`), `TerminalProgressRendererBehaviorTest`, `TerminalInputStreamTest`.
   - Plan gap: `sections/progress-format.md` "Files to change" lists only progress-package classes + interface; neither file appears. Removing `renderCaption`/`clearCaption` from `LxTerminalProgressRendererInt` orphans the ConsoleController caption API and leaves `TerminalInputStream`'s caption redraw path permanently dead — or, if the intent is full removal, two more files plus their tests must be edited.
   - Correction: add explicit items for `ConsoleController.java` (remove or explicitly retain-and-document caption API) and `TerminalInputStream.java` (remove `captionLineDrawn` handling) to the files list and to step C3; add `ConsoleFooterCompositionTest`/`TerminalProgressRendererBehaviorTest` to the test-update list. State the decision: full removal vs. dead-code retention.

2. **Test helpers implementing `LxTerminalProgressRendererInt` are not listed.**
   - Evidence: `core/src/test/java/io/github/dp3510/core/RecordingTerminalProgressRenderer.java:11` and `RecordingTerminalProgressBlockRenderer.java:13` implement the interface; interface method removal breaks them.
   - Correction: add both files to the caption-removal step's touches/tests.

3. **`core-test-layer` repo is missing from scope entirely.**
   - Evidence: `sdks/core-test-layer/core-test-layer/src/test/java/io/github/dp3510/core_test/Command_SetterTest.java:40-84` asserts the exact core command list AND every hidden alias (`$ stats`, `$ dbg-stats`, `$ ntw-stats`, `$ vlt-stats`, `$ clnts-stats`, `$ clnt-stats`, `$ all-secrets-stats`, `$ edit-env`, `$ rebuild-conf`, `$ add-modules-stats`, `$ load-ntw-secrets`); `L1CommandSetterTest.java:28-37` asserts `$ infrastructure-stats`, `$ infr-stats`, `$ load-infrastructure-secrets`, `$ load-infr-secrets`. After core+SDK renames with zero aliases, this repo's `clean verify` fails.
   - Plan gap: research index classifies core-test-layer under "no commands" (true — it registers none) but it has tests pinning command names; PLAN.md scope/non-goals and the ecosystem section never mention it.
   - Correction: add a step (after C9 and E1) updating `core-test-layer` tests to the new canonical names and zero-alias assertions, with its own verify.

4. **Feature-engine rename misses startup-validation and command-key constants plus tests.**
   - Evidence: `L2CommandSetter.java:39-66` hardcodes `NONINTERACTIVE_COMMAND_KEYS`, `INTERRUPTIBLE_COMMAND_KEYS`, `L2_COMMAND_KEYS` with old names (used for registration validation + rollback at :284-330); `L2StartupValidator.java:40-48` `REQUIRED_COMMANDS` lists `$ parse-binance-market-data`, `$ strategies-stats`, `$ reload-remote-config`, etc. and `validateCommandComposition` (:396-399) fails startup if any is absent — post-rename the app would refuse to boot; `TerminalRuntimeTest.java:93-124` asserts ~15 old names.
   - Plan gap: ecosystem table covers only the setter registrations and help text for FE.
   - Correction: extend the FE step to enumerate `L2CommandSetter` key arrays, `L2StartupValidator.REQUIRED_COMMANDS`, `TerminalRuntimeTest`, and `L2StartupValidatorTest` mock expectations.

5. **binance-data-collector has a programmatic command-name reference the plan misses.**
   - Evidence: `AdditionalCoreStarter_Impl.java:32` — `Terminal.fetchCommand("load-remote-config").processing()` under `CORE_AUTO_START`. Renaming the registration to `ld-rem-cfg` without updating this call yields NPE at startup.
   - Plan gap: section says "rename registration strings + help text only".
   - Correction: add this call site (and a grep for `fetchCommand(`/`invokeCommand(` repo-wide) to step E7.

6. **Per-repo test files asserting command names are not enumerated.**
   - Evidence: `sdks/infra-plane-integration-sdk/.../src/test/.../L1CommandSetterTest.java` exists (asserts infra command names per core-test-layer mirror); FE `TerminalRuntimeTest` (see #4). No other repo test hits found for MDC/QRE/RMDC/infra-plane.
   - Correction: each ecosystem step's acceptance should include "update command-registration tests in the same repo"; E1 must name `L1CommandSetterTest`.

7. **Command-name references in repo docs/notes/AGENTS.md are unaddressed.**
   - Evidence: QRE `AGENTS.md:32,34` and `notes/next-gen-qre/04-delivery/10-operational-instructions.md:167,175`, `03-upper-layers/05-terminal-commands.md:11`, `README.md:84` reference `$ run-ideal-search`, `$ graceful-stop`, `$ resume-processing`, etc. Other repos likely have similar operator docs. The plan's final "grep for removed names → zero hits outside docs/history" will flag all of these.
   - Correction: either add a docs-sweep item per repo (update command names in notes/docs) or explicitly descope with a recorded decision; currently ambiguous.

### NON-BLOCKING / corrections advised

8. Core `CommandSetter` rename table omissions: existing aliases `$ clnts-stats` and `$ clnt-stats` (`CommandSetter.java:59-60`) are not listed for removal; `$ dbg-stats`, `$ ntw-stats`, `$ vlt-stats`, `$ prf-stats` already exist as hidden aliases and become canonical (fine, but the table should say so). New canonical `$ cli-stats` introduces a name not currently registered — confirm intended (prefix dict says `cli` = clients, consistent).

9. `$ env-var` argument channel does not exist: `Terminal.invokeCommand` (`Terminal.java:130-148`) normalizes and looks up the ENTIRE input line as the command key, so `$ env-var FOO` can never resolve. The rename table's "(arg: var name; interactive prompt if absent)" is misleading — there is no arg-passing path at all. Fix wording to "interactive prompt only; CLI args unsupported by `LxCommandInt`/`Terminal`".

10. `FileLogSink.ANSI_COLOR_PATTERN` is `private static final` (`FileLogSink.java:21`) in package `tools.debugging`; the planned audit package `tools.debugging.audit` is a DIFFERENT package, so "make it package-visible" will not compile. Make it `public`, move it, or duplicate the constant — pick one in the step.

11. `Environment.withAll` (`Environment.java:136-145`) also creates overrides but the plan only specifies `with` marking keys. Decide and document whether `withAll` marks all its keys overridden and whether `Environment.of(...)` marks none — otherwise the `STATE` column semantics are underdetermined.

12. ETA field width edge: `formatEtaDuration` uses `%02d` hours (`TerminalProgressLineBuilder.java:330`); hours ≥ 100 produce 10+ chars and break the fixed 9-char ETA column. Add a clamp/documentation note.

13. `log-audit` edge cases to pin in the step: `ModuleManager.getFileLoggingController()` can return null (add validator before `getRunDirectory()`); archived-dir "pick max" should define ordering for `!`-prefixed interrupted-run archives (`!` sorts before digits); PER_TYPE mode audits multiple per-level files (fine, but say so explicitly).

14. `<run>` → `current-run` upgrade edge: `isActiveRunDirectoryName`/`recoverInterruptedRuns` (`FileLoggingController.java:~160-200`) only recognize the new `RUN_FOLDER_NAME`; stale `<run>`/`<run>-N` dirs from previous versions will never be auto-archived. Acceptable, but note it in CHANGELOG/docs.

15. Consumer-visible output changes (progress line grammar, removed command names) are operator-breaking; C8's CHANGELOG entry should explicitly list removed command names and the progress-format change. PLAN.md's "keep 1.5.1-beta-01-SNAPSHOT" decision is fine (additive API), just ensure the CHANGELOG step carries this.

16. `runtime-exchanges-order-messenger` exists under `apps/` but is absent from the out-of-scope repo list (verified: no command registrations). Add it for completeness.

## Open questions / unverified assumptions

- Whether ConsoleController's caption API should be fully removed or retained as dead code — plan must decide (finding 1).
- QRE `L2HelpCommand` size: "mechanical rename of keys" may understate embedded `$ command` references inside command-class messages; the final grep-verification will catch them, but the step should budget for it.
- `PerformanceLineBuilder`/`PerformanceMonitor` (tools/performance) renders a similar live metrics row but is a different subsystem; assumed out of scope — confirm.
