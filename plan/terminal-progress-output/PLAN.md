# terminal-progress-output

- created: 2026-12-11
- last-updated: 2026-12-11
- STATUS: APPROVED

Detailed planning inputs are in `sections/`. `sections/master-reconciliation.md` is binding where the independent planner sections conflict.

## 1. Goal and one-sentence outcome

Add a reusable core-owned terminal progress output module that renders a colored `<[####................................................................] 38%>` loading line, composes safely with the always-available terminal input prompt, turns interrupted progress red, emits exactly one final progress state through `ProcessingResult`, is used by core bootstrap, and is consumed by infra-plane-integration-sdk after its coordinated migration to core `1.5.1-beta-01-SNAPSHOT`.

## 2. Confirmed scope and explicit non-goals

Confirmed scope:

1. Core reusable progress API, state model, renderers, controller, runner, and interruption-aware terminal command adapter.
2. Enhanced-terminal progress row above the editable input row as one recomposed footer block.
3. Pre-terminal bootstrap progress on TTY and honest state-only/final-output fallback in non-interactive mode.
4. Existing `$ interrupt` controller mechanics unchanged; correct red/final behavior is supplied through the reusable command adapter.
5. Core bootstrap progress instrumentation.
6. Core version exactly `1.5.1-beta-01-SNAPSHOT`.
7. SDK migration to migrated core coordinates/packages/Jackson generation and SDK artifact version exactly `1.5.1-beta-01-SNAPSHOT`.
8. SDK L1 bootstrap progress integration.
9. Local edits only unless the user later explicitly approves exact publication actions.

Explicit non-goals:

1. No commit, push, pull request, merge, tag, release branch, or release publication without a separate exact user request.
2. No direct work publication to `main`.
3. No reset/checkout/clean or sweeping of unrelated pre-existing SDK user edits.
4. No terminal-first bootstrap redesign, early raw-mode installation, or second independent console owner.
5. No scroll-region/ncurses-style permanently fixed row, multi-progress footer, spinner, or terminal resize redesign.
6. No SDK-owned ANSI/footer/progress implementation.
7. No SDK groupId migration; SDK remains `DP-3510-frameworks` in this initiative.
8. No `docs/1.5.1` tree; the unreleased 1.5.x documentation tree remains at `docs/1.5.0` with explicit narrative clarification.

## 3. Current-state constraints with evidence references

Evidence is in `research/core-terminal-integration.md`, `research/core-bootstrap-versioning.md`, and `research/sdk-migration-integration.md`.

1. Core is on existing branch `impr`; user confirmed this branch shape.
2. Core current version is `1.5.0-beta-01-SNAPSHOT`; runtime version is Maven-resource-filtered and must not be hardcoded separately.
3. Terminal enhanced mode already redirects process output, uses raw input, and serializes input/output through `ConsoleController`; independent progress printing would corrupt prompt/input.
4. `$ interrupt` interrupts active command threads and then invokes optional hooks; there is no command completion callback.
5. Core bootstrap runs before terminal startup. Therefore bootstrap uses pre-terminal/simple rendering and terminal startup order stays unchanged.
6. SDK has nine pre-existing user-owned modified files. Name/status is captured in `research/sdk-preexisting-worktree-capture.txt`; full diff is now captured in `research/sdk-preexisting-worktree-full-diff.patch`.
7. SDK migration is compile-wide: legacy core imports and Jackson 2 usage cannot be left half-migrated.
8. Remote SDK CI cannot resolve the unpublished local core snapshot; remote CI success cannot be claimed unless a later user-approved publication sequence makes it possible.

## 4. Conventions implementation must follow

1. DP-3510 Java style is controlling: no production Javadoc, Lombok, records, `var`, streams, lambdas, `Optional`, or enhanced-for introduced by this work.
2. Operational methods return `ProcessingResult<T>` except narrow low-level/getter/interface-fixed cases.
3. Interfaces live in `io.github.dp3510.core.interfaces`; concrete progress modules live in `io.github.dp3510.core.tools.progress`; terminal-specific composition lives in `io.github.dp3510.core.terminal.tools`.
4. Anonymous classes are used for callbacks/tasks.
5. No `ProcessingResult` is constructed while holding console/session/render/controller critical sections.
6. Live frames bypass file logging; final progress `ProcessingResult` messages contain plain bar text and no cursor-control sequences.
7. Every implemented step receives independent review before acceptance. `STATUS.md` is updated after each step.

