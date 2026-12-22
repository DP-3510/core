# Critic verdict — terminal-rework

- Lens: CONTRACT IMPLEMENTABILITY + VERIFICATION REALISM
- Plan version reviewed: PLAN.md + all `sections/*.md` + `research/*.md` as of 2026-12-22 (STATUS: IN_REVIEW)
- Reviewer: critic subagent (contract/verification lens)
- Verdict: **CHANGES**

## Findings (severity-ordered)

### F1 — BLOCKING: `TerminalProgressCommandAdapter` compile break has no owning step

- Plan location: `sections/command-contract.md` contract-01 (deletes `LxInterruptibleCommandInt`, changes `processing()` signature); `sections/builtin-commands.md:113` (mentions the class only to exclude it from the 28); `sections/verification-publication-docs.md:44` (lists `TerminalProgressCommandAdapterTest` under "must stay green WITHOUT semantic changes").
- Evidence: `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalProgressCommandAdapter.java:5,13` implements `LxInterruptibleCommandInt`; `:107` declares `public void processing()`. It is a production class outside `available_commands/` — no cmd-* step touches it, and contract-01's `touches` list omits it. Its test (`core/src/test/java/io/github/dp3510/core/terminal/tools/TerminalProgressCommandAdapterTest.java`, 9+ usages) cannot stay green unmodified.
- Correction required: assign the rewrite (`processing(TerminalCommandInvocation)` → `ProcessingResult<Boolean>` + real `interrupt()` override preserving its cooperative-cancel semantics at `:187-189`) to contract-01 or a dedicated step; move `TerminalProgressCommandAdapterTest` from the "no-change" list to the rewrite list in verification-publication-docs.md §2.1/§2.3.

### F2 — BLOCKING: same-file steps lack `depends_on` serialization

