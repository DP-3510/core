# Review — test-01 (tests stage), round 1

- Step: test-01 — Contract/registry normalization tests (contract-03 absorbed per ruling C3)
- Stage: tests
- Review round: 1
- Date: 2026-12-22
- Reviewer: independent reviewer subagent

## Verdict: APPROVED

## Evidence inspected

### Files

- NEW `core/src/test/java/io/github/dp3510/core/terminal/invocation/TerminalCommandContractTest.java` — full read, 562 lines, 25 `@Test` methods (count verified by grep).
- `core/src/test/java/io/github/dp3510/core/terminal/TerminalModuleTest.java` — full `git diff` vs HEAD inspected; the +5 test-01 tests located and read in context (`testDollarAliasEquivalenceForms` :259, `testDollarSigilEdgeCases` :288, `testReplaceAndRemoveHonorNormalizationAndKebabRule` :312, `testCommandNameCollidingWithMetaFlagTokenIsRejected` :341, `testCoreMetaFlagArgumentSemantics` :410). File now has 33 `@Test` (grep-verified), consistent with loop-01's 28-test rewrite + test-01's +5.
- `git diff` of the 3 compile-breaker files — `core/RegistryBootstrapModuleTest.java`, `core/lifecycle/TerminalKeepAliveModuleTest.java`, `core/tools/debugging/RuntimeDegradedModeIntegrationTest.java` — each diff contains ONLY the anonymous-impl migrations (+ the one `getEntry` key fix in RegistryBootstrap). No unrelated hunks.

### Production contracts cross-checked by direct read

- `terminal/invocation/TerminalCommandInvocation.java` — 6-arg ctor `(id, name, args, approved, rawSegment, maskedSegment)` + 5-arg overload defaulting `maskedSegment=rawSegment`; `EMPTY` constant — all match test usage.
- `terminal/invocation/TerminalCommandSegment.java` — null invocation→`EMPTY`, null gate→`FIRST`, logged never thrown — matches `testSegmentNullInvocationAndGateDegrade`.
- `terminal/invocation/TerminalCommandChain.java` — `maskedLine()` joins `" && "`/`" &&* "`/`" "` per gate, skips null elements, FIRST-on-non-first→plain space — matches all three chain tests incl. the invariant-violation tolerance case.
- `terminal/invocation/TerminalCommandDocs.java` — `DEFAULT_GROUP="Application"`, ctor/`of` param order `(group, short, long, args, examples, notes)`, `empty(String)` null-group path, `fetchGroup()` null→default — matches all docs tests.
- `terminal/invocation/TerminalCommandArgSpec.java` — 7-arg ctor `(name, aliases, required, positional, sensitive, description, example)` — test call sites match positionally.
- `interfaces/commands/LxCommandInt.java` — `interrupt()` default success/true, `fetchInteractiveInput()` default `true` (R5), `fetchCommandDocs()` default `TerminalCommandDocs.empty(getClass().getSimpleName())`, `execute()`→`execute(EMPTY)`, `execute(invocation)` null→EMPTY + null-result→`EXCEPTION` + throwable→`EXCEPTION` — every asserted behavior verified in source.
- `terminal/invocation/TerminalMetaFlagOutcome.java` — factories `continueOutcome/showHelp/reject`, ctor `kind==null→Kind.REJECT` (:60) — matches outcome tests.
- `terminal/invocation/TerminalMetaFlagContext.java` — 3-arg ctor `(terminal, output, allocator)`, all nullable — matches context tests.
- `terminal/TerminalModule.java` `normalizeCommandName` (:931-952) — strips ONE leading `$`, trims, lowercases; `placeCommand`/`replaceCommand`/`removeCommand`/`fetchCommand`/`fetchCommandNames` all normalize before registry access; `isValidCommandName` enforces kebab `[a-z0-9][a-z0-9-]*` + meta-flag-token collision rejection via `fetchMetaFlags()`.

### `getEntry("$ ur-07-command")` → `getEntry("ur-07-command")` change — VERIFIED CORRECT

