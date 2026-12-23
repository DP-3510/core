# Core operations

Operator-facing pages for running and supporting a core-based application: interactive terminal
usage, known design constraints and limitations, and platform support boundaries.

| Page | Purpose |
|------|---------|
| [Terminal usage](terminal.md) | Async commands, interruption, command registration, programmatic invocation, progress output |
| [Terminal commands walkthrough](examples/terminal-session.md) | Guided operator session: every built-in `$` command with verified names and representative output |
| [Known issues](known-issues.md) | Closed registry of the `2.0.x` line: intentional constraints, API-forced residuals, deferred work, and resolved findings |
| [Platform support](platform-support.md) | Verified vs unverified platforms, terminal/filesystem/Docker constraints, OOM behavior |

Task-oriented consumer guides (bootstrap, configuration, execution, logging, performance) live
under [guides/](../guides/); the breaking-change reference is
[guides/migration.md](../guides/migration.md).

**Last verified:** 2.0.0 — 2026-12-16