- Plan location: `sections/line-editor.md` editor-02/03/05 (all rewrite `terminal/tools/TerminalInputStreamModule.java`); `sections/command-contract.md` contract-04 vs `sections/terminal-loop.md` loop-01 (both touch `terminal/TerminalModule.java`).
- Evidence: editor-03 `depends_on: [config-01]` only (line-editor.md:434) with a note "sequence after editor-02 … implementer rebases" — not encoded as a dependency; editor-05 `depends_on: [config-01]` only (:464) while editing the same file's escape/UTF-8 region. contract-04 `depends_on: [contract-01, contract-02]` (:394) touches `TerminalModule.java` for `fetchCommandNames()` while loop-01 rewrites the same file; the plan text says "implement AFTER loop-01 or fold the method into loop-01's diff" but no `depends_on` edge exists. With up to 4 parallel agents (STATUS.md directive), these pairs will produce conflicting diffs or lost work.
- Correction required: encode serialization — editor-03 depends_on editor-02 (or merge), editor-05 depends_on editor-04, editor-04 already depends editor-03; contract-04 depends_on loop-01 (or explicitly fold `fetchCommandNames()` into loop-01's diff and drop the TerminalModule touch from contract-04).

### F3 — HIGH: `awaitCommandCompletion` contract addition is underspecified

- Plan location: `sections/command-line-engine.md` §5 + Q1 (engine-open-questions.md:15-25), step engine-04.
- Evidence/analysis:
  - It is a NEW abstract method on public `LxCommandControllerInt` (`interfaces/commands/LxCommandControllerInt.java:22`) — every external implementer breaks. The release is already BC-breaking so this is permissible, but the plan never states it; it should be a default method or an explicit documented break.
  - "bounded map keyed by invocation" — key semantics undefined. `TerminalCommandInvocation` is a new DTO; two segments of one chain (or two concurrent chains — nothing prevents a second submitted chain from running its executor concurrently) can dispatch the same command name or equal invocations. Name-keying collides; value-keying needs `equals/hashCode` on the DTO (not specified in contract-01's immutability spec).
  - Timeout semantics unstated: `awaitCommandCompletion(invocation, timeoutMs)` — what the chain executor does on timeout (skip? fail segment? kill?) is unspecified, yet `&&` gating depends on the outcome.
  - Non-interactive commands currently register nowhere in the controller (`TerminalCommandControllerModule.java:255-266` only tracks the interactive slot) — the plan acknowledges new tracking is needed but not the eviction policy for the bounded map.
- Correction required: specify (a) default-vs-abstract decision, (b) dispatch-token/identity keying immune to duplicate names and concurrent chains, (c) bounded-map eviction, (d) timeout → outcome mapping for `&&`, (e) concurrent-chain policy (at minimum: document that a second chain's interactive segment can be rejected mid-chain by `startCommand`'s slot check at `:107`).

### F4 — MEDIUM: `fetchInteractiveInput()` default inverts today's interactivity default

- Plan location: `sections/command-contract.md` §1.3, `sections/builtin-commands.md` §3.
- Evidence: today `nonInteractiveCommand = command instanceof LxNonInteractiveCommandInt` (`TerminalCommandControllerModule.java:97`); a plain `LxCommandInt` NOT implementing the marker OCCUPIES the interactive slot. New `default boolean fetchInteractiveInput() { return false; }` makes the default non-interactive — a silent semantic inversion for consumer commands that implement plain `LxCommandInt` and read `ModuleManager.getScanner()` (the exact pattern in QRE's interactive files). Core's 3 interactive built-ins are handled, but the migration consequence is not called out.
- Correction required: explicit migration note in docs-02 + javadoc on `fetchInteractiveInput()` stating the inversion (marker-present = non-interactive today; default-false = non-interactive after; consumers must override to `true` to keep slot semantics).

### F5 — MEDIUM: verification command glob is likely invalid

- Plan location: `sections/verification-publication-docs.md:112` — `mvn -f core/pom.xml test -Dtest='io.github.dp3510.core.terminal.available_commands.**'`.
- Evidence: surefire `-Dtest` accepts class-name patterns/wildcards, not recursive `**` package syntax (that syntax applies to scan includes). The pattern will fail loudly rather than silently pass, but the stated command is wrong.
- Correction required: replace with a verified pattern (e.g. `-Dtest='*CommandTest'` scoped by package, or `-Dtest='io.github.dp3510.core.terminal.available_commands.**.*Test'` only after confirming surefire 3.7.0 semantics — safest is the simple wildcard).

### F6 — LOW: approval/interactive-slot interplay and trusted `invokeCommand` undocumented

- Evidence (traced, no deadlock found): approval runs on the terminal thread inside `processTerminalInput` before `startCommand` — it never holds `COMMAND_LOCK` and reads answers via the same `terminalScanner.nextLine()` (`TerminalModule.java:422`); `startCommand`/`writeCommandInput` take `COMMAND_LOCK` only briefly (`TerminalCommandControllerModule.java:106,166`). So no ABBA deadlock. However: while the approval sub-loop blocks in `nextLine()`, a concurrently ACTIVE interactive command starves — its answers are consumed as approval answers. Also `invokeCommand(TerminalCommandInvocation)` bypasses approval/arg-validation entirely (programmatic path) — reasonable, but undocumented.
- Correction required: one paragraph in command-line-engine.md §4/§6 documenting (a) input starvation of a concurrently active interactive command during approval, (b) `invokeCommand(invocation)` as a trusted programmatic bypass of the approval gate.

### F7 — LOW: `fetchFooterBlockDrawn()` omitted from the geometry diff

- Plan location: `sections/line-editor.md` §2.3.
- Evidence: the plan extends `hasDrawnFooterRowUnsafe()`/`markFooterRowsErasedUnsafe()`/`drawnFooterRowCount` but not the public `fetchFooterBlockDrawn()` (`TerminalInputStreamModule.java:131-135`), which `ConsoleControllerModule` consults at 6+ sites (`:359,468,532,617,632,679,700,814,830`). It is probably covered transitively (`inputLineDrawn` is true whenever completion rows are visible), but the plan should state that explicitly rather than leave it to the implementer.
- Correction required: add `fetchFooterBlockDrawn()` to the §2.3 touched-method list with the reasoning.

### F8 — LOW: `TerminalMetaFlagOutcome` shape left undecided at contract level

- Plan location: `sections/command-contract.md:226` — "enum or small DTO".
- Evidence: contract-02 must pin this before engine-02 (flag impls) and engine-03 (approval controller) implement against it; leaving it open invites divergent assumptions.
- Correction required: pick one in contract-02's spec (DTO recommended — `SHOW_HELP` needs a docs payload, `REJECT` needs a message).

## Verified-OK claims (no action needed)

- `$`-alias normalization is implementable: `normalizeCommandName` (`TerminalModule.java:481-492`) is the single choke point for fetch/place/replace/remove/invoke; stripping one leading `$` + whitespace post-trim/lowercase is a ~5-line change. Verified against ALL consumer `placeCommand`/`replaceCommand` names across `~/Projects/Repositories/own` — the only non-kebab anomaly is `"$ Mixed-Case-Command "`, which normalizes to valid `mixed-case-command`; the `[a-z0-9][a-z0-9-]*` enforcement is safe for all known registrations.
- `RegistryModule.getRegisteredKeys()` (`RegistryModule.java:1035-1052`) returns a `LinkedHashSet` copy under `MUTATION_LOCK` — snapshot-safe for `fetchCommandNames()`.
- Editor deferred submit is feasible: `submitLine()` (`TerminalInputStreamModule.java:515-553`) is the sole writer of `pendingLine`; gating it on a trailing-`\` check in the Enter branch (`:309-314`) supports continuation without touching the Scanner seam. TAB (byte 9) is genuinely dropped today (`:333` requires `>=32`).
- Footer geometry extension is sound: `drawnFooterRowCount`/`rowsAboveCursor` math (`:590-604`) derives from the drawn-row count, so adding `completionRowsDrawn` composes correctly; `AnsiText.truncate/padRight/fetchVisibleLength` exist (`AnsiText.java:25,42,57,89`).
- Blink claims verified: per-session daemon threads (`TerminalProgressModule.java:547-571`), volatile `frontierCellFilled` (`:51`), `resolveBlinkPeriodMillis` (`:577-589`), width constants (`TerminalProgressLineBuilderModule.java:18-27`, `ProgressModule.java:31-34`, `ProgressModuleBuilder.java:103-106`). The shared-clock design (single-writer volatile phase + snapshot subscriber iteration, no monitor held during callbacks) is race-free and consistent with per-session `RENDER_LOCK` coalescing.
- `processing(TerminalCommandInvocation)` → `ProcessingResult<Boolean>` bridges coherently: `LxExecutableInt.execute()` already returns `ProcessingResult<Boolean>`; default `interrupt()` merge is clean (controller calls it only for the active interactive command — same coverage as today's `instanceof` check at `:182-183`).
- `fetchInteractiveInput()` adequately replaces `LxNonInteractiveCommandInt` semantically (inversion is correct; see F4 for the default-flip caveat).
- Headless verification is realistic: `TerminalModuleTest` already drives `terminal.start()` over `PipedInputStream`/`System.setIn` and injects `ConsoleControllerModule` with byte arrays; `TerminalInputStreamModuleTest` uses `ByteArrayOutputStream` capture — approval/editor tests can be hermetic with injected answer sources (engine-03 correctly forbids `System.in` reads inside the controller).
- Build commands verified: surefire `excludedGroups=slow,concurrency,integration` (`core/pom.xml:53,239`), `-Pconcurrency-tests` profile exists (`:459-466`), CI runs `mvn -B -ntp -f core/pom.xml clean verify` (`.github/workflows/ci.yml:56`), `bash tools/docs/check-docs.sh` exists, JUnit5 + `-Xlint:all -Werror` confirmed.
- `BackwardCompatibilityTest` pins nothing in `interfaces/commands`/`interfaces/terminal` (verified — only secrets/environment/starter signatures).

## Open questions / unverified assumptions

- Whether surefire 3.7.0 `-Dtest` accepts any `**` form at all (F5) — implementer should verify empirically before test-04.
- Q4 (session-capture sanitizer redacting sensitive arg VALUES) remains an implementation-time verification item — appropriately flagged in the plan, but test-02/engine-05 acceptance should include an explicit redaction assertion.
- Concurrent-chain behavior (F3e) is genuinely unspecified; if the user intended chains to be globally serialized, that needs a plan decision, not an implementer choice.

## Recommendation

Return to planner for revision addressing F1-F3 (blocking/high) and F4-F5 (medium); F6-F8 can be folded into the same revision cheaply. After revision, a focused re-critique of the changed sections suffices — no full re-review needed.
