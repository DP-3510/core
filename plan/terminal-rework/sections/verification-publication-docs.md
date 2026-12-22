# Section — verification, documentation, and publication

Author: planner-B. Status: DRAFT for critic loop.
Evidence: `research/core-terminal-inventory.md` §2.7 (test infra + commands),
§2.8 (docs inventory); `research/ecosystem-consumers.md` §3.9, §4 (consumer
test impact — context only, consumers migrate separately);
`research/prior-art-and-external.md` §2.11 (japicmp advisory, JDK 21,
minimal deps); `core/pom.xml` profiles; `.github/workflows/ci.yml:56,86-90`;
`tools/docs/check-docs.sh`.

## 1. Build / test commands (verified from repo)

| Purpose | Command |
|---|---|
| Full verify (CI parity) | `mvn -B -ntp -f core/pom.xml clean verify` (from repo root; CI `.github/workflows/ci.yml:56`) |
| Unit tests only | `mvn -f core/pom.xml test` |
| Focused single test | `mvn -f core/pom.xml test -Dtest=TerminalModuleTest` |
| Focused package glob | `mvn -f core/pom.xml test -Dtest='io.github.dp3510.core.tools.progress.*'` |
| Docs gate (blocking) | `bash tools/docs/check-docs.sh` (markdownlint + links + mermaid + freshness; CI `ci.yml:86-90`) |
| Concurrency profile (optional, protocol §3) | `mvn -f core/pom.xml -Pconcurrency-tests test` — surefire excludes `slow,concurrency,integration` groups by default (`core/pom.xml:126-129,203-241`); chain-gating/blink-clock concurrency tests may be tagged `concurrency` |
| japicmp BC check | advisory only (`breakBuildOn*=false`, `pom.xml:307-342`) — will REPORT the `LxCommandInt` break but not fail; BC gate is the user's explicit approval (already granted, STATUS.md) |

Java 21 enforced (`maven-enforcer [21,)`, `pom.xml:181`); `-Xlint:all -Werror`
on main sources — new code must be warning-clean.

## 2. Existing tests that MUST be rewritten (compile or semantics break)

### 2.1 Direct contract breakage (removed interfaces / changed signatures)

| Test file | Why |
|---|---|
| `core/src/test/java/io/github/dp3510/core/terminal/TerminalModuleTest.java` | `invokeCommand(String)` → `invokeCommand(TerminalCommandInvocation)`; `$` normalization rules change (test-01 owns rewrite — contract-03 absorbed) |
| `core/src/test/java/io/github/dp3510/core/terminal/TerminalCommandControllerModuleTest.java` | `startCommand(invocation, command)`; `fetchInteractiveInput()` replaces instanceof checks; unconditional `interrupt()` |
| `core/src/test/java/io/github/dp3510/core/setters/CommandSetterModuleTest.java` | all 28 impls new signature; 29th registration `term-stats` verified (owned by config-01, asserted in cmd-05) |
| `core/src/test/java/io/github/dp3510/core/core/RegistryBootstrapModuleTest.java` | anonymous `new LxCommandInt() { void processing() }` impls at `:155` and `:186` break test-compilation (verified) |
| `core/src/test/java/io/github/dp3510/core/lifecycle/TerminalKeepAliveModuleTest.java` | anonymous `LxCommandInt` impl at `:98` breaks test-compilation (verified) |
| `core/src/test/java/io/github/dp3510/core/tools/debugging/RuntimeDegradedModeIntegrationTest.java` | anonymous `LxCommandInt` impl at `:327` (`terminal.placeCommand("$ mat09e-oom-survive", …)`) breaks test-compilation (verified) |
| `core/src/test/java/io/github/dp3510/core/terminal/available_commands/**/*.java` — **all 28 `*CommandTest.java`** (7 main + 14 status + 7 mgmt, verified list under `src/test/.../available_commands/`) | `void processing()` → `processing(TerminalCommandInvocation)` returning `ProcessingResult<Boolean>`; interactive commands keep scanner reads; env-var/env-edit arg-or-prompt paths need new cases |
| `core/src/test/java/io/github/dp3510/core/terminal/tools/TerminalInputStreamModuleTest.java` | TAB branch, continuation, history rules, completion rows, escape robustness (editor-02..05 each extend it) |
| `core/src/test/java/io/github/dp3510/core/tools/progress/TerminalProgressModuleTest.java` | per-session blink thread gone → clock-based assertions (prog-03) |
| `core/src/test/java/io/github/dp3510/core/tools/progress/TerminalProgressLineBuilderModuleTest.java` | width math changes with new defaults (prog-02/prog-03) |
| `core/src/test/java/io/github/dp3510/core/tools/progress/TerminalProgressCommandAdapterTest.java` | adapter reworked under new contract — OWNED by planner-A engine-04b (ruling C3-B1); listed here for completeness, rewritten there |
| `core/src/test/java/io/github/dp3510/core/builders/env/modules/ProgressModuleBuilderTest.java` (verify exact path under `src/test`) + `ProgressModuleWiringTest` | default values 80→240, 120→360 assertions |