## 5. Binding architecture summary

The canonical design is the detailed architecture in `sections/core-progress-architecture.md` as amended by `sections/master-reconciliation.md`:

- immutable `TerminalProgressState` with percent, completed steps, skipped steps, total steps, sticky interruption, final status, and update sequence;
- modes `PERCENT` and `STEPS`;
- explicit final methods `complete()`, `completeInterrupted()`, and `completeFailed()`;
- step skipping is generic through `advanceSkippedSteps(long)`;
- one active live progress session per console; conflicting starts are rejected;
- interactive/pre-terminal/simple renderer implementations selected at session creation;
- interactive footer is progress row above input row, erased/redrawn atomically with input;
- failure and interruption both use red visual progress cells/percent; final status/message/log level distinguish them;
- final output is a single colored final `ProcessingResult` line after the transient live frame is deactivated; no separate final bar frame is printed;
- `TerminalProgressRunner` supports synchronous compositions such as SDK L1;
- `TerminalProgressCommandAdapter` supplies correct `$ interrupt` behavior for terminal commands without modifying command-controller mechanics.

## 6. Ecosystem integration plan

Target repositories:

- `/home/main/Projects/Repositories/own/sdks/core` — implementation, tests, version, docs, examples.
- `/home/main/Projects/Repositories/own/sdks/infra-plane-integration-sdk` — explicitly user-authorized migration/progress integration.

Core owns all rendering/ANSI/footer logic. SDK only composes core contracts. Core bootstrap and L1 bootstrap use separate sequential sessions; they are never nested simultaneous live footers.

## 7. Data contracts

No remote-config or remote-report contract changes. `TerminalProgressState` is local runtime state and a `ProcessingResult` payload. Live frames are not persisted. Final log/file representation is plain text because existing file logging strips only color sequences and must never receive cursor controls.

## 8. Deployment plan

No deployment change. Required local artifact flow is core `clean install` before SDK compile/verify.

## 9. Control and operational surface

Public additions include:

- `LxTerminalProgressControllerInt`, `LxTerminalProgressInt`, `LxTerminalProgressRendererInt`, `LxTerminalProgressRendererResolverInt`, `LxTerminalProgressTaskInt`;
- `TerminalProgressController`, `TerminalProgressRunner`, `TerminalProgressCommandAdapter`;
- renderer implementations and generic footer composition in console/input;
- `CoreBootstrapProgressController` for core milestone orchestration;
- additive SDK `L1AppStarter.processingWithResult()` and `L1CommandSetter.processingWithResult()` while preserving existing void methods.

## 10. Step decomposition

The user explicitly approved implementation on 2026-12-11, including red failure coloring, single colored final output, and keeping the SDK on its current feature branch locally.

### Step core-01-contracts
- id: core-01-contracts
- stage: implementation
- title: Add progress contracts and immutable models
- goal: Create interfaces, state/status/mode models, footer-line payload, and validation foundations.
- depends_on: []
- touches: [`core/src/main/java/io/github/dp3510/core/interfaces/LxTerminalProgress*`, `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressState.java`, `TerminalProgressStatus.java`, `TerminalProgressMode.java`, `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalFooterLine.java`]
- inputs: [`sections/core-progress-architecture.md`, `sections/master-reconciliation.md`]
- outputs: [contracts/models including skipped-step state]
- acceptance: compile passes; no behavior change to existing terminal/bootstrap
- size: one contract/model group

### Step core-02-line-builder
- id: core-02-line-builder
- stage: implementation
- title: Implement adaptive line builder
- goal: Implement exact plain/ANSI progress-line formatting and width policy.
- depends_on: [core-01-contracts]
- touches: [`core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressLineBuilder.java`]
- inputs: [architecture sections 6-7, reconciliation]
- outputs: [pure formatter]
- acceptance: width 80 examples and color segmentation match the plan; compile passes
- size: one pure module

