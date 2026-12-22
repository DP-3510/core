# Critic verdict r2 — terminal-rework

- Lens: CONTRACT IMPLEMENTABILITY + VERIFICATION REALISM (round 2, focused re-critique)
- Plan version reviewed: PLAN.md + all `sections/*.md` + `STATUS.md` as of 2026-12-22 (post R1-R9 + C2 rulings)
- Prior verdict: `reviews/critic-contract.md` (CHANGES, F1-F8)
- Verdict: **CHANGES** — all prior findings resolved or adequately addressed, but the R5 default-flip introduced one new spec inconsistency in the built-in command section, plus one residual `awaitCommandCompletion` retention ambiguity.

## Prior-findings re-verification

| Prior finding | Status | Evidence |
|---|---|---|
| F1 adapter unowned | RESOLVED | engine-04b owns `TerminalProgressCommandAdapter` migration (command-line-engine.md:284-290, 402-413); test correctly moved to rewrite list (verification-publication-docs.md:42). |
| F2 same-file dep edges | RESOLVED | editor chain serialized editor-02→03→04→05 (line-editor.md:446,462,476); contract-04/loop-01 overlap resolved by touch-split — contract-04 declares `fetchCommandNames()` signature only, loop-01 implements it in `TerminalModule.java` and already `depends_on: [contract-04]` (terminal-loop.md:366). |
| F3 awaitCommandCompletion underspecified | MOSTLY RESOLVED — residual N2 below | invocationId keying, bounded map (64), eviction, timeout→`&&`-failure, both new knobs now specified (command-contract.md:322-351, command-line-engine.md:316-317,329-236). |
| F4 fetchInteractiveInput default | RESOLVED at contract level — but see NEW N1 | default `true` with migration rationale (command-contract.md:98-110,145-175); docs note assigned to loop-06 (terminal-loop.md:381). |
| F5 surefire glob | RESOLVED | `-Dtest='*CommandTest,CommandSetterModuleTest'` (verification-publication-docs.md:116); `-Dtest` simple-name patterns are valid surefire syntax. |
| F6 approval/interactive-slot + trusted invokeCommand | RESOLVED | documented at terminal-loop.md:133-139 (starvation + `$` escape hatch + trusted bypass; no deadlock confirmed by trace). |
| F7 fetchFooterBlockDrawn | RESOLVED | added to §2.3 geometry list (line-editor.md:156-160) and editor-02 acceptance (:435). |
| F8 TerminalMetaFlagOutcome | RESOLVED | pinned as immutable DTO with `Kind{CONTINUE,SHOW_HELP,REJECT}` + payloads (command-contract.md:252-258); contract-02 acceptance matches (:435). |

## New findings (severity-ordered)

### N1 — HIGH: `fetchInteractiveInput()` default-true contradicts builtin-commands.md §3 — the 24 non-interactive built-ins + `term-stats` have no mandated `false` override

- Plan location: `sections/builtin-commands.md` §2 rewrite template (:89-103) and §3 table (:137-143); `sections/terminal-loop.md` §3 (:256-261); `sections/command-contract.md` §1.3 (:145-175).
- Evidence: ruling R5 flipped the default to `true` (command-contract.md:108-110 — `default boolean fetchInteractiveInput() { return true; }`). But builtin-commands.md §3 still lists "all other 24 built-ins (+ `term-stats`) | `false` **(default)**" (:143) — "(default)" is now factually wrong: `false` requires an explicit override. The §2 rewrite template shows only `processing` + `fetchCommandDocs`, no `fetchInteractiveInput` override. No cmd-* step acceptance criterion requires it: cmd-01 (:246-248), cmd-02 (:260-262), cmd-03 (:274-276) mention only signatures/docs/interactive pickers; only cmd-04 names `ld-ntw-sec`→false (:283). `config-01`'s `TerminalStatsCommand` spec (terminal-loop.md:351-358) likewise never mentions `fetchInteractiveInput`.
- Consequence if implemented literally: all ~25 arg-less commands inherit `fetchInteractiveInput()==true` → each occupies the single interactive slot. While e.g. `rb-modules` or `all-stats` runs, `hasActiveInputCommand()` is true → per ruling R4 conservative routing, every non-`$` typed line is fed to `writeCommandInput` instead of dispatching — the REPL appears to ignore commands for the duration. This is exactly the misclassification class the plan fixed for `ld-ntw-sec`, replicated 25×.
- Correction required: (a) fix §3 table — change "`false` (default)" to "`false` (explicit override required — default is `true` per R5)"; (b) add `fetchInteractiveInput()` override to the §2 rewrite rules and to cmd-01/02/03/04 + config-01 (`TerminalStatsCommand`) acceptance criteria ("non-interactive commands explicitly return `false`"); (c) optionally have cmd-05's setter test assert `fetchInteractiveInput()==false` for the 25 non-interactive registrations (it already asserts "interactive flags" — make the expectation explicit).

