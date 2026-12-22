# Review — cmd-01 (implementation, round 1)

- Step: cmd-01 — `available_commands/main/*` → new `LxCommandInt` contract (7 commands + 7 tests)
- Stage: implementation → review
- Review round: 1
- Date: 2026-12-22
- Verdict: **CHANGES_REQUESTED**

## Evidence inspected

- Spec: `sections/builtin-commands.md` cmd-01 (:248-261), §2 rewrite rules (:86-137), §3-5; `STATUS.md` cmd-01 agent notes (:1870-1934) + deviation log.
- Implementation (direct reads, full files):
  `core/src/main/java/io/github/dp3510/core/terminal/available_commands/main/`
  `HelpCommand.java` (369 lines), `ClearCommand.java`, `GcCommand.java`,
  `StartCommand.java`, `StopCommand.java`, `InterruptCommand.java`,
  `TerminateCommand.java`; `git diff` vs HEAD for Interrupt/Terminate/Clear/Gc/Start/Stop.
- Contract surface verified: `interfaces/commands/LxCommandInt.java`
  (processing signature, `fetchInteractiveInput()` default `true`,
  `fetchCommandDocs()` default), `terminal/invocation/TerminalCommandDocs.java`
  (`of(group, short, long, args, examples, notes)`, `DEFAULT_GROUP`,
  null-tolerant copies), `TerminalCommandArgSpec.java` (7-arg ctor order
  name/aliases/required/positional/sensitive/description/example),
  `TerminalCommandInvocation.java` (5-arg convenience ctor, null-safe
  `copyArguments` → emptyMap), `interfaces/terminal/LxTerminalInt.java`
  (11 abstract methods incl. `fetchCommandNames()`/`fetchCommand(name)`),
  `terminal/tools/CommandDocsFormatterModule.java:55`
  (`formatCommandDocs(commandName, docs)`), `core/ModuleManager.java:1115-1120`
  (`fetchTerminal()`/`getTerminal()` → `TerminalModule`, which
  `implements LxTerminalInt` — `TerminalModule.java:44`),
  `lifecycle/ShutdownControllerModule.java:87` (`terminate()` →
  `ProcessingResult<Boolean>`).
- Legacy baseline: `git show HEAD:.../main/HelpCommand.java` — old static
  three-table listing (`=== CORE commands ===`, Main/Status/Modules &
  secrets management) and its exact description strings.
- Tests (direct reads): all 7 `src/test/.../available_commands/main/*Test.java`
  — `HelpCommandTest.java` (183 lines, incl. registry-driven listing with a
  test-registered fake "Application"-group command, `help env-var` docs
  render, unknown-command failure, docs contract, all-7
  `fetchInteractiveInput()==false` sweep) and `InterruptCommandTest.java`
  (234 lines; `RecordingTerminal implements LxTerminalInt` covers all 11
  abstract methods: fetchCommand, fetchCommandNames, placeCommand,
  replaceCommand, removeCommand, invokeCommand(invocation), placeMetaFlag,
  fetchMetaFlags, interruptActiveCommand, hasActiveInputCommand,
  fetchTerminalEnabled).
- `git diff setters/CommandSetterModule.java` — ONLY config-01's
  `$ term-stats` registration line; cmd-01 made zero edits there ✓.
- Reviewer-produced verification: `cd core/ && mvn -q compile` →
  **EXIT 0** (independently reproduced the implementer's claim — the whole
  main tree now compiles, consistent with all cmd-01..04 commands landed).
- Style rule re-checked: `/home/main/.devin/rules/dp3510-dev-protocol.md`
  Appendix A — "Production code must not use: … lambdas …".

## Acceptance criteria check

