# Critic verdict — ecosystem correctness lens (round 2)

- Lens: **ECOSYSTEM CORRECTNESS**
- Plan reviewed: `plan/terminal-rework/` revised plan as of 2026-12-22 (PLAN.md + all `sections/*.md` + `STATUS.md`; prior verdict `reviews/critic-ecosystem.md`)
- Reviewer: critic subagent (read-only; evidence verified against `sdks/core` working tree)
- Verdict: **CHANGES**

## Prior-finding disposition

| Prior | Status | Evidence |
|---|---|---|
| F1 adapter unowned | **RESOLVED (with residual nit → N4)** | engine-04b (`command-line-engine.md:402-413`) owns `TerminalProgressCommandAdapter` migration; §2.1 (`verification-publication-docs.md:42`) reclassifies its test as rewritten-by-engine-04b. Residual: test file absent from engine-04b `touches`/`outputs`/acceptance — see N4. |
| F2 test inventory | **PARTIALLY RESOLVED → N3** | All 3 files now in §2.1 (`verification-publication-docs.md:35-37`). But no step `touches`/`outputs` claims them — see N3. |
| F3 lookup-first routing | **RESOLVED IN INTENT, NEW DEFECT → N1** | R4 conservative routing adopted (`engine-open-questions.md:28-31`, `command-line-engine.md:267-275`, `terminal-loop.md:118-128`, loop-01 goal). But §1.4 step ordering reintroduces the hazard — see N1. |
| F4 docs under-scoped | **PARTIALLY RESOLVED → N2** | docs-01/02 touches expanded (~20 pages claimed) but ~13 grep-verified files still uncovered — see N2. |
| F5 kebab note | **RESOLVED** | loop-06 REQUIRED content note (c) (`terminal-loop.md:381`) + docs-02 migration.md scope cover the kebab-name constraint. |

## Findings (ordered by severity)

### N1 — HIGH (new): §1.4 routing order lets parse-rejection and step-3 dispatch bypass the interactive-active guard — F3 hazard persists in narrower form

- **Plan location**: `sections/terminal-loop.md:104-128` (§1.4 numbered steps 2-4) and the §2 sketch (`:229-236`); contrast `sections/command-line-engine.md:266-275` (§6, correct intent).
- **Evidence**: §1.4 orders operations as: (2) `parse(line)` → "Parse/validation failure → print error, capture `\"invalid\"`, **done**"; (3) "chain non-empty AND `fetchCommand(firstSegment)` != null → command path"; (4) only THEN "if `hasActiveInputCommand()` … non-`$` lines … go to `writeCommandInput` FIRST". Two defects:
  1. **Parse/validation REJECT short-circuits before the interactive-active check.** Parser rule 5 (`command-line-engine.md:74-77`) rejects missing-required/overflow args and unknown `--x` flags. While an interactive command holds the slot, an answer whose first token coincides with a registered command name (e.g. consumer answer `env --prod`, `start extra`, or any >64-token answer) is REJECTed → printed as invalid → **never delivered to `writeCommandInput`**. Today's code (`TerminalModule.java:444-468`) routes EVERY non-`$` line to `writeCommandInput` while `activeInputCommand` with zero parsing — R4 promised "today's exact behavior" but the revised order does not deliver it.
  2. **Step ordering is ambiguous/contradictory for resolved names.** Step 3 dispatches ANY resolved first segment to the command path before step 4's guard is stated; the saving clause ("lookup-first … applies ONLY when no interactive command is active") is buried at the END of step 4. A literal sequential reading re-creates the exact F3 hijack: answering `help`, `env`, `start`, `stop` (all registered core names) to a consumer prompt would invoke the command. `command-line-engine.md:267-271` states the correct rule but §1.4 — the file the loop-01 implementer actually edits — does not encode it as an ordered guard.
- **Ecosystem weight**: ~39 QRE interactive prompt files + feature-engine `TerminalInputReader` consumers + MDC prompts all depend on unfiltered answer delivery; the whole point of R4 was zero consumer-visible routing change while interactive commands run.
- **Precise correction**: rewrite §1.4 as an explicit ordered guard: (a) continuation accumulation; (b) capture-kind resolution; (c) **if `hasActiveInputCommand()` AND line is not `$`-prefixed AND contains no top-level `&&`/`&&*` → `writeCommandInput(rawLine)` and RETURN — before any parse/validation**; (d) `$`-prefixed or otherwise command-intended lines → parse → command path; (e) no interactive command → parse → resolved-chain command path | invalid. Parse/validation failure must NEVER preempt (c). Mirror the same ordering in the §2 sketch and add a loop-01/engine-05 acceptance line: "an interactive-command answer that fails command-line validation (unknown flag, token cap, arg overflow) is still delivered verbatim to `writeCommandInput`".

