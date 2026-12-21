# Critic verdict — completeness / step sizing / contract implementability / verification realism

- Lens: COMPLETENESS, STEP SIZING, CONTRACT IMPLEMENTABILITY, VERIFICATION REALISM
- Plan reviewed: `plan/terminal-session-logging/` as of 2026-12-12 (PLAN.md STATUS: IN_REVIEW;
  sections: core-progress-line, terminal-session-capture, docker-env-sync, docs-and-publication,
  steps-core; research: terminal-io-logging, docker-template-drift)
- Verdict: **CHANGES_REQUESTED**

## Coverage assessment vs STATUS.md intake (all five requirements)

All intake items are addressed somewhere in the plan:

1. Full-width progress line — `sections/core-progress-line.md` §1; verified against
   `TerminalProgressLineBuilder.java:166` (`/4` shrink present) and
   `TerminalFooterLineValidator.java:88` (`>=` rejection present).
2. Direct final println + stats-only `ProcessingResult` + final output in file logs —
   `core-progress-line.md` §2; `LogOutput.print(String, boolean, LogStatus, boolean)`
   signature verified at `LogOutput.java:81-94`; `buildFinalBarMessage` call site verified
   at `TerminalProgress.java:469,556`.
3. ALL terminal output + ALL user input when file logging enabled —
   `terminal-session-capture.md` covers `printCommandOutput` (goes through `System.out.print`,
   `LogOutput.java:62` → captured by the stream wrapper), raw `System.out`/`err` sites,
   `ConsoleController.writeRawString` (`ConsoleController.java:420-426` verified),
   footer `writeRaw`/`writeRawBytes` (`TransientProgressFooterController.java:367-387`
   verified), interactive prompts, and input via the `Terminal.processTerminalInput` hook
   (`Terminal.java:263-291` verified — hook placed before the `$`/active-command dispatch
   returns at :273-281, so commands, command-answers, invalid input, and `$ interrupt`
   are all recorded). Simple and enhanced modes both funnel through `processTerminalInput`
   (`Terminal.java:254-255`). Non-interactive/simple mode is covered: the hook is
   mode-agnostic and the `System.out` wrapper is installed by `FileLoggingController`
   independent of terminal mode. Pre-terminal bootstrap frames emitted before file logging
   starts are explicitly bounded as best-effort (`terminal-session-capture.md` §3,
   "Pre-terminal bootstrap progress" paragraph) — acceptable because the requirement is
   scoped "when file logging is enabled".
4. docker/java-21 preset sync — `docker-env-sync.md` correctly establishes that env-var
   coverage is already in sync and scopes the real drift (stray `root@main-HP-Notebook`
   line in BOTH repos — the docker-images copy at `java-21/add-env/infr.env:16` was
   re-verified by the planner against the research miss).

## Findings (severity-ordered)

### F1 — HIGH: the two new env vars are never scheduled into any docker/env file

The plan introduces `FILE_LOGGING_TERMINAL_CAPTURE` and
`FILE_LOGGING_TERMINAL_SESSION_FILE_NAME` (`terminal-session-capture.md` §4) but no step
owns adding them to `docker/java-21/core-env/debugging.env.example` or to docker-images'
`java-21/core-env/debugging.env`. `docker-env-sync` step
(`docs-and-publication.md:181-195`) has `depends_on: []` and its goal/acceptance cover
only the three cosmetic edits (stray line, `MIXED` enumeration, `VAULT_TLS_VERSION`); its
`touches` includes `debugging.env.example` but only for the `FILE_LOGGING_MODE` line.
`docs-and-publication.md:134-137` mentions the env-example additions only as conditional
commit-plan prose ("rides in THIS commit ... coordinate with implementation planner"),
which is not an owned work item. Given the intake explicitly asks for docker preset sync
with reality, shipping new parsed env vars absent from the presets repeats the exact drift
this initiative exists to fix.

