# interfaces-reorg — split the flat `interfaces` package into role-based subpackages

## Goal

`core/src/main/java/io/github/dp3510/core/interfaces/` holds ~78 `Lx*Int` interfaces in one
flat package. User request (2026-12-16): create subdirectories to sort interfaces, grouped
**by role** following core convention (role suffixes: Command, Setter, Builder, Configurations,
Handler, Parser, Adapter, Controller, Validator; interfaces end `Int`).

## Decisions (user, 2026-12-16)

- **Compatibility: BREAK packages.** 2.0.0 is still beta/unreleased — fully-qualified names
  may change; no deprecated forwarding stubs.
- **Grouping: BY ROLE** (not by domain module) — subpackages reflect the interface's role
  (e.g. lifecycle, listener/callback, configuration, provider/controller, etc.), following
  core's role-suffix convention.

## Scope

- All `Lx*Int` interfaces under `io.github.dp3510.core.interfaces` (78 files incl. `Processing`).
- Every importer repo-wide must be updated (same repo: `core/src/main`, `core/src/test`).
- Public API break is accepted; CHANGELOG must record the package moves.
- Downstream repos (infra-plane-integration-sdk etc.) will need a follow-up import sweep —
  record as follow-up, do not touch other repos in this initiative.

## Pipeline state

- INTAKE → research (role classification + proposed grouping) → plan → user approval → execute.