### N2 — MEDIUM (residual F4): ~13 docs files with deleted-interface references remain outside docs-01/02 `touches`

- **Plan location**: `sections/verification-publication-docs.md:140` (docs-01 touches), `:153` (docs-02 touches).
- **Evidence**: `grep -rln "LxNonInteractiveCommandInt\|LxInterruptibleCommandInt\|TerminalProgressCommandAdapter" docs expl` returns 26 files. Covered: terminal/README mirrors, `api/interfaces/{commands,terminal}.md`, `components/TerminalProgress.md` + `core/terminal/*`, usage/operations terminal pages (loop-06), migration.md ×2, progress arg pages, expl/*, `consumer-bootstrap.md`, `architecture/README.md`, `output-and-progress-conventions.md`, `module-dependency-graphs.md`. **Still uncovered** (each verified to contain a deleted-interface/adapter reference):
  - `docs/2.0.0/architecture/module-orientation.md`, `docs/architecture/module-orientation.md`
  - `docs/2.0.0/conventions/command-naming.md`, `docs/reference/conventions/command-naming.md`
  - `docs/2.0.0/getting-started.md`, `docs/guides/getting-started.md` (live `implements LxNonInteractiveCommandInt` example, `:156-180`)
  - `docs/2.0.0/integration/README.md`, `docs/guides/integration/README.md`
  - `docs/2.0.0/known-issues.md`, `docs/operations/known-issues.md`
  - `docs/2.0.0/usage/progress-and-messages.md`, `docs/guides/progress-and-messages.md` (old adapter recipe)
  - `docs/testing/guarantees-registry.md`
  - `docs/2.0.0/architecture/README.md` (mirror of covered `docs/architecture/README.md` — confirm mirror coverage is explicit, not assumed)
- **Impact**: unchanged from F4 — pages teaching deleted interfaces stay live and wrong; docs gate freshness + "doc describing unlanded/deleted behavior is a defect" rule.
- **Precise correction**: adopt the original F4 sweep criterion verbatim as a docs-01 or docs-02 acceptance item: "zero remaining references to `LxNonInteractiveCommandInt`, `LxInterruptibleCommandInt`, or old `TerminalProgressCommandAdapter`/`processing()` signatures in `docs/`+`expl/` outside migration-history sections" — and either list the ~13 files in `touches` or state that the sweep covers them by criterion.

### N3 — MEDIUM (residual F2): the 3 newly inventoried test files have no owning step

- **Plan location**: `sections/verification-publication-docs.md:35-37` (§2.1 rows) vs step `touches`: test-01 (`:77` TerminalModuleTest + new file only), test-02 (`:89` editor/builder tests), test-03 (`:101` reload), test-04 (`:113` available_commands + CommandSetterModuleTest), engine-05 (`:421` engine tests + controller test), prog-03.
- **Evidence**: `RegistryBootstrapModuleTest.java:155,186`, `TerminalKeepAliveModuleTest.java:98`, `RuntimeDegradedModeIntegrationTest.java:327` each contain anonymous old-contract `LxCommandInt` impls — they break test-compilation but appear in NO step's `touches`/`outputs`. test-05 is verification-only (`touches: []`, `:125`) and cannot author rewrites.
- **Impact**: `mvn clean verify` at test-05 fails on test-compile with no step responsible for the fix — the exact crack F2 identified, narrowed but not closed.
- **Precise correction**: assign ownership — natural fit is test-01 (registry/lifecycle-adjacent) or an explicit sweep row; add the three paths to that step's `touches` and an acceptance line ("anonymous impls migrated to `processing(TerminalCommandInvocation)→ProcessingResult<Boolean>`").

### N4 — LOW (residual F1): engine-04b does not claim the adapter's TEST file

- **Plan location**: `sections/command-line-engine.md:402-413` (engine-04b `touches`/`outputs`/`acceptance`) vs `verification-publication-docs.md:42` ("OWNED by planner-A engine-04b … rewritten there").
- **Evidence**: engine-04b `touches` lists `TerminalProgressCommandAdapter.java` but not `core/src/test/java/io/github/dp3510/core/terminal/tools/TerminalProgressCommandAdapterTest.java`; `goal`/`acceptance` mention the adapter migration but never the test rewrite (only §6 prose `:290` says "its test updated").
- **Precise correction**: add the test file to engine-04b `touches` + an acceptance bullet ("`TerminalProgressCommandAdapterTest` rewritten to the new contract"). Trivial edit; prevents the file falling between engine-04b and test-05.

### N5 — LOW (new): undeclared-arg rejection is an undocumented consumer-visible behavior change

- **Plan location**: `sections/command-line-engine.md:74-77` (positional overflow → REJECT; unknown `--x` → REJECT) vs docs-02 acceptance (`verification-publication-docs.md:156`).
- **Evidence**: today dispatch is name-only — `$ mycommand anything at all` silently ignores extra tokens (`TerminalModule.java:460-462` → `invokeCommand` name lookup). Post-rework, consumer commands migrated with default `fetchCommandDocs()` (no declared args) will REJECT any typed args/flags as parse errors. This is arguably correct/honest, but it IS a behavior change every consumer inherits silently; the migration.md acceptance list does not mention it.
- **Precise correction**: add one bullet to docs-02 acceptance: "migration.md documents that undeclared args/flags are now rejected at parse time (previously ignored) and that commands must declare `TerminalCommandArgSpec`s to accept typed input."

### N6 — LOW (nit): PLAN.md env-knob surface under-lists the 9 knobs

- **Plan location**: `PLAN.md:82`.
- **Evidence**: PLAN lists `TERMINAL_HISTORY_MAX_SIZE`, `TERMINAL_MAX_CHAIN_SEGMENTS`, `TERMINAL_MAX_SEGMENT_TOKENS`, `TERMINAL_APPROVAL_MAX_ATTEMPTS` + "editor knobs per line-editor.md". The authoritative 9-knob table (`terminal-loop.md:289-301`, `command-line-engine.md:311-317`) additionally includes `TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS`, `TERMINAL_COMMAND_TRACKER_MAX_ENTRIES` (both new in R3) and names the 4 editor knobs (`TERMINAL_COMPLETION_MAX_ROWS`, `TERMINAL_COMPLETION_MAX_CANDIDATES`, `TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS`). PLAN is the summary of record; sync it.

## Verified-as-sound this round (no action)

- **`fetchInteractiveInput()` default `true` is correct** — verified against `TerminalCommandControllerModule.java:97` (`instanceof LxNonInteractiveCommandInt` ⇒ bypass slot): absence of the marker meant "occupies slot", so default-true is exact BC; former-marker implementers must override `false` — migration trap documented in contract §1.3, builtin-commands §3 (all 28 classified; `ld-ntw-sec`→false fix), loop-06 note (b). All 28 built-ins + adapter + controller are covered by cmd-01..05/engine-04b (grep-verified no other main-source impls).
- **Supplied-args approval trigger (R1)** — consistent across contract/engine/loop/builtin sections; hybrid arg-or-prompt design keeps `env-var`/`env-edit`/`log-audit` semantics; `env-edit value` sensitive masking has a dedicated acceptance (cmd-04 + engine-03/05).
- **`awaitCommandCompletion` invocationId-keying (R3)** — unique-per-dispatch id, bounded evicting map, timeout→`&&`-failure, concurrent-chain interactive-slot rejection is immediate-not-deadlock; contract §1.7 + engine §5 + engine-05 acceptance all aligned.
- **contract-03→test-01 merge (R8)** — STATUS table and test-01 goal consistent; `TerminalModuleTest` sole ownership by loop-01 preserved.
- **`$`-alias normalization, getScanner retention, legacy-line scoping, japicmp/BackwardCompatibilityTest** — prior round's verified-sound claims unaffected by revisions.

## Open questions / unverified assumptions

- `TerminalCommandInvocation.EMPTY` uses `invocationId="programmatic"` — if `awaitCommandCompletion` is ever invoked on programmatic dispatches, same-id dispatches would collide in the tracker map. Chain executor only sees parser-assigned ids so this is latent; worth a javadoc note, not blocking.
- Whether consumer interactive prompts will ever legitimately need bare command-name answers is moot under N1's required fix (conservative routing removes the question entirely).
