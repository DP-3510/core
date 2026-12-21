# perf-stats-file-log

- created: 2026-12-13
- last-updated: 2026-12-13
- STATUS: APPROVED (user authorized autonomous execution: implement on
  `dev`, keep core version, then push dev and merge to main)

## 1. Goal

Periodically save the performance metrics snapshot into the file log.
Default interval 60_000 ms (1 minute), configurable via a new
`PerformanceConfigurations` env-driven config module.

## 2. Confirmed scope / non-goals

Scope:

1. `configs/PerformanceConfigurations` — immutable config:
   `PERF_STATS_LOG_ENABLED` (default `true`),
   `PERF_STATS_LOG_INTERVAL_MS` (default `60000`), `ARE_SET` pattern.
2. `builders/env/configurations/PerformanceConfigurationsBuilder` —
   `Environment.parseBoolean`/`parseLong` with those defaults.
3. `ModuleBuilderController` registers the config module;
   `ModuleManager` gains typed `PERFORMANCE_CONFIGURATIONS`.
4. `PerformanceMonitor` writes a file-only stats line every interval while
   active, via `LogOutput.print(text, false, LogStatus.INFO, false)`
   (consoleOutput=false → file sink only; FileLogSink already strips ANSI).
   Falls back to defaults when the config module is absent.
5. Env preset sync: `PERF_STATS_LOG_ENABLED`/`PERF_STATS_LOG_INTERVAL_MS`
   added to `debugging.env`/`debugging.env.example` in core's
   `docker/java-21/` mirror and in the docker-images repo.
6. Tests + CHANGELOG + component docs.

Non-goals: no version bump, no console spam (file-only lines), no
standalone always-on stats daemon independent of the monitor — file
entries are produced while the performance monitor is active.

## 3. Steps

- pl-01 impl: config class + builder + ModuleBuilderController/ModuleManager
  wiring + unit tests for builder parsing.
- pl-02 impl: PerformanceMonitor interval file-write + tests.
- pl-03 docs: CHANGELOG, `PerformanceMonitor.md`, README feature bullet,
  docker/java-21 env examples + docker-images env presets.

## 4. Verification

`mvn -B -ntp -f core/pom.xml clean verify`; spot-check file-only line
format in tests (mock/capture the file sink or assert the emitted text).

## 5. Publication

Explicitly authorized by user (going away): split commits on `dev`, push
`origin/dev`, fast-forward `main`, push `origin/main`. docker-images repo:
commit+push+merge its env change only if keys are added there.