Required change: extend `docker-env-sync` (or add a step depending on
`file-logging-config-surface`) to add both `FILE_LOGGING_TERMINAL_*` vars to
`docker/java-21/core-env/debugging.env.example`; extend `docker-images-sync` likewise
(conditional on repo approval). Acceptance: `grep -n 'FILE_LOGGING_TERMINAL'
docker/java-21/core-env/debugging.env.example` shows both vars.

### F2 — HIGH: merged step list is incoherent — placeholder `depends_on` ids and overlapping docs ownership

`docs-and-publication.md:146-149` admits step ids are placeholders, but the damage is real:

- `docs-progress-contract.depends_on: [impl-progress-line, impl-final-bar-direct]`
  (`docs-and-publication.md:156`) and `docs-session-capture.depends_on:
  [impl-session-capture, docs-progress-contract]` (:171) reference ids that do not exist
  in `steps-core.md` (real ids: `progress-full-width-line`,
  `terminal-session-capture-controller`, `file-logging-lifecycle-wiring`,
  `terminal-io-capture-hooks`, `tests-session-capture`).
- `docker-images-sync.depends_on: [docker-env-sync,
  user-decision-on-docker-images-publication]` (:202) — the second entry is not a step;
  it is a user decision and should be modeled as `BLOCKED`/`ESCALATED` state, not a
  dependency.
- Docs file ownership overlaps across the two planners' step sets:
  `docs-progress-capture` (`steps-core.md:167-185`) touches
  `docs/1.5.0/components/TerminalProgress.md` and `FileLogging.md`, while
  `docs-progress-contract` touches `TerminalProgress.md` (+5 more files + `README.md`)
  and `docs-session-capture` touches `FileLogging.md` (+`LogOutput.md`,
  `TerminalInputStream.md`, `ConsoleController.md`, `architecture/README.md`,
  `arguments/**`). Two steps claiming the same file with partially duplicated
  acceptance criteria (`FileLogging.md` session-capture content is specified in BOTH
  `docs-progress-capture` acceptance and `docs-session-capture` goal) will produce
  conflicting edits or double work.

Required change: reconcile into one docs step set — either keep the two finer-grained
`docs-and-publication` steps and delete `docs-progress-capture` from `steps-core.md`, or
merge all docs work into sequential steps with real ids, disjoint `touches`, and
`depends_on` pointing at actual step ids. `user-decision-on-docker-images-publication`
must become a blocking state annotation, not a dependency.

### F3 — MEDIUM: `FileLoggingConfigurations` constructor change breaks test compilation; no step owns the fix and step ordering can hit it

Adding two parameters to the full `FileLoggingConfigurations` constructor
(`FileLoggingConfigurations.java:36-58`) breaks three call sites in
`core/src/test/java/io/github/dp3510/core/tools/debugging/FileLoggingIntegrationTest.java`
(full-constructor calls at ~lines 104, 298, 339 — verified). `mvn -q compile` (the
acceptance command of `file-logging-config-surface`) does NOT compile tests, so that
step will pass while leaving the test tree broken. `mvn test -Dtest=...` compiles ALL
test sources, so `tests-progress-line` — which `depends_on` only
`progress-full-width-line` (`steps-core.md:126`) — can be scheduled right after the
parallel wave, before `tests-session-capture` (the only step touching
`FileLoggingIntegrationTest.java`) runs, and will fail at test-compile through no fault
of its own. `FileLoggingRebuildIntegrationTest.java` and `CoreStarterProgressTest.java`
only use the no-arg constructor / save-restore — unaffected (verified).

Required change: add the three `FileLoggingIntegrationTest` call-site updates to
`file-logging-config-surface`'s `touches`/`outputs`/acceptance (it is the step that
breaks them; sequential overlap with `tests-session-capture` is legal — only parallel
waves require disjoint touches), or add an explicit `depends_on` edge. Also note
`terminal-session-capture-controller`'s `depends_on: [file-logging-config-surface]` is
unnecessary (the controller takes `runDirectory`/`sessionFileName` params and never reads
the config fields) — harmless but misleading.

### F4 — LOW: `captureDirectWrite` contract contains a self-correcting drafting artifact

