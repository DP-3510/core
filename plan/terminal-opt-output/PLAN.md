# terminal-opt-output — follow-up to terminal-rework

Two concerns, user-directed 2026-10-22:

1. `--opt` meta flag (MANDATORY for every command, same mechanism as `--help`):
   `<command> --opt` prints a SHORT table `<arg-name> <description>` — compact
   variant of `--help`. Implement as 4th core `LxTerminalMetaFlagInt`
   (`OptMetaFlagModule`) + `CommandDocsFormatterModule.formatArgsSummary()` +
   registration in `TerminalModule` ctor. Inherits SHOW_HELP semantics (no
   execution, no approval), TAB-completion candidates, and polymorphism.

2. Strict command output rule: ALL command output goes through core output
   tools — `Output.*` helpers or `LogOutputModule.printCommandOutput` (the
   console command-output channel, HelpCommand precedent). NO direct
   `System.out`/`System.err` in `available_commands/**`. Interactive prompts
   become newline-terminated lines via printCommandOutput (user decision:
   prompts are lines, user hits Enter on fresh line). `ClearCommand` ANSI
   sequence also routed for uniformity. TerminalModule's own console IO is
   infrastructure, not a command — out of scope.

Acceptance: `mvn clean verify` green; `check-docs.sh` green; zero System.out
in available_commands; `--opt` covered by tests + docs.