`placeCommand("$ ur-07-command", …)` normalizes to bare key `"ur-07-command"` before `COMMAND_REGISTRY.register(...)` (TerminalModule.java:296-309). `RegistryModule.getEntry(String)` (:1110-1135) performs a RAW `ENTRIES.get(keyedEntryId(key))` lookup with NO normalization — the old `"$ ur-07-command"` key would deterministically miss. The fix is required and correct under loop-01's canonical-bare-key semantics (command-contract.md §1.1).

### Ownership verification

- `InterruptCommandTest.java` — already migrated by cmd-01 (verified: `RecordingTerminal implements LxTerminalInt` with `invokeCommand(TerminalCommandInvocation)`, `fetchCommandNames()`; no old-interface remnants). Correctly NOT touched by test-01.
- `CommandSetterModuleTest.java:225-285` — `RecordingTerminal` still implements OLD `invokeCommand(String)` (:262) and an old-contract `void processing()` stub (:210); correctly deferred to test-04 (depends_on cmd-05). Out of test-01 scope per assignment.
- `TerminalCommandControllerModuleTest.java` — still imports deleted `LxInterruptibleCommandInt`/`LxNonInteractiveCommandInt` (:6-7); engine-05's rewrite per command-line-engine.md. Correctly untouched.

### Reviewer-produced verification (independent re-run)

- `javac -nowarn -proc:none -d /tmp/t01-classes -cp target/classes:target/test-classes:<mvn deps> -sourcepath src/main/java:src/test/java` on all 5 touched test files → **EXIT 0, zero diagnostics**.
- JUnit Platform launcher 6.1.3 (`/tmp/t01-run/RunTests`, classpath `/tmp/t01-classes` shadowing) over the 5 classes → **83 tests found, 83 successful, 0 failed** (TerminalCommandContractTest 25, TerminalModuleTest 33, RegistryBootstrapModuleTest + TerminalKeepAliveModuleTest 21, RuntimeDegradedModeIntegrationTest 4). Independently reproduces the implementer's 83/83 claim.

### Style conformance

- Import header `// java` / `// mvn` / `own` sections present and ordered; UPPER_SNAKE section banners; 4-space indent; anonymous classes for test doubles; lambdas appear ONLY inside `assertThrows` Executable args — the established JUnit idiom already used across the repo's test tree (e.g. `EnvironmentModuleTest.java:150`); production no-lambda rule does not apply to tests.
- Hermetic design confirmed: `TerminalCommandContractTest` touches no `ModuleManager`/`TerminalModule` state.

## Findings

None blocking. All acceptance criteria met:

1. ContractTest covers every checklist item: EMPTY/copy-on-construct/unmodifiable/ordered args/null→empty/maskedSegment default; segment/chain null degradation + maskedLine gate joining (` && `, ` &&* `, FIRST→space); docs `empty()`/`DEFAULT_GROUP`/null-group→default/list immutability; argSpec aliases/required/positional/sensitive; LxCommandInt defaults (interrupt no-op, fetchInteractiveInput=true, fetchCommandDocs simple-name, execute bridges, null-result/throwable→EXCEPTION); meta-flag outcome factories + context null tolerance.
2. TerminalModuleTest +5 verified present and semantically correct against `normalizeCommandName`/`isValidCommandName`/`placeMetaFlag` source.
3. All 3 anonymous-impl compile-breaker migrations correct (new `processing(TerminalCommandInvocation)→ProcessingResult<Boolean>` + explicit `fetchInteractiveInput(){return false;}`); the `getEntry` key fix verified against actual registry semantics.
4. Ownership boundaries respected (InterruptCommandTest=cmd-01 landed; CommandSetterModuleTest→test-04; TerminalCommandControllerModuleTest→engine-05).
5. 83/83 green independently reproduced by reviewer.
6. Style conforms.

## Non-blocking observations

- O1: `testChainNullAndEmptySegmentsTolerated` asserts `fetchSegments().size()==2` for a list containing a null element — this pins the copySegments null-element passthrough behavior; consistent with implementation, noted only as a deliberate contract pin.
- O2: `maskedLine()` skips a null segment WITHOUT emitting its gate token, but a segment AFTER a null still emits its own gate — tolerated per javadoc; test does not cover the post-null-segment case. Informational only.

## Re-review required?

No. Step is complete; test-02..05 and the consolidated mvn gate (test-05) remain downstream.