### Step core-03-console-footer
- id: core-03-console-footer
- stage: implementation
- title: Implement enhanced composite footer
- goal: Make console/input treat progress row plus input row as one synchronized footer block.
- depends_on: [core-01-contracts]
- touches: [`ConsoleController.java`, `TerminalInputStream.java`, `ClearCommand.java`, `SttyCommandExecutor.java`, `TerminalWidthProbe.java`]
- inputs: [architecture sections 9 and 11]
- outputs: [footer composition, clear, restoration, lock-safe result construction]
- acceptance: no `ProcessingResult` construction inside console monitor; compile passes
- size: one tightly coupled console/input concern

### Step core-04-renderers
- id: core-04-renderers
- stage: implementation
- title: Implement renderer modules and resolver
- goal: Implement interactive, pre-terminal, simple renderers plus environment selection/fallback.
- depends_on: [core-02-line-builder, core-03-console-footer]
- touches: [`core/src/main/java/io/github/dp3510/core/tools/progress/*Renderer*.java`]
- inputs: [architecture section 8]
- outputs: [three interchangeable renderers and resolver]
- acceptance: narrow/no-TTY/simple fallbacks match plan; compile passes
- size: one renderer module group

### Step core-05-session-controller
- id: core-05-session-controller
- stage: implementation
- title: Implement progress state machine and ownership controller
- goal: Implement sticky interruption, finalization, coalescing, ownership rejection, and lock separation.
- depends_on: [core-04-renderers]
- touches: [`TerminalProgress.java`, `TerminalProgressController.java`]
- inputs: [architecture sections 4-6, 10-11; reconciliation section 1]
- outputs: [thread-safe session/controller]
- acceptance: final state emitted exactly once; sticky interruption dominates failure; compile passes
- size: one state-machine/controller concern

### Step core-06-runner
- id: core-06-runner
- stage: implementation
- title: Implement synchronous progress runner
- goal: Add strict reusable finalization runner for synchronous/bootstrap-style compositions.
- depends_on: [core-05-session-controller]
- touches: [`core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressRunner.java`]
- inputs: [`sections/master-reconciliation.md` section 5]
- outputs: [runner module]
- acceptance: success/failure/interrupted finalization precedence exact; compile passes
- size: one small module

### Step core-07-module-wiring
- id: core-07-module-wiring
- stage: implementation
- title: Register progress controller as core module
- goal: Add process-wide replaceable controller wiring and non-logging terminal fetch seam.
- depends_on: [core-05-session-controller]
- touches: [`ModuleManager.java`, `ModuleBuilderController.java`]
- inputs: [architecture section 3.4; reconciliation section 7]
- outputs: [idempotent typed first-class progress module]
- acceptance: getter/setter/initializer behavior exact; compile passes
- size: one module-wiring concern

### Step core-08-command-adapter
- id: core-08-command-adapter
- stage: implementation
- title: Implement interruption-aware command adapter
- goal: Provide reusable `LxInterruptibleCommandInt` composition with worker-thread join interruption detection.
- depends_on: [core-05-session-controller]
- touches: [`core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalProgressCommandAdapter.java`]
- inputs: [architecture section 10]
- outputs: [progress-aware terminal command adapter]
- acceptance: `$ interrupt` controller mechanics unchanged; adapter finalizes before command cleanup; compile passes
- size: one adapter/interruption concern

### Step core-09-bootstrap-progress
- id: core-09-bootstrap-progress
- stage: implementation
- title: Integrate core bootstrap progress
- goal: Instrument `CoreStarter` through `CoreBootstrapProgressController` using the canonical 13-step model.
- depends_on: [core-07-module-wiring]
- touches: [`core/src/main/java/io/github/dp3510/core/main/CoreBootstrapProgressController.java`, `CoreStarter.java`]
- inputs: [`sections/core-bootstrap-versioning-verification.md`, reconciliation section 4]
- outputs: [bootstrap progress orchestration]
- acceptance: public signatures/results preserved; skip/failure/full paths finalize exactly once; terminal startup order unchanged
- size: one bootstrap integration concern