### 2.2 Tests that must stay green WITHOUT semantic changes (regression surface)

- `BackwardCompatibilityTest.java` — pins nothing in commands/terminal (contract §1.10 verified); must remain green untouched.
- `ConsoleFooterBlockTest`, `ConsoleFooterCompositionTest`, `TerminalFooterLineValidatorTest`, `AnsiTextTest`, `CommandInputStreamModuleTest`, `InterruptibleInputStreamModuleTest`, `SttyCommandExecutorModuleTest`, `TerminalWidthProbeModuleTest`, `EnvironmentInspectorToolTest`, remaining `tools/progress/*` tests (Nesting, DisplayController, Runner, RendererBehavior, PreTerminal, Transient, Simple).
- `TerminalInputStreamModuleTest` is BOTH rewrite and regression — keep all existing cursor/history/UTF-8 cases green while adding new ones.

### 2.3 New tests REQUIRED by protocol (every public contract, rejection branches, concurrency)

| Area | New/extended tests | Step owner |
|---|---|---|
| Parser | chain `&&`/`&&*` atomicity, `\` join, flag forms, positional fill, unknown/missing-arg rejects, meta-flag stripping, segment/token caps | engine-05 (planner-A) |
| Meta flags | `-y` approve, `--help` render, `--change-args` patch+re-approve, invalid outcomes | engine-05 |
| Approval | approve/decline/change-args/invalid/max-attempts, secret redaction in rendered args, `approval-answer` capture kind | engine-05 |
| Chain executor | `&&` skip-on-failure, `&&*` always, declined-segment gating, per-segment approval, dedicated threads, `awaitCommandCompletion` | engine-05 (+ concurrency-tagged test) |
| Completion provider | context detection (command/arg/chain/none), prefix matching, caps, meta-flag + arg-spec candidates, `$`-alias names | editor tests (test-02) |
| Editor TAB | common-prefix extend, single-candidate insert+space, ambiguous list render, list cleared on mutation/submit/history, row-cap `… +N more`, geometry with live progress block | test-02 |
| Continuation | defer-submit on trailing `\`, fragment echo, logical line to pendingLine, `a \`+`b`→`a b`, chain spanning lines, history stores logical once | test-02 |
| History | env cap honored + absent-module default 100, bare/`$`/chain storage, consecutive dedup, interactive-answer suppression via supplier | test-02 |
| Escape robustness | split ESC sequences across reads, lone-ESC pushback, UTF-8 split multibyte | test-02 |
| Config module | builder parse/validate/all-or-nothing, env override, defaults, `ModuleManager.getModule` resolution, `$ rb-modules` reload path | test-03 |
| Commands | per-command docs non-null + arg specs; `help` registry listing incl. foreign command; `help <cmd>`; `term-stats` prints all knobs; env-var/env-edit arg-or-prompt; ld-ntw-sec non-interactive | cmd-* steps (each) + test-04 sweep |
| Blink clock | shared phase across 2+ sessions same tick; unsubscribe on final; no per-session threads; period env honored | prog-03 |
| Width defaults | effectiveWidth/barWidth math at new defaults; env override still wins; validator width safety | prog-03 |

## 3. Steps

### Step test-01 — Contract/registry normalization tests
- id: test-01
- stage: tests
- title: `$`-alias equivalence, kebab/reserved-name enforcement, fetchCommandNames snapshot
- goal: contract-03 deliverable ABSORBED here per orchestrator ruling (ruling C3: contract-03 folded into test-01 — planner-A does not own a separate contract-test step) — pins normalization + the new listing seam used by help/completion.
- depends_on: [contract-01, contract-02, contract-04, loop-01 (planner-A normalization helper + fetchCommandNames)]
- touches: [core/src/test/java/io/github/dp3510/core/terminal/TerminalModuleTest.java, new normalization/listing test file, PLUS the 3 anonymous-impl compile-breakers inventoried in §2.1 — OWNERSHIP ASSIGNED HERE per critic round-3 C1r2-N2: `core/src/test/java/io/github/dp3510/core/core/RegistryBootstrapModuleTest.java` (`:155`,`:186`), `core/src/test/java/io/github/dp3510/core/lifecycle/TerminalKeepAliveModuleTest.java` (`:98`), `core/src/test/java/io/github/dp3510/core/tools/debugging/RuntimeDegradedModeIntegrationTest.java` (`:327`) — anonymous `LxCommandInt` impls migrated to `processing(TerminalCommandInvocation)` + `ProcessingResult<Boolean>` + explicit `fetchInteractiveInput()`]
- inputs: [sections/command-contract.md §1.1, sections/builtin-commands.md §4, sections/line-editor.md §2.1]
- outputs: [updated/new tests]
- acceptance: tests authored; INSPECTION-based until the test-05 gate (ruling C3-B2 — mvn cannot pass mid-rework because planner-A's engine-04b adapter rewrite is compile-breaking by design).
- size: one test class group

### Step test-02 — Editor feature test suite
- id: test-02
- stage: tests
- title: Tab completion, continuation, history, escape robustness tests in TerminalInputStreamModuleTest(+new files)
- goal: §2.3 table rows for editor — hermetic tests driving the editor through a fake ConsoleControllerModule/input stream (existing test harness pattern in TerminalInputStreamModuleTest).
- depends_on: [editor-02, editor-03, editor-04, editor-05, config-01]
- touches: [core/src/test/java/io/github/dp3510/core/terminal/tools/TerminalInputStreamModuleTest.java, new TerminalCompletionProviderModuleTest.java, new TerminalConfigurationsModuleBuilderTest.java (builder unit test OWNED here per ruling C2 — test-03 keeps only the reload-path verification; match existing builders test-tree layout)]
- inputs: [sections/line-editor.md §2-3, existing TerminalInputStreamModuleTest harness]
- outputs: [extended/new test classes]
- acceptance: every §2.3 editor row + config-builder parse/validate/defaults covered by authored tests; INSPECTION-based until test-05 (ruling C3-B2).
- size: one test class group

### Step test-03 — Config module + reload-path verification
- id: test-03
- stage: tests
- title: `$ rb-modules` reload-path verification only (builder unit test lives in test-02)
- goal: protocol §7 "verified working runtime reload path" — prove env change → `$ rb-modules` → new effective values visible via `term-stats`. Reload-path verification ONLY; builder parse/validate unit coverage is test-02's (ruling C2 touch-overlap fix).
- depends_on: [config-01, cmd-04]
- touches: [NEW dedicated file `core/src/test/java/io/github/dp3510/core/setters/TerminalConfigurationsReloadTest.java` (PINNED per critic round-3 C3r2-8: a NEW file — NOT an extension of `CommandSetterModuleTest.java`, which is owned by cmd-05/test-04; no depends_on edge needed since it exercises only the public reload path)]
- inputs: [sections/line-editor.md §3, BuildModulesCommand.java]
- outputs: [reload-path test]
- acceptance: reload path exercised in the new dedicated test file (not manual); runs at test-05 (ruling C3-B2).
- size: one test class group

### Step test-04 — Built-in command suite sweep
- id: test-04
- stage: tests
- title: All 28 rewritten command tests + CommandSetterModuleTest + registry-driven help tests
- goal: every command's new contract covered: docs metadata, arg parsing hand-off, interactive hybrids, approval-relevant arg presence, `ProcessingResult<Boolean>` truthfulness for `&&` gating.
- depends_on: [cmd-05]
- touches: [core/src/test/java/io/github/dp3510/core/terminal/available_commands/**, setters/CommandSetterModuleTest.java]
- inputs: [sections/builtin-commands.md §2-6]
- outputs: [29 rewritten command tests]
- acceptance: `mvn -f core/pom.xml test -Dtest='*CommandTest,CommandSetterModuleTest'` green at test-05 (ruling C3-B2 — the previous `io.github...available_commands.**` glob was invalid surefire syntax; simple class-name patterns are used instead).
- size: one test class group (mechanical but broad)

### Step test-05 — Full verification gate
- id: test-05
- stage: tests
- title: `clean verify` + focused reruns + optional concurrency profile
- goal: CI-parity green before docs/publication.
- depends_on: [test-01, test-02, test-03, test-04, docs-01, docs-02, engine-05, prog-03] (docs-01/02 added per ruling C3-B3 — the docs gate runs HERE, after docs land; docs steps no longer depend on test-05, breaking the cycle; "all implementation steps" coverage is implied transitively — test-01..04 each depend on the implementation waves they verify; remaining impl steps contract-*/config-01/engine-01..04/loop-01/loop-06/editor-*/cmd-*/prog-01..02 are all ancestors of test-01..04 or engine-05)
- touches: [] (verification only)
- inputs: [all prior steps]
- outputs: [verification evidence for STATUS.md]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml clean verify` → BUILD SUCCESS.
  - `bash tools/docs/check-docs.sh` → green (docs-01/02 are dependencies, so docs exist before this gate runs).
  - Optional: `mvn -f core/pom.xml -Pconcurrency-tests test` for chain/blink concurrency tags.
