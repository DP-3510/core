# Open questions / autonomous decisions — terminal-rework (planner-A scope)

User is away; autonomy granted (STATUS.md 2026-12-22). Critics returned
CHANGES; orchestrator rulings R1-R9 applied 2026-12-22. Items below are now
RESOLVED unless marked OPEN.

## Resolved by orchestrator rulings (2026-12-22 critic round)

- **Approval trigger (was implicit)** → R1: approval gates on SUPPLIED
  non-meta args in the invocation — bare invocation of an arg-bearing
  command needs none; `help <cmd>`-style supplied args DO trigger. Docs
  note assigned to loop-06.
- **Secret sanitization (was Q4)** → R2 PROMOTED to acceptance criteria:
  `sensitive=true` ArgSpec values masked in approval echo, `--change-args`
  echoes, `maskedSegment`, and command-kind session capture. Verified:
  `TerminalSessionCaptureControllerModule.sanitizeCapturedText:666-682`
  strips ONLY ANSI/C0 — masking hooks in `TerminalModule` capture call site
  (loop-01), NOT the sanitizer. engine-05 has explicit masking tests.
  Pre-existing verbatim `command-answer` capture documented as known gap.
- **`&&` outcome + concurrency (was Q1 partially)** → R3: chains MAY run
  concurrently (own thread each); `awaitCommandCompletion` keyed by UNIQUE
  `invocationId` (not command name — duplicate-name collision fixed);
  bounded invocationId→Thread map with eviction on completion;
  `TERMINAL_COMMAND_TRACKER_MAX_ENTRIES`=64; timeout→`&&`-failure;
  `TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS`=300000. `processing()` still returns
  `ProcessingResult<Boolean>` as the outcome signal (kept — critics did not
  veto; it IS the && gate).
- **Routing (was Q2)** → R4 CONSERVATIVE: while `hasActiveInputCommand()`,
  non-`$` lines go to `writeCommandInput` FIRST (today's exact behavior);
  lookup-first bare dispatch only when no interactive command active;
  `$`-prefix remains the command escape hatch during interactive commands.
- **`fetchInteractiveInput()` default (was Q5)** → R5: DEFAULT TRUE —
  preserves today's slot semantics exactly; former
  `LxNonInteractiveCommandInt` implementers MUST override `false` (all 28
  built-ins do). Migration trap documented for consumers (loop-06).
- **`TerminalProgressCommandAdapter`** → R6: compile break assigned to
  engine-04b (migrated to new contract + test updated).
- **`TerminalMetaFlagOutcome`** → C4-F8 resolved: immutable DTO (not enum) —
  `apply` must carry patchedInvocation/helpText/message payloads.
- **`contract-03` ≡ `test-01`** → R8: contract-03 DELETED, merged into
  planner-B's test-01; `TerminalModuleTest` rewrite owned solely by loop-01.
- **Unsatisfiable mvn gates** → R7: contract-01..engine-04b + config-01 use
  INSPECTION-based acceptance; consolidated mvn gates at engine-05
  (deps += cmd-05), loop-01 (deps += cmd-05), test-05.
- **Step split** → R9: engine-04 → engine-04a (chain executor) + engine-04b
  (controller rework + adapter migration).
- **Dep cleanup** → R9: config-01 depends_on [] (no contract types);
  engine-02 depends_on [contract-02] only.
- **Editor wiring ownership** → R8: loop-01 does NOT wire
  `setInteractiveInputActiveSupplier`/`setHistorySuppressed` — editor-04
  (planner-B) is sole owner incl. its 2 `TerminalModule.start()` lines
  (touches-overlap noted for sequencing).
- **fetchCommandNames touch split** → R8: contract-04 declares interface
  signature + DTO fields only; loop-01 implements in TerminalModule.

## Resolved in critic round 3 (2026-12-22, final)

- **Routing guard ordering (C1r2-N1)** → `hasActiveInputCommand()` guard
  moved BEFORE parse/validation in terminal-loop §1.4 (step 1) — interactive
  prompt answers can never be eaten as `invalid` or hijack dispatch, even
  when they would fail parsing or match a command name.
- **Dep cycle (C3r2-1)** → `cmd-05` removed from loop-01 depends_on
  (cmd-05→cmd-01→loop-01 cycle); loop-01 acceptance is inspection-based.
- **config-01 dep (C3r2-4)** → depends_on `[contract-01]` (TerminalStatsCommand
  is an LxCommandInt; contract-02/04 not needed).
- **engine-05 dep (C3r2-5)** → += `editor-04` (approval controller calls
  `setHistorySuppressed` created by editor-04).
- **Docs deps (C3r2-5)** → loop-06 += `editor-04`, `editor-05`; docs-01 needs
  same edges (planner-B relay).
- **awaitCommandCompletion lifecycle (C4r2-N2 + C2r2-3)** → PINNED in
  contract §1.7: completed entries RETAINED until awaited or cap-evicted
  (completion never evicts); single-awaiter per invocationId;
  `"programmatic"`/untracked ids return immediately (non-blocking);
  outcome map (invocationId→ProcessingResult) same cap+retention rule.
- **Chain-level masking (C2r2-2)** → `TerminalCommandChain.maskedLine()`
  added to contract §1.4 + engine-01 acceptance + engine-05 test row +
  loop-01 capture path.
- **Adapter test ownership (C3r2-6/C1r2-N4)** → `TerminalProgressCommandAdapterTest`
  rewrite explicitly in engine-04b touches/acceptance.
- **Stale "(open question Q4)" tag** → removed from command-line-engine §4.4
  (Q4 resolved via R2).

## Still OPEN (unchanged, for critics/user)

- **Q3 — `--change-args` grammar**: requires ≥1 `--arg value`/`--arg=value`/
  `-a v` pair per use; repeatable; re-renders + re-prompts; never
  self-approves; no free-edit mode. Veto point: user may want free-form
  arg-line editing at the prompt.
- **Q8 — `&&*` waits for completion** (bash `;` semantics): both operators
  sequential; `&&*` only skips the success gate. Veto point: if `&&*` was
  meant fire-and-forget parallel.
- **Q9 — approvals up-front per chain**: all supplied-arg segments approved
  in order before chain thread starts (lazy mid-chain approval rejected —
  input-routing state machine risk). Veto point: bash-style lazy prompting.
- **Q12-adjacent — continuation fragment capture edge**: simple-mode `\`
  fragments are captured verbatim per-fragment as `"command"` BEFORE parse;
  a secret split across a continuation could leak via fragment capture —
  accepted edge, documented in terminal-loop §1.4 (maskedSegment covers the
  joined line only).

## Resolved earlier (2026-12-22 first ruling round — kept for traceability)

- Interactive hybrid (ruling 1): args AND prompts coexist; approval =
  supplied args (now R1-refined); `ld-ntw-sec` → non-interactive fix.
- `$ help` group-aware tables via `TerminalCommandDocs.group` (ruling 2).
- loop-02/03/04/05 deleted; cmd-01..05 own built-ins (ruling 3).
- config-01 owns ALL 9 TERMINAL_* knobs + term-stats (ruling 4; count
  corrected 7→9 — 5 engine + 4 editor).
- Simple-mode `\` continuation via loop-level accumulation (ruling 5).
- Dual history suppression kept (ruling 6).
- contract-04 bundle adopted: fetchCommandNames + docs.group + argSpec.sensitive.