### Step core-10-version
- id: core-10-version
- stage: implementation
- title: Bump core version
- goal: Set core artifact version exactly to `1.5.1-beta-01-SNAPSHOT`.
- depends_on: []
- touches: [`core/pom.xml`]
- inputs: [bootstrap/versioning section 5]
- outputs: [one version-line change plus filtering propagation]
- acceptance: exact version present; no hardcoded competing runtime constant
- size: one build metadata line

### Step core-11-progress-tests
- id: core-11-progress-tests
- stage: tests
- title: Add pure progress/renderer/controller/runner tests
- goal: Prove formatting, state transitions, skipped steps, ownership, fallback rendering, final emission, and concurrency semantics without a TTY.
- depends_on: [core-06-runner, core-09-bootstrap-progress]
- touches: [`core/src/test/java/io/github/dp3510/core/tools/progress/**`]
- inputs: [architecture section 13]
- outputs: [focused no-TTY tests]
- acceptance: targeted progress tests and full core verify pass
- size: one pure test group

### Step core-12-console-tests
- id: core-12-console-tests
- stage: tests
- title: Add console footer composition tests
- goal: Prove erase/write/redraw geometry, input editing/submission, final commit, clear, partial output, narrow handling.
- depends_on: [core-11-progress-tests]
- touches: [`core/src/test/java/io/github/dp3510/core/terminal/tools/ConsoleFooterCompositionTest.java`]
- inputs: [architecture sections 9 and 13]
- outputs: [captured-stream tests]
- acceptance: ordering assertions pass without TTY/stty; full core verify passes
- size: one console test concern

### Step core-13-interruption-tests
- id: core-13-interruption-tests
- stage: tests
- title: Add interruption adapter/regression tests
- goal: Prove sticky red/final timing through existing `$ interrupt` mechanics and preserve existing terminal behavior.
- depends_on: [core-12-console-tests]
- touches: [`TerminalProgressCommandAdapterTest.java`, `TerminalCommandControllerTest.java`, `TerminalTest.java`]
- inputs: [architecture section 10]
- outputs: [adapter and regression tests]
- acceptance: existing terminal tests pass; exactly one interrupted final emission verified
- size: one interruption test concern

### Step core-14-bootstrap-version-tests
- id: core-14-bootstrap-version-tests
- stage: tests
- title: Add bootstrap progress and exact-version tests
- goal: Prove core milestone/skip/failure behavior and exact `1.5.1-beta-01-SNAPSHOT` runtime version.
- depends_on: [core-13-interruption-tests, core-10-version]
- touches: [`CoreStarterProgressTest.java`, `CoreBootstrapTest.java`, `ColdStartBootstrapTest.java`, `BackwardCompatibilityTest.java`, `CoreVersionTest.java`]
- inputs: [bootstrap/versioning sections 2,5,8]
- outputs: [bootstrap/version regression coverage]
- acceptance: targeted tests, `git diff --check`, and full core verify pass
- size: one bootstrap/version test concern

### Step core-15-core-verify-install
- id: core-15-core-verify-install
- stage: tests
- title: Verify and locally install core
- goal: Produce authoritative core evidence and install exact snapshot for SDK migration.
- depends_on: [core-14-bootstrap-version-tests]
- touches: [verification evidence only]
- inputs: [all core implementation/tests]
- outputs: [STATUS evidence entries]
- acceptance: `mvn -B -ntp -f core/pom.xml clean verify` and `mvn -B -ntp -f core/pom.xml clean install` pass
- size: verification wave

### Step sdk-00-worktree-preflight
- id: sdk-00-worktree-preflight
- stage: implementation
- title: Capture SDK user-worktree safety state
- goal: Reconfirm exact pre-existing user modifications before editing.
- depends_on: [core-15-core-verify-install]
- touches: [`plan/terminal-progress-output/research/sdk-*capture*` evidence only]
- inputs: [`research/sdk-preexisting-worktree-capture.txt`, `research/sdk-preexisting-worktree-full-diff.patch`]
- outputs: [fresh status/hash comparison]
- acceptance: mismatch outside expected files stops implementation and is escalated
- size: one safety check

