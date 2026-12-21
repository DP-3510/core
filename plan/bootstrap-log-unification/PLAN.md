# PLAN — bootstrap-log-unification

## Goal

One strict identical bootstrap-log template across all ecosystem apps. Same apps +
same deps must emit the same log structure. Per-app names/versions/step counts may
differ as content; structure, markers, ordering, and completion lines must not.

## Canonical template (target)

```
<=== L0 CORE STARTED ===>                      (core, always)
Terminal progress [core-bootstrap] ...        (13 steps; skipped-count semantics unchanged)
<=== L0 CORE LAYER LOGS ENDS HERE ===>
Core bootstrap completed successfully.

<=== L1 <SDK-NAME> STARTED ===>                (L1 apps only)
Terminal progress [l1-bootstrap] ...          (6 steps, titled)
<=== L1 <SDK-NAME> LAYER LOGS ENDS HERE ===>
L1 bootstrap completed successfully.

<=== L2 <APP-NAME> STARTED ===>
Terminal progress [l2-bootstrap] ...          (N steps, titled "Starting L2 <app>.")
<=== L2 <APP-NAME> LAYER LOGS ENDS HERE ===>
L2 bootstrap completed successfully.
```

Rules: exactly ONE ENDS-HERE banner per layer per path (success AND degraded paths
emit the same banner; severity of accompanying message may differ). No app-specific
sections inside the banner block. `Main` owns: `setAppVersion` → `initTerminal` →
starter `processingWithResult` → FAILED guard → terminal start.

## Divergences to fix (from research/bootstrap-log-inventory.md)

1. **Core**: `CORE_AUTO_START=false` early return emits no ENDS-HERE banner
   (`CoreStarter.java:105`); same gap in `L1AppStarter.java:64`.
2. **L1 SDK**: `l1-bootstrap` runner call untitled (2-arg overload).
3. **QRE**: own `TerminalProgressSupport` instead of `TerminalProgressRunner`;
   `processing()` returns void, no FAILED guard, no `setAppVersion` (APP_VERSION
   prints `not-set` in `$ main-stats`); short-form tail `L2 LAYER LOGS ENDS HERE.`
4. **MDC**: untitled? (verify — runner titled; check step count/title consistency)
5. **RMDC**: `l2-bootstrap` untitled; two tail paths; extra `prepareStartup` step ok
   but must fit template.
6. **FE**: three tail variants (fatal/degraded/success, no `<=== ===>` wrapper);
   `Feature-engine startup readiness` printSection inside banner block; null-progress
   fallback path.
7. **infra-plane**: banner name `ADDITIONAL-INFRA-PLANE` vs `INFRA-PLANE`; no L1
   layer (CoreBootstrap direct); Spring Boot start between L2 and terminal.
8. **Stats surfaces**: shared `MainStatusCommand` already unified; QRE APP_VERSION
   fix covers the only content divergence.

## Out of scope (proposed — confirm)

- Legacy apps on old `core.*` API: `binance-data-collector`, `hyperliquid-order-execution`,
  `console-controller` (non-DP3510 scaffold).
- Zero-code scaffolds: `network-controller`, `runtime-feature-engine`,
  `runtime-decision-engine`, `runtime-exchanges-order-messenger`,
  `order-execution-clients-messenger-tlg`.
- Pure libraries/SDKs without starters.

## Steps

| id | repo | title | depends |
| --- | --- | --- | --- |
| BLU-CORE-01 | sdks/core | ENDS-HERE banner on CORE_AUTO_START=false path (+ audit other early returns) | — |
| BLU-SDK-01 | infra-plane-integration-sdk | Title `l1-bootstrap` runner; ENDS-HERE on disabled path | BLU-CORE-01 (installed core) |
| BLU-QRE-01 | quant-research-engine | TerminalProgressRunner + ProcessingResult + FAILED guard + setAppVersion + canonical banners/tail | BLU-SDK-01 |
| BLU-MDC-01 | market-data-collector | Canonical banners/tail/title verification | BLU-SDK-01 |
| BLU-RMDC-01 | runtime-market-data-collector | Title runner, single canonical tail both paths | BLU-SDK-01 |
| BLU-FE-01 | feature-engine | Single canonical tail (fatal/degraded/success), move readiness section after tail, drop/keep null-fallback per template | BLU-SDK-01 |
| BLU-IP-01 | infra-plane | Canonical banner naming + tail; decide L1 question | BLU-SDK-01 |
| BLU-VER-01 | all | Cross-app bootstrap log diff verification (run each app's startup, compare structure) | all above |

## Open questions for user

1. **infra-plane**: keep skipping L1 (it's a Spring Boot app on `CoreBootstrap`), or
   must it adopt `L1AppStarter` too? Recommend: keep L1-skip, unify L2 banner/tail
   format only — adopting L1 is a large architectural change.
2. **FE readiness section**: move `Feature-engine startup readiness` printSection
   to AFTER the L2 tail banner (recommended) or drop it?
3. **RMDC degraded path**: keep WARNING severity line but same banner format?
4. **Legacy apps**: confirm exclusion (binance-data-collector, hyperliquid,
   console-controller).

## Verification

- Per-repo: `mvn -B -ntp -f <module>/pom.xml clean verify`.
- BLU-VER-01: scripted startup of each app (or unit-level capture of starter
  emissions) diffed against the canonical template.
