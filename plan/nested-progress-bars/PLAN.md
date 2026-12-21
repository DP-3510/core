# PLAN — nested-progress-bars

## Goal

Every observable action gets its own live progress bar, always output, at every layer —
with **nested** bars (parent stays live while child bars run) and unchanged logging.
Ecosystem-wide adoption; this plan tree lives in `sdks/core`.

User rule (verbatim): "it must output always, per action bar, like downloading zip
archive, parsing, saving, and etc, but must be applied on each layer."

## Design summary (core)

True parent-child sessions rendered through ONE composite display owner
(`TerminalProgressDisplayController`) that holds the single footer lease/wrapper.
Per-session `LxTerminalProgressRendererInt` facades route frames into a capped
multi-row `TerminalFooterBlock`. `TerminalProgress` state machine, line builder,
blink driver, and final-line/logging protocol stay untouched. Implicit parent =
innermost live session; explicit parent via new overloads. Additive API;
`LxTerminalProgressInt` unchanged. Full rationale:
`sections/core-nested-bars.md`.

## Steps (26)

### Core capability — `sdks/core` (8)

| id | title | depends |
| --- | --- | --- |
| CORE-01 | Freeze public API additions (parent-aware overloads, `fetchActiveStates()`, resolver overload) | — |
| CORE-02 | Multi-row footer block geometry (`TerminalFooterBlock`, `TerminalInputStream` N progress rows) | — |
| CORE-03 | ConsoleController block APIs (`renderFooterBlock`/`commitFooterBlock`) | CORE-02 |
| CORE-04 | Pre-terminal multi-line footer (`TransientProgressFooterController`) | CORE-02 |
| CORE-05 | Composite display + per-session renderer facade | CORE-01,03,04 |
| CORE-06 | Controller session registry + nesting | CORE-01,05 |
| CORE-07 | Nested lifecycle/logging/regression tests | CORE-06 |
| CORE-08 | Docs & release notes, version decision | CORE-07 |

### Consumers (18)

| id | repo | title | depends |
| --- | --- | --- | --- |
| MDC-01 | market-data-collector | Fix advance-at-top day-bar semantics (load + integrity paths) | — |
| MDC-02 | market-data-collector | Thread progress context through handlers/validators/parsers/writers | CORE API shape |
| MDC-03 | market-data-collector | Load-path action bars (download, parse, merge, JSON build, placeDocs, report) | MDC-02, CORE-NESTED |
| MDC-04 | market-data-collector | Integrity-path action bars (~12 silent action groups) | MDC-02, CORE-NESTED |
| MDC-05 | market-data-collector | Progress dev-test coverage (nested recording doubles) | MDC-03,04 |
| FE-01 | feature-engine | Thread progress through loader/handler chain | CORE API shape |
| FE-02 | feature-engine | Market-data chunk fetch bars (MarketDataLoader) | FE-01, CORE-NESTED |
| FE-03 | feature-engine | Warm-up assembly day-loop bar | FE-01, CORE-NESTED |
| FE-04 | feature-engine | Batched-computation slice-loop bars (parallel-safe) | FE-01, CORE-NESTED |
| FE-05 | feature-engine | Schema-sync + report-save bars | FE-01, CORE-NESTED |
| FE-06 | feature-engine | `removeParsedFeatures` progress bar (currently none) | — |
| FE-07 | feature-engine | Parallel-executor progress regression check | FE-02..05 |
| QRE-01 | quant-research-engine | Per-chunk progress in KlineLoader/AggTradesLoader (null → real) | CORE-NESTED |
| QRE-02 | quant-research-engine | Sequential-bar pre-pass UX decision | CORE-NESTED |
| QRE-03 | quant-research-engine | Artifact-writer flush loop assessment | ASSESS |
| RMDC-01 | runtime-market-data-collector | Catch-up bar semantics decision | ASSESS → CORE-NESTED |
| RMDC-02 | runtime-market-data-collector | Catch-up backlog progress bar | RMDC-01, CORE-NESTED |
| SDK-01 | infra-plane-integration-sdk | Verify SDK needs no consumer work | — |
| IP-01 | infra-plane | Verify infra-plane needs no server-side bars | — |

## Ordering

Wave A (no core dependency): CORE-01+02, MDC-01, FE-06, QRE-03, RMDC-01,
SDK-01, IP-01. Wave B: CORE-03..06, MDC-02, FE-01. Wave C: CORE-07/08,
MDC-03..05, FE-02..05/07, QRE-01/02, RMDC-02.

Prerequisite for consumer verifies: `mvn install` of core (+ SDK) `-SNAPSHOT`
after CORE-06 lands.

## Key behavioral change (must be accepted)

A second `startProgress` while a session is active no longer fails with the
"already active" WARNING — it becomes a nested child. Consumers' `hasActiveProgress`
guards (MDC `TerminalProgressSupport`, QRE copy) change semantics; MDC-02/FE-01/QRE-01
re-audit them. `fetchActiveState()` returns the innermost session.

## Open questions for user

1. Visible-row cap for nested bars (proposed 8) — OK?
2. Interrupt semantics: no parent→child cascade proposed — OK?
3. Caption policy: innermost session only occupies caption row — OK?
4. Core version bump / `MainConfigurations.CORE_VERSION` coordination at CORE-08?

## Docs

- Research: `research/core-progress-internals.md`, `research/ecosystem-progress-audit.md`
- Sections: `sections/core-nested-bars.md`, `sections/consumer-rewiring.md`
- Mailbox request filed: `sdks/core/orch/inbox/T-0001.md` (OPEN, informational)
