# Research index — strict-output-commands

Four explore agents researched; full reports delivered to orchestrator 2026-12-14. Key distilled facts:

## Core progress (agent 246645da)
- `TerminalProgressState.percent` is `int` (TerminalProgressState.java:12); `updatePercent(int)` on LxTerminalProgressInt. 9-decimal percent requires state/API change for PERCENT mode; STEPS mode recomputes BigDecimal at render (scale 4 → raise).
- Line assembly: TerminalProgressLineBuilder.processing() :161-207; format `[bar] pct %` + ETA suffix; name NOT in line; description is separate caption row (TerminalProgress.buildCaptionLine :993-1031, renderCaptionOnce :958-991).
- Nested rows: TerminalProgressDisplayController SESSIONS LinkedHashMap root→leaf, MAX_VISIBLE_PROGRESS_ROWS=8, collapse "… +N more"; no indentation; depth in ProgressSession.depth unused by renderer.
- Footer commit: NestedTerminalProgressSessionRenderer → display controller → backend (Interactive/PreTerminal/Simple).
- AnsiText: padRight, fetchVisibleLength, repeatChars; no padLeft/truncate/center.
- Output.java: reflective formatter, NO table/grid formatter; OutputStatus enum colors; isSensitiveName redaction.
- Commands registered in setters/CommandSetter.java:46-81 (full table in research).
- Environment: tools/Environment.java immutable wrapper, system() snapshot at ModuleManager init; asMap() exposes all; with() creates override. edit-env-var edits runtime override map only (no .env write).
- Env var inventory = builders/env/configurations/*Builder.java parse calls (de-facto registry, no dedicated list).
- FileLoggingController RUN_FOLDER_NAME="<run>" :21; collisions <run>-N; archived yyyy.MM.dd-NN / !…; modes ALL_IN_ONE/PER_TYPE/MIXED; terminal-session.log capture.
- Log line format: `[yyyy-MM-dd] [HH:mm:ss.SSS]\t[LEVEL padded]\tmessage`; continuations = stack traces/data dumps; PER_TYPE files per level.
- Tests that will break: tools/progress tests, TerminalProgressNestingTest, ConsoleFooterBlockTest, CoreStarterProgressTest (known ETA flake).

## Ecosystem commands (agent ce6dbf38)
- Full inventory captured: core 24 registrations, SDK(L1) 4, infra-plane 17, MDC 10, FE 12, QRE ~40, RMDC 14, binance-data-collector legacy 4 (no $ prefix, Command_Int), console-controller custom, runtime-feature-engine/network-controller/runtime-decision-engine/order-execution-clients-messenger-tlg/hyperliquid = no commands yet.
- Hazards: $ modules-stats putIfAbsent no-op in MDC/QRE (only FE replaceCommand works); -stats vs -status split in legacy binance repo; runtime-stats vs runtime-status near-collision; hidden-alias inconsistency; RMDC help uses System.out.print + LxCommandInt.
- All repos use dev as working branch; CI on main; QRE AGENTS.md: split commits on dev, merge only on explicit request.

## Stats/audit reference (agent 1121e897)
- QRE has StrictTableRenderer + CommandOutputFormatter (commands/common/) — port candidates to core.
- QRE stats: StatisticsCalculator fold pattern, MetricsTableBuilder (count/min/avg/max), DotChartBuilder/BalanceLineChartBuilder ASCII charts, StatsFormatter BigDecimal scale-4.
- quant-sdk: PercentileMextric, CumulativeMetric, DifferencesMetric (gap-series precedent).
- Log parser design: header regex `^\[\d{4}-\d{2}-\d{2}\] \[\d{2}:\d{2}:\d{2}\.\d{3}\]\t\[LEVEL\]\s*\t`; continuations attach to record; stream files, never load whole; dedupe MIXED mode; skip terminal-session.log for structured audit.
- Recommended: tools/debugging/audit/{LogLineParser,LogEntry,LogFileReader,LogAuditCalculator,LogAuditStatistics} + LogsAuditCommand ($ logs-audit).

## Docker/expl (agent ec2bc784)
- docker-images: only prose updates — java-21/README.md:81-86 name current-run; java-21/core-env/debugging.env:25-27 comment.
- core/docker/java-21/core-env/debugging.env.example:25-27 mirror comment.
- core/expl/environment/file-logging.env.example:45-52 hardcodes <run>/<run>-N + Windows note → rewrite for current-run.
- core/expl/README.md:124 <run> mention.
- core docs: FileLogging.md 26 refs, platform-support.md:75-93, getting-started.md:236, README.md:77,134-135, CHANGELOG.md:164-166, logging-and-diagnostics.md:33-38, FILE_LOGGING_BASE_DIRECTORY.md, FILE_LOGGING_ENABLED.md.
- Tests referencing <run>: FileLoggingIntegrationTest (9), TerminalTest:299, PerformanceMonitorTest:482.
- No command names anywhere in docker configs; terminal README table at docs/1.5.0/terminal/README.md:79-110 needs new rows.