### N2 — MEDIUM: `awaitCommandCompletion` post-completion retention semantics still ambiguous — fast commands can race to false `&&`-failure

- Plan location: `sections/command-contract.md` §1.7 (:322-351); `sections/command-line-engine.md` §5 (:229-236).
- Evidence: the javadoc says the bounded map is "invocationId→Thread; entries are EVICTED on completion … an evicted-before-await entry reports timeout". Two readings conflict: (a) entry removed the moment the command thread finishes → a non-interactive command that completes between `startCommand` returning and `awaitCommandCompletion` being called has NO entry → reports timeout → `&&` successor skipped despite success; (b) completed entries persist until cap eviction ("oldest-completed-first") → await works post-completion. The chain executor (engine-04a) calls `startCommand` then `awaitCommandCompletion` back-to-back on the chain thread — the race window is small but real, and concurrent chains (R3) make eviction-under-load plausible. The separate "dispatch-outcome map keyed by invocationId" mentioned at command-line-engine.md:282-283 suggests a second structure exists, but the contract text never reconciles the two maps.
- Correction required: pin the lifecycle in contract-02's javadoc: e.g. "a dispatch entry is retained after thread completion (holding Thread + captured outcome) until it is consumed by `awaitCommandCompletion` or evicted by the size cap; eviction-before-await ⇒ timeout/false". Also state whether await consumes/removes the entry (single-awaiter assumption) and how `invokeCommand`/programmatic dispatch interacts with the map (`EMPTY`'s `"programmatic"` id could collide across concurrent programmatic calls — either exempt programmatic dispatches from tracking or give them unique ids).

### N3 — LOW: `--change-args` with zero supplied args is silently inert; `help <cmd>` approval is intended but worth an explicit UX note

- Plan location: `sections/command-line-engine.md` §3 (:104-106) + §4 (:113-124).
- Evidence: meta flags are stripped before arg validation, and approval triggers only on ≥1 SUPPLIED non-meta arg. `cmd --change-args` alone supplies no args → no approval prompt → the flag's "forces editable-approval mode" never engages; the segment runs unedited with the flag silently dropped. Similarly `-y` on an arg-less command is harmless but `--change-args`'s documented command-line behavior is unreachable without args. Also note `help env-var` DOES trigger approval (supplied positional) — this is the intended R1 reading and is documented in engine-open-questions.md:11, but loop-06's user docs should call it out since approving a read-only help lookup surprises users.
- Correction required: one sentence in engine §3/§4 — either reject `--change-args` when the invocation has no args ("nothing to change") or document it as a no-op; plus a docs note in loop-06 that `help <cmd>`/arg-supplied read-only commands still prompt.

## Spot-checks of revised acceptance criteria vs real code (all feasible)

1. **engine-04b adapter migration** — verified `TerminalProgressCommandAdapter.java:13` implements `LxInterruptibleCommandInt`, `processing()` is `void` (:107), `interrupt()` already returns `ProcessingResult<Boolean>` (:236-254) and has real cooperative-cancel semantics (`interruptionRequested` → `worker.interrupt()` :177-189). Migration to `processing(TerminalCommandInvocation)→ProcessingResult<Boolean>` is mechanical: `taskFailed`/`joinWasInterrupted` flags give an honest Boolean mapping; `interrupt()` override is a rename of existing code. Feasible in one step.
2. **`awaitCommandCompletion` implementation** — `TerminalCommandControllerModule` already keeps `activeInputCommandThread/Name/command` under `COMMAND_LOCK` (:22-24,106-143) and `waitForActiveCommand` demonstrates the join-with-timeout + interrupt-restore pattern (:213-238). A bounded `ConcurrentHashMap`-style invocationId→entry added beside it is implementable without touching the interactive-slot logic; `executeCommand` (:241-268) is the natural outcome-capture point. Feasible.
3. **test-04 surefire pattern** — `-Dtest='*CommandTest,CommandSetterModuleTest'` matches surefire 3.x simple-class-name wildcard semantics; it will also sweep any `*CommandTest` outside `available_commands/`, which is harmless (they are all being rewritten anyway). Feasible.
4. **Conservative routing (R4)** — `hasActiveInputCommand()` exists (:48-52) and `processTerminalInput`'s current input-first behavior is preserved verbatim per terminal-loop.md:118-128; no new mechanism needed. Feasible.

## Open questions / unverified assumptions

- Whether `awaitCommandCompletion` is single-awaiter (N2) — if two awaiters could exist, entry-consumption semantics matter; currently only the chain executor calls it.
- `TerminalCommandInvocation.EMPTY.invocationId="programmatic"` — collision only matters if programmatic dispatches are tracked; covered by N2's correction.
- `--change-args` bare usage (N3) — could be intentional "prepare for edit" semantics; needs one clarifying sentence either way.

## Recommendation

Focused re-critique after planner revision of N1 (one-line spec fix + acceptance additions across 5 steps) and N2 (javadoc lifecycle pin). N3 can fold into the same revision. No full re-review needed; all other prior findings verified resolved.