### Step sdk-01-pom-migration
- id: sdk-01-pom-migration
- stage: implementation
- title: Migrate SDK dependency generation
- goal: Update SDK/core versions, Boot BOM, Jackson coordinate, JUnit management, and Surefire generation.
- depends_on: [sdk-00-worktree-preflight]
- touches: [`SDK/infra-plane-integration-sdk/pom.xml`]
- inputs: [SDK section 2.1]
- outputs: [migrated build generation]
- acceptance: exact core coordinate/version; no mixed core artifact; dependency tree inspected in verification
- size: one build migration concern

### Step sdk-02-source-migration
- id: sdk-02-source-migration
- stage: implementation
- title: Migrate SDK core imports and Jackson API
- goal: Rewrite legacy core packages and Jackson 2 types/calls, including `.values().iterator()` where needed, without adding progress integration.
- depends_on: [sdk-01-pom-migration]
- touches: [`SDK/infra-plane-integration-sdk/src/main/java`, `SDK/infra-plane-integration-sdk/src/test/java`]
- inputs: [SDK sections 2.2-2.4, reconciliation section 6]
- outputs: [compile-first migrated baseline]
- acceptance: no `import core.` or Jackson 2 imports; compile/test baseline reached before progress integration
- size: one compile-wide migration concern

### Step sdk-03-jackson-tests
- id: sdk-03-jackson-tests
- stage: tests
- title: Add Jackson migration regression tests
- goal: Prove response parsing, Vault/document recovery traversal, null/string behavior, and public JSON-shaped behavior after Jackson 3 migration.
- depends_on: [sdk-02-source-migration]
- touches: [`SDK/infra-plane-integration-sdk/src/test/java`]
- inputs: [SDK section 2.4]
- outputs: [migration regression tests]
- acceptance: targeted tests pass; `.values()` iterator traversal covered
- size: one migration test concern

### Step sdk-04-l1-progress
- id: sdk-04-l1-progress
- stage: implementation
- title: Add L1 result API and progress integration
- goal: Implement additive result APIs and six-step `l1-bootstrap` progress through `TerminalProgressRunner`.
- depends_on: [sdk-03-jackson-tests]
- touches: [`SDK/.../main/L1AppStarter.java`, `SDK/.../setters/L1CommandSetter.java`]
- inputs: [SDK sections 4-5, reconciliation sections 3/5/6]
- outputs: [sequential L1 progress integration]
- acceptance: void methods preserved; core/L1 sessions sequential; failure honesty exact
- size: one L1 integration concern

### Step sdk-05-l1-tests
- id: sdk-05-l1-tests
- stage: tests
- title: Add L1 progress/result tests
- goal: Cover auto-start false/full/failure paths, absent terminal warning skip, adapter idempotence, and secret failure aggregation.
- depends_on: [sdk-04-l1-progress]
- touches: [`SDK/infra-plane-integration-sdk/src/test/java`]
- inputs: [SDK step sdk-05 in detailed section]
- outputs: [L1 regression tests]
- acceptance: targeted SDK tests and full SDK verify pass
- size: one L1 test concern

### Step sdk-06-final-verification
- id: sdk-06-final-verification
- stage: tests
- title: Run final SDK migration verification
- goal: Produce full compile/test/sweep/dependency-tree evidence.
- depends_on: [sdk-05-l1-tests]
- touches: [verification evidence only]
- inputs: [SDK verification section]
- outputs: [STATUS evidence entries]
- acceptance: `mvn -B -ntp -f infra-plane-integration-sdk/pom.xml clean verify`, migration greps, dependency tree, and `git diff --check` pass in SDK
- size: verification wave

### Step docs-01-core-docs
- id: docs-01-core-docs
- stage: docs
- title: Document core progress and synchronize version narrative
- goal: Document API, footer/fallback behavior, interruption contract, bootstrap behavior, and current version `1.5.1-beta-01-SNAPSHOT`.
- depends_on: [core-15-core-verify-install]
- touches: [`README.md`, `CHANGELOG.md`, `RELEASING.md`, `docs/1.5.0/**`, `.github/ISSUE_TEMPLATE/*.yml`]
- inputs: [bootstrap/versioning sections 5-7]
- outputs: [accurate core docs]
- acceptance: no false fixed-bottom/simple-mode claims; historical `1.5.0` references classified rather than blindly rewritten
- size: one documentation concern

