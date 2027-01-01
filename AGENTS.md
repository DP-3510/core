# Repository workflow rules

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
