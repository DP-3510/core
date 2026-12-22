# Review — cmd-04 (modules_secrets_management rewrite, 7 commands)

- Step: cmd-04 — implementation
- Review round: 1
- Date: 2026-12-22
- Reviewer: independent reviewer subagent
- Verdict: **CHANGES_REQUESTED**

## Evidence inspected

Direct inspection of all 7 rewritten commands
(`core/src/main/java/io/github/dp3510/core/terminal/available_commands/modules_secrets_management/`),
all 7 migrated/extended test files, the deviation file
`core/src/test/java/io/github/dp3510/core/tools/debugging/FileLoggingRebuildIntegrationTest.java`
(git diff — purely mechanical), spec `sections/builtin-commands.md`
§2/§3/§5/cmd-04 + STATUS.md deviation/agent notes, contract DTOs
(`TerminalCommandArgSpec`, `TerminalCommandDocs`), `ModuleManager`
scanner/environment seams, `HelpCommand.java:51-57` (old short-desc
strings), `CommandSetterModule` diff (config-01's term-stats only —
cmd-04 did not touch it).

Reviewer-produced verification: built a JUnit Platform launcher
(`/tmp/jrun/RunTests.java`, launcher 6.1.3 + `mvn -o
dependency:build-classpath`) and executed all 7 mgmt test classes
against `core/target/classes` + `core/target/test-classes`:

