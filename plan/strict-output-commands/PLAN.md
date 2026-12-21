# PLAN — strict-output-commands

- slug: strict-output-commands
- created: 2026-12-14
- last-updated: 2026-12-15 (rev2 after 3 critic verdicts — all CHANGES resolved)
- STATUS: IN_REVIEW
- work type: dev+opt mixed → purpose branch `dev` everywhere (user-directed)

## Goal

One overnight initiative delivering: (1) `current-run` folder name, (2) strict
fixed-width progress bars with 9-decimal percent and in-line description,
(3) `$ env` / `$ env-var` / `$ env-edit` / `$ log-audit` commands, (4)
ecosystem-wide short command names with zero aliases, (5) strict table
output tooling, (6) docs/expl/docker updates, (7) split commits + push to
`dev` per repo (no merges).

## Confirmed scope / non-goals

Scope: core (all items) + command renames in infra-plane-integration-sdk,
infra-plane, market-data-collector, feature-engine, quant-research-engine,
runtime-market-data-collector, binance-data-collector (legacy strings only);
docs/expl/docker-images comment updates.

Non-goals: merging to main; porting legacy binance-data-collector to
LxCommandInt; converting every stats command body to strict tables (follow-up);
rewiring consumer progress call-sites (separate nested-progress initiative);
console-controller custom console; repos with no commands.

## Current-state constraints (evidence)

See `research/00-index.md` (full distilled research with path:line refs).
Key: percent int-state (no API change needed — rendering-only fix);
caption row exists and is retired; `<run>` literal at
FileLoggingController.java:21; no table formatter in Output.java;
Environment override tracking absent; QRE/MDC `modules-stats`
putIfAbsent collision; RMDC help uses System.out.

## Conventions

DP-3510 style (ProcessingResult<T>, validators, section comments, no
streams/lambdas/var); kebab commands; `-stats` suffix; zero aliases;
strict fixed-width columns; `~` truncation marker; docs in
`docs/1.5.0/`; version bump core `pom.xml` + `MainConfigurations.CORE_VERSION`
together if APIs change (they don't — additive only, so optional; decide:
bump to next snapshot? Core is already 1.5.1-beta-01-SNAPSHOT — keep).

## Proposed structure / ecosystem / data contracts / deployment / ops

Fully specified in sections:
- `sections/progress-format.md` — line grammar, width budget, files, tests.
- `sections/commands-and-output.md` — naming rule, core rename table, new
  commands, table tool, audit engine package.
- `sections/ecosystem-and-publication.md` — per-repo rename tables, docs,
  docker, build order, commit split, push plan.

Data contracts: `Environment` gains overridden-key tracking (additive).
No remote-config/report impact. Deployment: docker-images comment-only.
Ops surface: the command tables themselves + `docs/1.5.0/terminal/README.md`.

## Step decomposition (rev2 — post-critique)

Core (dependency order):
- C1 `<run>`→`current-run` + legacy `<run>` dir migration in recovery + tests + expl/docker-env comments — independent, first.
- C2 AnsiText helpers (padLeft/truncate) + Output.formatTable/printTable.
- C3a Strict progress line builder + percent-9 + ETA field (TerminalProgressLineBuilder + AnsiText consumers).
- C3b Caption machinery removal across ALL files (interface, renderers, ConsoleController, TerminalInputStream, display controller, test helpers).
- C3c Final/emergency/collapsed lines same grammar + all progress/footer/input tests.
- C4 Environment override-key tracking.
- C5 env/env-var/env-edit commands + EnvironmentInspectorTool + registration.
- C6a Log-audit engine package (LogEntry/LogLineParser/LogFileReader/LogAuditVisitorInt/LogAuditStatistics).
- C6b LogsAuditCommand + output sections.
- C7 Command renames in CommandSetter + HelpCommand strict tables + FileLogSink.ANSI_COLOR_PATTERN public.
- C8 Core docs (terminal README, FileLogging, platform-support, TerminalProgress.md, CHANGELOG, expl, docker-env).
- C9 Core `clean verify` + `clean install` SNAPSHOT.

Ecosystem (after C9; each = renames+help+hardcoded refs+tests, then verify+install/commit):
- E1 infra-plane-integration-sdk (incl. L1CommandSetterTest).
- E2 infra-plane.
- E3 market-data-collector.
- E4 feature-engine (L2CommandSetter keys, L2StartupValidator.REQUIRED_COMMANDS, TerminalRuntimeTest).
- E5 runtime-market-data-collector (+help normalization to LogOutput/non-interactive).
- E6 quant-research-engine (~40 renames + AGENTS.md/notes command refs).
- E7 core-test-layer (assertion updates).
- E8 binance-data-collector legacy (mechanism check for all-status; fetchCommand call site; dirty-tree care; best-effort build).
- E9 docker-images comments.
- E10 Publication: per-repo split commits on dev + push (interleaved after each repo's verify).

Tests stage: embedded per step. Docs stage: C8, E6-docs, E9.

## Verification plan

Per repo: `mvn -B -ntp -f <path>/pom.xml clean verify` (implementer confirms
pom path first). Core baseline 523 tests. Post-rename grep for removed names.
Core install before downstream builds.

## Publication plan

`dev` branch per repo; split commits by concern (impl/tests/docs/config);
push `origin dev` per repo after verify; NO merges; no push of unrelated
changes; report at `plan/strict-output-commands/FINAL-REPORT.md`.

## Open questions

None blocking — all user decisions recorded in STATUS.md. Deferred:
whether `env-var` accepts a CLI arg (chose interactive prompt for
consistency); exact audit command arg support (none — auto-detect run dir).
