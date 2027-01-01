# core

`io.github.dp-3510:core` is the L0 foundation library of the DP-3510
ecosystem: terminal engine, module system, execution engine, logging,
HTTP clients and var/secrets machinery that every SDK and application
builds on. It depends on NO other DP-3510 repo.

Repo type: **L0** (foundation library — per
`~/.config/devin/plugins/dp3510-dev-protocol/standards/repo-organization.md`).

## Repository workflow rules

This repository (`DP-3510/core`) is PUBLIC under the Apache License, Version 2.0.

- `main-dev` is the author's main development branch — all day-to-day work happens on it.
- All changes must be made first on the `main-dev` branch — never start work directly on `main`.
- Do not merge or promote anything to `main` until the GitHub CI run on `main-dev` passes.
- Only after a green CI run on `main-dev` may the change be merged to `main`.

## Command help taxonomy (user-mandated)

`$ help` output is organized BY LAYER, and core owns the taxonomy:

- Sections render in dependency order: CORE first, then L1 SDKs
  (infra-plane-integration-sdk, gpu-sdk, ui-sdk), then L2 apps.
- Within each layer section, commands are grouped into category
  tables defined by core's command contract (stats commands,
  vars interaction commands, modules interaction commands, plus
  any further core-defined categories).
- Every layer MUST declare its commands' help category through the
  core command metadata — never invent a per-app layout; an
  uncategorized command lands in the layer's "other" group.
- The rule applies identically to every layer including core
  itself — core's own commands are grouped by the same scheme.

## Logging discipline

Every `ProcessingResult` auto-emits a `LogEvent` gated by the
per-status `*_OUT_PUT` toggles (`INFO_OUT_PUT` defaults OFF).
Routine/per-invocation diagnostics — parse results, chain
segment lifecycle (started/dispatched/skipped/succeeded/finished),
meta-flag extraction/application, approval collection/decisions,
per-request progress — MUST use `LogStatus.INFO`, never
`LogStatus.MESSAGE`. `MESSAGE` is reserved for genuine
user-facing milestones (boot banners, start/stop of sessions and
modules, registration of commands/flags, task/cycle completion).
Failures stay `WARNING`/`ERROR`/`EXCEPTION`.

## Build

Java 27 Maven library (`maven.compiler.release=27`). The buildable
module is the `core/` subdirectory (`core/pom.xml`, `core/src/`); the
repo root has no pom.

```bash
cd core
mvn -B -ntp clean verify
```

From the repo root the equivalent is
`mvn -B -ntp -f core/pom.xml clean verify` (what CI runs).

Install the snapshot locally for downstream consumers (L1 SDKs and L2
apps):

```bash
mvn -B -ntp -f core/pom.xml clean install
```

## Tests

JUnit 5 tests live under `core/src/test/java/` mirroring the production
package layout and run via Maven Surefire as part of `clean verify`.
The default run excludes tests tagged `slow`, `concurrency`,
`integration`; the opt-in profiles `-Pslow-tests`,
`-Pconcurrency-tests`, `-Pintegration-tests` re-include each tier and
`-Pall-tests` restores the full unfiltered run. JMH benchmarks
(`src/jmh`) compile with the test sources but execute only via
`-Pbenchmarks`; JCStress stress tests (`src/jcstress`) execute only via
`-Pjcstress`.

## Documentation gate

Markdown under version control is linted by `tools/docs/check-docs.sh`
(markdownlint-cli2 + link check + mermaid check + `Last verified`
freshness footer on evergreen `docs/` pages). Tool dependencies install
with `npm ci --prefix tools/docs`. Frozen snapshots under `docs/<digit>*/`
and templates under `docs/templates/` are exempt from freshness footers.