- EnvVarInspectCommandTest + EditEnvironmentVariableCommandTest:
  16 tests, 13 pass, **3 fail** — 2 are the accepted stale-ECJ
  `new TerminalModule()` registration failures (verified:
  `CommandSetterModule.class` contains literal "Unresolved compilation
  problems", `placeCommand(String,LxCommandInt)` vs unmigrated
  main/* commands — same class as cmd-02's accepted failures), and
  **1 is a real defect (B1 below)**.
- Other 5 test classes: 16 tests, 12 pass, 4 fail — ALL 4 are the
  stale-ECJ registration class.

Total: 32 tests, 25 pass, 7 fail — but only **6 of the 7 failures are
the accepted stale-ECJ class**; the implementer's claim "every
non-registration test passes" is inaccurate.

## What verifies clean

- All 7 implement `LxCommandInt.processing(TerminalCommandInvocation)
  →ProcessingResult<Boolean>`; `fetchCommandDocs()` uses
  `TerminalCommandDocs.of("Modules & secrets management", …)` with the
  group as FIRST arg; short descriptions are character-identical to
  `HelpCommand.java:51-57`.
- Explicit `fetchInteractiveInput()` on all 7: `true` only for
  `env-var`/`env-edit`, `false` for env/rb-tools/rb-modules/ld-ntw-sec/
  rm-sec (C4r2-N1 satisfied; ld-ntw-sec fix is an explicit override
  with the misclassification documented in class javadoc — spec §3
  conformant).
- Arg-less commands declare no args (`null`), print-then-quiet
  `successWithoutOutput`, aggregate internal `ProcessingResult`s
  honestly (`getSuccess() && data==true`), return `error(...,false)`
  on failure. `env` keeps `Output.isSensitiveName` redaction;
  `rm-sec` prints key names only.
- env-edit `value` ArgSpec: `sensitive=true` (5th ctor arg — verified
  against `TerminalCommandArgSpec` signature), example `"***"`,
  notes document approval redaction. Secret value is never printed or
  logged: consumed only into `ModuleManager.setEnvironmentVariable`,
  which logs the KEY only (`ModuleManager.java:298-318` verified).
- env-var arg path returns before touching the scanner — correct
  hybrid; blank/whitespace `name` falls back to prompt (sound
  judgment call). env-edit name-only correctly prompts for value
  (test passes).
- Tests: per-file contract tests assert group/short-desc/args/
  interactive flag; env-edit test asserts `valueArg.fetchSensitive()
  ==true` and example `"***"` (C2-F2 cmd-04-owned masking assertion);
  arg-driven bypass tests exist for both hybrids.
- Style: DP-3510 conventions followed (section comments, try/catch
  ProcessingResult discipline, no exceptions escaping).

## Blocking findings

### B1 — `env-edit NAME VAL` fails when no Scanner module is installed

`EditEnvironmentVariableCommand.processing()` eagerly resolves
`ModuleManager.getScanner()` and `editEnvironmentVariable()` calls
`validateInputArgs(scanner)` BEFORE inspecting the supplied args
(`EditEnvironmentVariableCommand.java:51,64-65`). A fully arg-supplied
invocation (`$ env-edit NAME VAL`) therefore returns
`error("Invalid input arguments.", false)` whenever the Scanner module
is absent — even though zero prompts are needed. This contradicts the
hybrid contract ("args pre-fill; missing pieces prompted" — nothing
missing ⇒ no stdin needed), is inconsistent with the sibling
`EnvVarInspectCommand` (whose arg path returns before touching the
scanner), and fails the step's OWN test:

`EditEnvironmentVariableCommandTest
.testProcessingWithNameAndValueArgumentsUpdatesDirectly` — sets
`ModuleManager.setScanner(null)` with the comment "both supplied args
must bypass the interactive prompt loop entirely" — fails
deterministically (reviewer-reproduced: assertion at line 175,
`expected: <true> but was: <false>`).

Fix direction (implementer's choice): resolve supplied args first and
require/validate the scanner lazily — only when a prompt is actually
about to be read (e.g., move `validateInputArgs` into the prompt
branches or fetch the scanner after arg resolution). Alternatively the
test could install a dummy scanner, but the arg-driven path SHOULD NOT
depend on the interactive slot — prefer the lazy-validation fix.

## Deviation adjudication

`FileLoggingRebuildIntegrationTest.java` (5× `processing()` →
`processing(TerminalCommandInvocation.EMPTY)` + import): diff is
purely mechanical, required for test-05 compilation, same migration
pattern as the owned tests. **ACCEPTED as collateral** — it was an
un-inventoried compile-breaker of the same class test-01/test-04's
sweep owns; recommend the orchestrator log it in the deviation log as
accepted cmd-04 collateral so test-01/test-04 don't double-own it.

## Judgment calls

- Blank args = not supplied: SOUND (whitespace `name` → prompt;
  empty `value` → prompt). Note: `value` is not trimmed (unlike
  `name`) — a whitespace-padded secret is preserved verbatim, which is
  arguably correct for secret material; non-blocking.
- `ld-ntw-sec` freeing the interactive slot: spec §3 mandated,
  documented behavior change — conformant.
- env-edit still declares `fetchInteractiveInput()=true`
  unconditionally (spec §3) — fully arg-driven invocations still
  occupy the interactive slot; spec-mandated, noted only. B1 is about
  the scanner-null hard failure, not slot occupancy.

## Non-blocking observations

- `env-var`/`env-edit` print their intro banner on `System.out` before
  arg resolution — cosmetic, unchanged-in-spirit.
- `EditEnvironmentVariableCommand` prints the OLD value via
  `Output.format(variableName, currentValue)` — pre-existing behavior
  (moved, not introduced); redaction for sensitive-looking names is
  `Output`'s existing concern.
- Implementer's STATUS claim "25/32 green; every non-registration test
  passes" is inaccurate — 1 of the 7 failures is the real B1 defect,
  not stale-ECJ. Correct the evidence log on fix.

## Re-review

Required after B1 fix — focused pass on
`EditEnvironmentVariableCommand` arg/scanner ordering + the
previously-failing test going green.

---

# Re-review — cmd-04, round 2 (focused B1 verification)

- Step: cmd-04 — implementation
- Review round: 2 (focused re-review of B1 only)
- Date: 2026-12-22
- Reviewer: independent reviewer subagent
- Verdict: **APPROVED**

## Verification of the B1 fix (direct inspection)

File: `core/src/main/java/io/github/dp3510/core/terminal/available_commands/modules_secrets_management/EditEnvironmentVariableCommand.java`

(a) **Fully-supplied path never validates the scanner.** The upfront
`validateInputArgs(scanner)` call is gone; `editEnvironmentVariable()`
resolves both args via `fetchSuppliedArgument` and only calls
`promptForVariableName(scanner)` when `name` is absent (line 72-83)
and only calls `validateInputArgs(scanner)` in the value-prompt
branch when `value` is absent (lines 98-118). With both args supplied,
no scanner validation executes. `ModuleManager.getScanner()`
(`ModuleManager.java:668`) is a plain `getModule(Scanner.class)`
lookup returning `null` when absent — no throw — so the eager resolve
at line 51 is harmless. **(a) PASS**

(b) **Lazy validation at both prompt sites, same error contract.**
`promptForVariableName` validates at lines 148-150 →
`ProcessingResult.error(LogStatus.ERROR, "Cannot proceed because the
environment variable name could not be read.")`; the value branch
validates at lines 101-103 → `error(..., "Cannot proceed because the
new environment variable value could not be read.", false)`. Both
propagate to the same messages the pre-fix code produced via the
callers' error returns. **(b) PASS**

(c) **Partial invocations fail cleanly without stdin.** `env-edit`
(both args absent) or name-only with `scanner==null`: name path →
`promptForVariableName` returns the error result → caller returns
`error("...name could not be read.", false)`; no hang, no exception.
Name-only + `scanner==null`: name supplied, value prompt → same
clean error at line 102. `readInputLine`'s `NoSuchElementException`
→ "Terminal input was closed." handling is unchanged. **(c) PASS**

(d) **Nothing else changed in the fix.** Round-1 review had already
verified clean: contract signature, group/short-desc/docs, arg specs
(`value` sensitive + `"***"` example), `fetchInteractiveInput()=true`,
secret never printed/logged, `quit`-decline → `data=false` INFO. All
those sections are present and unchanged in the current file; the
only delta consistent with the fix cycle is the relocated scanner
validation (documented in the code comment at lines 64-68 and
STATUS.md fix-cycle-1 note). `git diff` of the file vs HEAD is the
whole step rewrite (expected — the step is uncommitted); no
out-of-scope edits observed in the reviewed regions. **(d) PASS**

(e) **Re-run of the previously failing test (reviewer-produced).**
Rebuilt classpath via `mvn -o dependency:build-classpath` and ran
`/tmp/jrun/RunTests` (JUnit Platform launcher 6.1.3) against
`core/target/classes` + `core/target/test-classes` for
`EditEnvironmentVariableCommandTest`: **8 tests, 7 pass, 1 fail** —
the sole failure is `testEditEnvCommandsAreRegistered`, the accepted
stale-ECJ `Unresolved compilation problems` class in
`CommandSetterModule` (same class adjudicated in round 1 and in
cmd-02/cmd-03). **`testProcessingWithNameAndValueArgumentsUpdatesDirectly`
(the deterministic B1 failure) now PASSES**, as do
`testProcessingHandlesMissingScanner`,
`testProcessingWithNameArgumentOnlyPromptsForValue`, and the contract
test. Implementer's "14/16" claim is consistent (this class alone
shows 7/8; the companion EnvVarInspectCommandTest contributes the
other stale-ECJ failure).

## Findings

- Blocking: none. B1 is resolved.
- Non-blocking (carried from round 1, still non-blocking): intro
  banner printed before arg resolution; `Output.format` of the old
  value is pre-existing behavior.

## Re-review requirement

None — round-2 focused pass complete; step APPROVED. cmd-04 may be
marked IMPLEMENTED + review APPROVED in STATUS.md. Orchestrator
follow-ups unchanged from round 1: log the
`FileLoggingRebuildIntegrationTest` deviation as accepted collateral
and the cmd-04 evidence-log correction is now satisfied by this
verdict file.
