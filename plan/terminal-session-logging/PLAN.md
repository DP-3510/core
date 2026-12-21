# PLAN — terminal-session-logging

- Slug: `terminal-session-logging`
- Created: 2026-12-12
- Last updated: 2026-12-12
- STATUS: CLOSED
- Work type: `impr` (purpose branch `dev`); core version unchanged.

## Goal and one-sentence outcome

Make the terminal progress line span the full terminal width, print the final progress bar
directly on one line (not inside a `ProcessingResult` message), and — when file logging is
enabled — mirror the whole terminal session (all console output plus all user input) into
the run's log files, while syncing the docker/java-21 env presets with reality.

## Confirmed scope and explicit non-goals

In scope (user-confirmed at intake, see `STATUS.md`):

- Progress line occupies the full terminal width.
- Final progress bar emitted via direct println on one line; final `ProcessingResult`
  message becomes stats-only; final output also lands in file logs.
- File logging captures ALL terminal output and ALL submitted user input when enabled.
- docker/java-21 preset cleanup + docker-images sync decision.

Non-goals: core version bump; per-keystroke echo replay; masking secrets in captured
input (verbatim capture chosen — see open questions); `main` branch work; changes to
`LxTerminalProgressInt` API surface.

## Current-state constraints with evidence references

- `TerminalProgressLineBuilder.processing` shrinks the bar to ~1/4 width
  (`core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressLineBuilder.java:166`);
  `TerminalFooterLineValidator.validateWidth` rejects `allocatedVisibleWidth >= terminalWidth`
  (`core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalFooterLineValidator.java:88`).
- Final bar is embedded in the second `ProcessingResult` message
  (`TerminalProgress.java:466-485`, `buildFinalBarMessage` at :556).
- File logging sees only `LogOutput.print` traffic; `printCommandOutput`, raw
  `System.out/err`, `ConsoleController.writeRawString`, footer frames bypass it
  (`tools/debugging/LogOutput.java:58-64`, research §1/§4).
- Input echo in enhanced mode bypasses `System.out` (`TerminalInputStream.submitLine` →
  `CONSOLE_CONTROLLER.writeRawString`); per-line capture point is
  `Terminal.processTerminalInput` (`Terminal.java:263-291`).
- Two existing System.out/err wrappers (`ConsoleController`,
  `TransientProgressFooterController`) use `== System.out` identity checks — capture
  wrapper ordering must be defined.
- `FileLogSink.stripConsoleColors` strips only SGR colors; cursor/erase sequences need
  wider sanitizing for captured bytes.
- Env coverage in docker presets is already in sync; real drift is cosmetic
  (`research/docker-template-drift.md`, `sections/docker-env-sync.md`).

## Conventions that implementation must follow

DP-3510 style rule: `ProcessingResult<T>` returns, try/catch per method, section comments,
import headers, no lambdas/streams/`var`/Javadoc in production, anonymous classes for
callbacks, env vars via `FileLoggingConfigurationsBuilder` + `Parse` pattern, kebab/UPPER
naming. Tests may use normal JUnit idioms. No core version bump.

## Proposed structure

See `sections/core-progress-line.md`, `sections/terminal-session-capture.md`,
`sections/docker-env-sync.md`, `sections/docs-and-publication.md`,
`sections/steps-core.md`.

- Modify: `TerminalProgressLineBuilder`, `TerminalFooterLineValidator`, `TerminalProgress`,
  `FileLoggingConfigurations`, `FileLoggingConfigurationsBuilder`, `FileLoggingController`,
  `ConsoleController`, `TransientProgressFooterController`, `Terminal`,
  `docker/java-21/**`.
- New: `tools/debugging/TerminalSessionCaptureController.java` (+ its test).
- New env vars: `FILE_LOGGING_TERMINAL_CAPTURE` (default true),
  `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME` (default `terminal-session.log`).

## Ecosystem integration plan

Core-only code change; downstream layers (SDK, services) inherit behavior automatically.
New env vars must later be mirrored into docker-images `debugging.env` presets — flagged
as an open publication question. No infra-plane or SDK code changes required.

## Data contracts, including remote-config and remote-report design when relevant

Session file format: sanitized UTF-8 text mirror; user input lines recorded as
`[user-input:<kind>] <line>` (`kind` = `command` / `command-answer` / `invalid`).
No remote-config/report surface changes.

## Deployment plan

See `sections/docker-env-sync.md`: remove stray leaked line in both repos'
`add-env/infr.env(.example)`, enumerate `FILE_LOGGING_MODE` values, drop dead
`VAULT_TLS_VERSION` comment, add the two new `FILE_LOGGING_TERMINAL_*` vars to
`debugging.env(.example)` files once the config surface lands. docker-images repo gets
its own branch/commit only on explicit user approval.

## Control and operational surface

- New env vars `FILE_LOGGING_TERMINAL_CAPTURE`, `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME`.
- Session mirror file `terminal-session.log` inside the file-logging run directory.
- Final progress bar appears as a direct console line plus stats-only
  `ProcessingResult` message.

## Step decomposition

See `sections/steps-core.md` (8 core steps) and `sections/docs-and-publication.md`
(docs/config/publication steps). Two implementation steps are parallel-safe:
`progress-full-width-line` ∥ `file-logging-config-surface`.

## Verification plan

- `cd core && mvn -q compile`
- Targeted: `cd core && mvn test -Dtest='TerminalProgressLineBuilderTest,TerminalProgressTest,TerminalSessionCaptureControllerTest,FileLoggingIntegrationTest,FileLoggingRebuildIntegrationTest,TerminalTest,ConsoleFooterCompositionTest,CoreStarterProgressTest'`
- Full: `cd core && mvn test`; README verify: `mvn -B -ntp -f core/pom.xml clean verify`

## Publication plan

Purpose branch `dev` in core; commit split implementation → tests → docs → docker/config;
push `origin dev` at the end; merge to `main` only on explicit user request. Core version
unchanged. docker-images repo: separate branch/commit pending user decision.

## Open questions

1. Verbatim capture of secrets typed in interactive commands (env editor, secret loaders)
   — plan currently captures verbatim with `FILE_LOGGING_TERMINAL_CAPTURE=false` opt-out.
2. docker-images repo publication: approve edits there? which branch?
3. `VAULT_TLS_VERSION` commented lines — plan removes them as dead config.
4. docker-images `docker-compose.yml` hardcoded `/srv/docker-fs` shared.env mount — plan
   leaves it (operator config).