- size: one verification pass

### Step docs-01 — Terminal docs rewrite (input model, commands, completion, continuation, history)
- id: docs-01
- stage: docs
- title: Update all terminal documentation pages to the new contract
- goal: docs reflect ACTUAL landed code (protocol: doc describing unlanded behavior is a defect).
- depends_on: [editor-04, editor-05, editor-06, cmd-05, prog-03, config-01, engine-05, loop-06] (editor-04/05 added per critic round-3 C3r2-6 — docs describe completion/history/escape features that must land first; all implementation steps landed — code frozen for docs purposes; test-05 is NOT a dependency: that ordering was circular per ruling C3-B3, resolved by moving the docs gate INTO test-05's depends_on)
- touches: [
  docs/2.0.0/terminal/README.md + docs/core/terminal/README.md (mirrors),
  docs/operations/examples/terminal-session.md (EXPLICITLY docs-01-owned per critic round-3 C3r2-7 — loop-06 does NOT cover it),
  docs/api/interfaces/{terminal,commands,lifecycle}.md,
  docs/2.0.0/components/{ModuleManager,README,TerminalProgress}.md + docs/core/modules/ModuleManager.md + docs/core/terminal/{CommandSetterModule,ConsoleControllerModule,TerminalInputStreamModule,TerminalProgress}.md + docs/2.0.0/components/* mirrors,
  docs/2.0.0/conventions/command-naming.md + docs/reference/conventions/command-naming.md,
  docs/2.0.0/getting-started.md + docs/guides/getting-started.md,
  docs/2.0.0/architecture/{README,module-orientation}.md + docs/architecture/{README,module-orientation}.md (SOLE owner of architecture pages — removed from docs-02 to prevent overlap),
  docs/2.0.0/integration/{README,interfaces,lx-layers,modules}.md + docs/guides/integration/{README,interfaces,lx-layers,modules}.md,
  docs/2.0.0/known-issues.md + docs/operations/known-issues.md,
  docs/2.0.0/README.md + docs/2.0.0/logging/audit.md + docs/core/logging/audit.md,
  docs/2.0.0/execution/examples/minimal-workload.md + docs/core/execution/examples/minimal-workload.md (verify-only — hits were `invokeCommand`/`processing()` which may remain valid under new signature),
  docs/testing/guarantees-registry.md,
  docs/2.0.0/usage/terminal-input.md + docs/operations/terminal-input.md + docs/core/terminal-input.md if present]
  Coverage rule (critic round-3 C1r2-N3): EVERY file hit by `grep -rl 'LxCommandInt|LxNonInteractiveCommandInt|LxInterruptibleCommandInt|TerminalProgressCommandAdapter|placeCommand|getScanner' docs/ expl/` is owned by docs-01 or docs-02 (loop-06 owns ONLY docs/2.0.0/usage/terminal.md + docs/operations/terminal.md); verify-only where the referenced API survives.
  (docs/2.0.0/usage/terminal.md and docs/operations/terminal.md REMOVED from scope — owned by planner-A loop-06 per orchestrator ruling)
- inputs: [research/core-terminal-inventory.md §2.8, all landed code]
- outputs: [updated docs with Last-verified footers]
- acceptance: every touched page footer accurate; no doc claims unimplemented behavior; `bash tools/docs/check-docs.sh` green — executed inside test-05 which depends_on this step (ruling C3-B3).
- size: one docs concern (broad but mechanical)

### Step docs-02 — Env-argument docs + migration.md BC-break + expl update
- id: docs-02
- stage: docs
- title: New TERMINAL_* argument pages, migration guide BC section, expl consumer example
- goal: protocol §11 config audit artifacts + BC documentation.
- depends_on: [docs-01, config-01, prog-02, cmd-04, engine-05] (cmd-02→cmd-04 widened: reload-path + mgmt command docs need the full mgmt rewrite; engine-05 supplies parser/meta-flag semantics documented here)
- touches: [docs/2.0.0/arguments/ (new terminal section or per-knob pages matching existing layout), docs/2.0.0/migration.md, docs/guides/migration.md, docs/{2.0.0,reference}/arguments/progress/TERMINAL_PROGRESS_*.md (new defaults), docs/2.0.0/usage/progress-and-messages.md + docs/guides/progress-and-messages.md (progress/adapter-facing usage pages — assigned here per critic round-3 coverage split), expl/README.md, expl/consumer-maven/**, expl/downstream/integration-expectations.md, docs/guides/examples/consumer-bootstrap.md, docs/core/output-and-progress-conventions.md, docs/core/module-dependency-graphs.md, docs/{2.0.0,reference}/arguments/file-logging capture docs if kinds changed]
  (docs/architecture/README.md REMOVED — docs-01 is sole owner of architecture pages per critic round-3; module-dependency updates for config-01's new module are verified there)
- inputs: [research §2.8, sections/*, landed code]
- outputs: [docs delta]
- acceptance: docs gate green; migration.md explicitly documents: LxCommandInt signature break, removed marker interfaces (`LxNonInteractiveCommandInt`/`LxInterruptibleCommandInt`), `$`-alias normalization, interactive-command rule incl. the EXPLICIT `fetchInteractiveInput()` override mandate (default `true` for BC), new meta flags/chain operators, env-var defaults change (progress widths), term-stats addition, AND (critic round-3 additions):
  - `cmd --change-args` with ZERO supplied args is inert — approval never triggers (document as intended);
  - `help <cmd>` DOES trigger approval when args are supplied — intended, document it;
  - UNDECLARED args now REJECT at parse time (previously silently ignored) — consumer-visible breaking change (C1r2-N5).
- size: one docs concern

### Step pub-01 — Commit split by concern on main-dev
- id: pub-01
- stage: docs
- title: Ordered concern-split commits, then single push
- goal: publication per PLAN.md §publication + user directive (STATUS.md: "after core rework completes, commit and push to main-dev (explicit consent)").
- depends_on: [test-05, docs-01, docs-02]
- touches: [git only — no file writes]
- inputs: [STATUS.md user directives, PLAN.md publication plan]
- outputs: [commits on main-dev + push]
- acceptance:
  - Commit order: (1) command contract + DTOs + meta-flag seam, (2) parser/engine/approval/chain + terminal loop + `fetchCommandNames()` + `CommandDocsFormatterModule`, (3) `TerminalConfigurationsModule` + `term-stats` + terminal-loop config/reload (config-01), (4) line-editor extensions (editor-02..06), (5) built-in commands rewrite + setter verification, (6) progress-bar fix, (7) tests folded per-concern (contract tests with (1), engine tests with (2), config tests with (3), editor tests with (4), command tests with (5), progress tests with (6)), (8) docs+expl+migration+env-arg docs.
  - Each commit message: short capitalized sentence ending with period (protocol §1).
  - NEVER commit to `main`; work stays on `main-dev`.
  - Push ONCE at end: `git push origin main-dev` — pre-approved by user for this initiative only.
- size: publication stage (not a code step)

## 4. Open questions / assumptions (verification/publication)

- **Q-vp-1**: whether progress-width default changes belong in the SAME initiative commits or a separate `opt`-type commit — recommended: same initiative, own commit (prog-02) since user bundled it in scope.
- **Assumption A-vp-1**: consumer-repo test files (QRE/feature-engine/etc.) are OUT of scope — documented in migration.md as follow-up initiatives (STATUS.md user directive covers them next).
- **Risk R-vp-1**: `mvn clean verify` may surface `-Werror` lint in new code — budget fix cycles in test-05.
- **Risk R-vp-2**: docs gate freshness check requires accurate "Last verified" dates — docs-01/02 must run same-day as final code state.