### Step docs-02-sdk-docs
- id: docs-02-sdk-docs
- stage: docs
- title: Transform SDK migration/progress documentation
- goal: Replace migration-debt notes with verified migration/progress usage while preserving user edits.
- depends_on: [sdk-06-final-verification]
- touches: [`SDK/README.md`, `SDK/CHANGELOG.md`, `SDK/docs/1.5.0/**`, `SDK/.github/ISSUE_TEMPLATE/bug_report.yml` when version-relevant]
- inputs: [SDK documentation section]
- outputs: [accurate SDK docs]
- acceptance: examples use new coordinates/imports; no stale deferred-migration warning remains
- size: one documentation concern

### Step expl-01-consumer-example
- id: expl-01-consumer-example
- stage: expl
- title: Align consumer example and demonstrate progress usage
- goal: Update consumer dependency/version and add a copyable progress runner/command-adapter example.
- depends_on: [docs-01-core-docs]
- touches: [`expl/consumer-maven/**`, `expl/downstream/**`, `expl/README.md`]
- inputs: [verified implementation/docs]
- outputs: [working consumer example]
- acceptance: after local core install, `mvn -B -ntp -f expl/consumer-maven/pom.xml clean verify` passes
- size: one example concern

### Step close-01-final-review-evidence
- id: close-01-final-review-evidence
- stage: tests
- title: Final independent review and evidence closure
- goal: Review complete diff, verify plan conformance, update STATUS/evidence, and stop before publication.
- depends_on: [docs-02-sdk-docs, expl-01-consumer-example]
- touches: [`plan/terminal-progress-output/STATUS.md`]
- inputs: [all previous steps]
- outputs: [final local work summary and residual-risk list]
- acceptance: independent reviewer approves or deviations are explicitly escalated; no publication occurs
- size: closure review

## 11. Verification plan

Minimum authoritative commands:

```bash
# core repository
git diff --check
mvn -B -ntp -f core/pom.xml clean verify
mvn -B -ntp -f core/pom.xml clean install

# SDK repository, after local core install
git diff --check
mvn -B -ntp -f infra-plane-integration-sdk/pom.xml clean verify
mvn -B -ntp -f infra-plane-integration-sdk/pom.xml dependency:tree

# consumer example after expl update
mvn -B -ntp -f expl/consumer-maven/pom.xml clean verify
```

Migration sweeps must prove no legacy core imports, no Jackson 2 imports/dependency, and no direct iterator-breaking `.values()` migration. Release-shape validation with `-Prelease -Dgpg.skip=true` is desirable before any future release discussion but is not publication approval.

## 12. Publication plan

No publication is approved. Core implementation occurs locally on existing `impr`. SDK implementation necessarily remains locally on `feature/sdk-1.5.0-runtime-output-integration` because user-owned uncommitted work already exists there; switching branches would risk that work. If publication is later requested, exact branch/commit splitting must be approved then. The detailed SDK section proposes creating an SDK `impr` branch from the current feature-branch base for publication, but that action is not approved now.

## 13. Open questions separated from confirmed decisions

No blocking technical question remains. The following are deliberate decisions requiring user acceptance rather than silent implementation:

1. Enhanced “bottom” means continuously recomposed footer adjacent to input, not a fixed scroll-region row.
2. Bootstrap uses pre-terminal transient output and does not change terminal startup order.
3. One active live progress session is allowed; concurrent live starts are rejected.
4. Failure visual frames are red like interruption, while state/message/log level distinguish failure from interruption.
5. Final output is one colored `ProcessingResult` line. The transient live frame is removed before that log; no separate duplicate final bar frame is printed.
6. Correct red/final `$ interrupt` behavior is guaranteed for commands composed through `TerminalProgressCommandAdapter`; direct session users must follow documented finalization discipline.
7. Core bootstrap uses a 13-step static model and records skipped full-bootstrap steps when auto-start is disabled.
8. SDK implementation stays on the current feature branch locally because pre-existing uncommitted user work is there.

## 14. Approval gate

Implementation must not begin until the user explicitly approves this plan. A response such as “approved”, “implement”, or an explicit amendment selection is required. Anything ambiguous keeps the gate closed.