`terminal-session-capture.md:100-103` reads: "Returns `void`-equivalent logging
semantics: internally returns `ProcessingResult<Boolean>`; callers may ignore the
result ... Actually spec it as returning `ProcessingResult<Boolean>` and callers ignore
it." A fresh implementer must guess which sentence is normative. Required: rewrite as a
single precise signature — `public static ProcessingResult<Boolean>
captureDirectWrite(PrintStream targetStream, String text, boolean errorStream)` —
self-logging, result ignorable.

### F5 — LOW: publication commit split merges two concerns

`docs-and-publication.md:123-124` puts "progress line ... + terminal session capture
classes/wiring" in ONE implementation commit. House rule splits commits by concern;
progress-line and session-capture are independent features with disjoint files. Required
(or recommended): split into an impl-progress commit and an impl-capture commit, keeping
tests/docs/docker commits after. Core version correctly stays unchanged; `dev` branch and
push-only-on-approval are honored; docker-images publication is properly escalated as an
open question with a `BLOCKED` step — all good.

## Step-table issues (summary)

- `steps-core.md` internal graph is acyclic and the claimed parallel pair
  `progress-full-width-line` ∥ `file-logging-config-surface` has genuinely disjoint
  `touches` (3 progress/terminal files vs 2 config/builder files) — the pair itself is
  safe; the hazard is downstream test compilation (F3), not the pair.
- All step ids in `steps-core.md` are well-formed per the schema; sizes are reasonable
  (`terminal-session-capture-controller` is the largest — one new class with a detailed
  §2 contract; acceptable for one focused session, though the UTF-8 drain strategy is
  explicitly left to the implementer — borderline but backed by an observable acceptance
  criterion: no mojibake on split multibyte).
- `docs-and-publication.md` ids/dependencies need the F2 reconciliation before the merged
  table can be executed.
- Stage `expl` used for `docker-env-sync`/`docker-images-sync`/`expl-expectations-verify`
  is odd for file-editing steps but schema-legal; cosmetic.

## Verification realism

- All named test classes exist: `TerminalProgressLineBuilderTest`, `TerminalProgressTest`,
  `TransientProgressFooterControllerTest`, `PreTerminalProgressRendererTest`,
  `ConsoleFooterCompositionTest`, `CoreStarterProgressTest`, `TerminalTest`,
  `FileLoggingIntegrationTest`, `FileLoggingRebuildIntegrationTest` — all verified under
  `core/src/test/java/io/github/dp3510/core/`. `TerminalSessionCaptureControllerTest` is
  correctly marked new.
- Commands are real for this repo: `cd core && mvn test`, `mvn -q compile`,
  `mvn -B -ntp -f core/pom.xml clean verify` (README.md:97). Targeted `-Dtest=` lists are
  valid surefire syntax.
- Docs verification greps (`root@`, `VAULT_TLS_VERSION`, `38%`, `FILE_LOGGING_MODE`)
  target real files/paths (`docker/java-21/**`, `docs/1.5.0/**`, `expl/docker/` all
  verified to exist).
- Contract implementability is good overall: method signatures, file format
  (`[user-input:<kind>] <line>`), failure policy (mirror `FileLogSink.reportFailure`,
  `FileLogSink.java:158-166`), env-var semantics (defaults, `hasSameLifecycleSettings`
  restart path — verified at `FileLoggingConfigurations.java:69-79`), and wrapper
  ordering/identity-check analysis (`TransientProgressFooterController.java:234`)
  are specified precisely enough for a fresh agent. `Environment.parseBoolean`/
  `parseString` overloads verified at `Environment.java:49-113`.

## Open questions / unverified assumptions

- Whether secrets typed into interactive commands should be captured verbatim is carried
  as PLAN.md open question 1 — appropriately surfaced, not silently decided (the section
  does pick verbatim as the working decision with opt-out; acceptable pending user gate).
- The 8 KB decode-drain threshold in `terminal-session-capture.md` §2 is a suggested
  bound, not a hard contract — acceptable given the stated acceptance criterion.