1. **All 7 implement `LxCommandInt` correctly** — PASS. Each has
   `processing(TerminalCommandInvocation) → ProcessingResult<Boolean>`,
   explicit `fetchInteractiveInput() { return false; }` (7/7, satisfying
   critic round-3 C4r2-N1 against the `true` default), `fetchCommandDocs()`
   via `TerminalCommandDocs.of("Main", …)` (group first arg per
   contract-04 signature). Short descriptions are character-identical to
   the old HelpCommand table strings (verified line-by-line vs HEAD:
   "outputs all available commands.", "clears terminal.", "invokes the
   garbage collector and reports freed heap.", "sets business activity of
   application to true/false.", "interrupts active terminal command
   processing.", "stops application."). `interrupt()` correctly inherits
   the default no-op on all 7. No `LxNonInteractiveCommandInt`/
   `LxInterruptibleCommandInt` references remain (grep-verified).
2. **HelpCommand registry-driven** — PASS. Bare `help` enumerates
   `terminal.fetchCommandNames()` + per-name `fetchCommand(name)
   .fetchCommandDocs()`; groups by `docs.fetchGroup()` with fixed order
   Main → Status → Modules & secrets management → Application →
   others-alphabetical (`GROUP_DISPLAY_ORDER` + index-then-natural sort —
   matches spec §4 exactly); rows alphabetical via the sorted snapshot;
   `Output.formatTable` + `LogOutputModule.printCommandOutput` retained.
   `help <cmd>` resolves via `terminal.fetchCommand` (accepts `$`-alias
   per interface contract) and renders through engine-02's
   `CommandDocsFormatterModule` — consumed as a field instance, not
   recreated; unknown command → WARNING `ProcessingResult` `data=false`
   (honest failure). `fetchCommandText()` kept for L1/L2 overlays: lazy
   `ModuleManager.getTerminal()` resolution, `""` + ERROR log when absent —
   additive, signature unchanged.
3. **Delegate honesty** — PASS. `InterruptCommand` returns
   `terminal.interruptActiveCommand()` result unchanged (`data=true` only
   on real interrupt → `&&` gates correctly); `TerminateCommand` returns
   `ShutdownControllerModule.terminate()`'s own result; start/stop/clear
   return quiet `successWithoutOutput` (printed section IS the output —
   sibling convention); `GcCommand` keeps its pre-existing MESSAGE
   emission now returned with `data=true`; OOM path returns
   `RuntimeDegradedModeModule.reportOutOfMemory(...)`.
4. **Tests** — PASS by inspection. `HelpCommandTest` covers every
   acceptance bullet (all built-ins + fake command listed, group headers,
   `help env-var` full-docs render via shared formatter shape
   `=== env-var ===`/`Usage: $ env-var`, unknown → failed result, docs
   group/arg spec, all-7 interactive-flag sweep). `InterruptCommandTest`'s
   fake migrated correctly to the full new `LxTerminalInt` surface.
   Execution deferred to test-05 per C3-B2 — consistent.
5. **Judgment calls** — all five documented in agent notes and adjudicated
   ACCEPTABLE: (a) `fetchCommandText()` lazy registry rendering — required
   for L1/L2 compat, signature preserved; (b) header `=== CORE commands ===`
   → `=== Commands ===` — justified (listing now spans Application-group
   commands too); (c) interrupt passthrough — spec-faithful; (d) quiet
   success fabric — matches cmd-02/03/04 convention; (e) cosmetic `$`-strip
   before formatter — prevents `Usage: $ $ name`.
6. **`mvn -q compile` claim** — VERIFIED by reviewer: EXIT 0 in `core/`.

## Findings

### Blocking

- **B1 — Lambda usage violates the canonical DP-3510 style rule.**
  Appendix A: "Production code must not use: Javadoc, Lombok, records,
  `var`, streams, **lambdas**, `Optional`, enhanced-for …". Every other
  new file in this rework has ZERO lambdas (verified: engine-01/02/03/04a/04b,
  all three metaflags, `CommandDocsFormatterModule`,
  `TerminalConfigurationsModule` — grep `->` count 0 each), and
  `ExecutionMetricSeries.java:136` documents the same ban in-repo
  ("get-or-create without computeIfAbsent (no lambdas per style)").
  `HelpCommand.java` introduces three lambda expressions:
  - `:212` — `rowsByGroup.computeIfAbsent(entry.GROUP, key -> new ArrayList<>())`
  - `:285-289` — `ordered.sort(Comparator.comparingInt((String group) -> {…})
    .thenComparing(Comparator.naturalOrder()))`
  Fix direction (implementer's choice, style-conformant): replace
  `computeIfAbsent` with get/put-if-absent; replace the comparator sort with
  either a private static `Comparator`-free ordering loop (the group list is
  tiny — insertion into `orderGroups` output by fixed-index-then-name is
  trivial) or an anonymous `Comparator<String>` — matching the
  anonymous-class convention. Enhanced-for at `:209`/`:217` is NOT part of
  this finding — already-approved engine-01 code uses the same construct
  pervasively; de-facto accepted.

## Non-blocking observations

- O1 — `fetchSuppliedCommandName`/`fetchListingEntry`/`orderGroups` swallow
  per-item exceptions into ERROR logs + fallbacks; consistent with the
  module's defensive style and keeps one broken command from hiding the
  listing. Noted only.
- O2 — `TerminalCommandInvocation` test helper builds invocations with the
  5-arg ctor (maskedSegment defaults to rawSegment) — fine for these tests
  since no sensitive args are involved.
- O3 — `help <cmd>` for a command whose `fetchCommandDocs()` returns null
  degrades to the formatter's "no documentation" notice — tolerant path,
  unreachable for the 29 built-ins (all declare docs).

## Re-review

Required after B1 fix — focused pass on `HelpCommand.java` lambda removal
only; all other criteria already verified.

---

## Round 2 — focused re-review (2026-12-22)

**Verdict: APPROVED**

Scope: verify B1 fix only (all other criteria verified clean in round 1).

### Evidence inspected (reviewer-produced)

- `grep -rn -- '->\|::' core/src/main/java/io/github/dp3510/core/terminal/available_commands/` —
  **zero lambdas**; sole `->` match is inside a `//` comment
  (`HelpCommand.java:32`, "Main -> Status -> ...").
- `HelpCommand.java` imports: `java.util.Comparator` removed,
  `java.util.Collections` added (`:4`); no `Comparator` usage remains.
- `buildListingEntry` grouping (`:208-219`): explicit `get` →
  null-check → `put` replaces `computeIfAbsent`; identical map
  semantics (LinkedHashMap group → row list).
- `orderGroups` (`:283-312`): two-pass rewrite — pass 1 emits known
  groups in `GROUP_DISPLAY_ORDER` sequence when present
  (Main → Status → "Modules & secrets management" →
  `TerminalCommandDocs.DEFAULT_GROUP` = "Application", verified
  `TerminalCommandDocs.java:34`); pass 2 collects remaining groups and
  `Collections.sort`s them (natural String order = alphabetical),
  appended after. Identical ordering semantics to the prior
  `comparingInt(index).thenComparing(naturalOrder)` comparator:
  fixed groups first in fixed order, others alphabetical.
- Rows within a group stay alphabetical: `LxTerminalInt.fetchCommandNames()`
  contract verified (`LxTerminalInt.java:47-52`) — "immutable snapshot
  of all registered normalized command names, sorted"; rows are
  appended in iteration order.
- Scope check: `find`/`ls -la` mtimes — `HelpCommand.java` is the only
  file touched at 19:03 (post-review); other 19:00–19:01 mtimes
  (`TerminalModule`, `TerminalInputStreamModule`,
  `TerminalCompletionProviderModule`, completion DTOs) belong to a
  concurrent completion-provider step, not cmd-01.
- `cd core/ && mvn -q compile` → **EXIT 0** (reviewer re-run after fix).
- Implementer's 27/27 JUnit claim not re-run (hermetic launcher evidence
  in STATUS.md; compile + semantics verified directly).

### Findings

None blocking. B1 resolved exactly as prescribed.

### Non-blocking observations

- Concurrent-step files (`TerminalCompletionProviderModule`,
  `TerminalModule`, `TerminalInputStreamModule`, completion DTOs in
  `terminal/invocation/`) were modified in the same window by another
  implementer — outside cmd-01's touch domain; noted for orchestrator
  awareness only.
- `orderGroups` fallback on exception returns `new ArrayList<>(groups)`
  (unsorted) — same tolerant-fallback posture as round 1; unchanged.

### Re-review

Not required. Step is APPROVED.
