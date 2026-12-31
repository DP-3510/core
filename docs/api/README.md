# API Reference

Public contract surface of `io.github.dp-3510:core`. This tree documents the
interfaces consumers implement or call, grouped by source package. Each page
describes the actual contract (verified against the interface source and its
built-in implementation) and shows real usage patterns taken from core's own
`src/main` wiring and test suite — nothing here is invented.

> **Javadoc note:** per-interface Javadoc on the source files is a separate
> doc-03 sub-step (D29); these pages are the narrative + example layer and do
> not duplicate Javadoc.

## Contract pages

| Page | Package | Types covered | Audience |
|------|---------|---------------|----------|
| [interfaces/lifecycle.md](interfaces/lifecycle.md) | `interfaces/lifecycle` | 10 | Layer starters (L0–L2), module authors |
| [interfaces/modules.md](interfaces/modules.md) | `interfaces/modules` | 4 | Module authors, framework integrators |
| [interfaces/variables.md](interfaces/variables.md) | `interfaces/variables` | 5 | Consumers of variables, secrets and the var bootstrap |
| [interfaces/commands.md](interfaces/commands.md) | `interfaces/commands` | 3 | Terminal command authors |
| [interfaces/terminal.md](interfaces/terminal.md) | `interfaces/terminal` | 8 | Command authors, renderer implementers |
| [interfaces/progress.md](interfaces/progress.md) | `interfaces/progress` | 4 | Long-running work reporters |
| [interfaces/logging.md](interfaces/logging.md) | `interfaces/logging` | 17 | Logging/audit integrators |
| [interfaces/network.md](interfaces/network.md) | `interfaces/network` | 1 | HTTP callers |
| [interfaces/configuration.md](interfaces/configuration.md) | `interfaces/configuration` | 10 | Execution-engine consumers |
| [interfaces/execution.md](interfaces/execution.md) | `interfaces/execution` | 23 | Execution-engine consumers |
| [interfaces/performance.md](interfaces/performance.md) | `interfaces/performance` | 9 | Perf-module consumers |
| [interfaces/registry.md](interfaces/registry.md) | `interfaces/registry` | 8 | Universal registry (ur wave) — see [core/universal-registry.md](../core/universal-registry.md) |
| [interfaces/security.md](interfaces/security.md) | `interfaces/security` | 11 | Module security contract + token infrastructure (core-2.0 stage 1) — see [core/module-security.md](../core/module-security.md) |
| [interfaces/runtime.md](interfaces/runtime.md) | `interfaces/runtime` | 1 | Degraded-mode state machine (`LxDegradedModeInt` + `RuntimeDegradedState`) — lifecycle-hardening c-01; admission policy lives under [interfaces/execution.md](interfaces/execution.md#admission-control-c-03) |
| [spi/execution-spi.md](spi/execution-spi.md) | `execution/spi` | 12 | Contributors — engine-internal, NOT consumer contracts |

Totals: **129 types** across 13 contract pages — 117 files in `interfaces/`
(101 `Lx*Int` contracts + `Processing` + supporting types and enums:
`AdmissionContext`/`AdmissionDecision`, `TeardownOwnership`,
`LogEnqueueOutcome`/`LogOverflowAction`/`LogOverflowPolicyResolverInt`/
`LogQueueEntryInt`/`LogSaturationSnapshot`, and the registry/security/lifecycle
enums) plus 12 `execution/spi/` interfaces. The ur wave added 7 contracts after
the mat-02 baseline (3 registry + 4 log-pipeline); the core-2.0 stage-1
security wave added the `interfaces/security` package plus the
`RootProtectionMode` registry enum; lifecycle-hardening added the
`interfaces/runtime` package (`LxDegradedModeInt`), the c-03 admission
contracts (`LxAdmissionPolicyInt`, `AdmissionContext`, `AdmissionDecision`),
the c-04 log overflow/saturation contracts, `LxSecretInputInt`, and
`LxSecretHandleInt`.

## Utility components

Concrete public utility classes consumers call directly (migrated from
`docs/2.0.0/components/` — the framework-internal module pages live under
[core/README.md](../core/README.md)):

| Page | Covers |
|------|--------|
| [components/README.md](components/README.md) | Index of the utility-component pages |
| [components/ProcessingResult.md](components/ProcessingResult.md) | `ProcessingResult<T>` result wrapper and factories |
| [components/Parse.md](components/Parse.md) | `Parse` var-string parsers |
| [components/Output.md](components/Output.md) | `Output` terminal formatter/printer |
| [components/Sensitive.md](components/Sensitive.md) | `@Sensitive` redaction annotation |

## How to read these pages

- **Contract** blocks list the interface's real method signatures — copy them
  from source, do not guess.
- **Built-in implementation** names the core module that implements the
  contract; most contracts have exactly one.
- **Usage** examples are adapted from real call sites (`src/main` wiring and
  `src/test` fixtures). They are compile-shaped against the real signatures but
  may elide unrelated boilerplate.
- Contracts marked *consumer-implemented* are roles you implement; contracts
  marked *engine-facing* are implemented by core and consumed by you.

## Related

- [README.md](../README.md) — documentation index and information architecture
- [guides/integration/interfaces.md](../guides/integration/interfaces.md) —
  the earlier shape-contract catalog (L0–L2 layering examples); still the
  canonical page for the layered-starter pattern
- [DOCUMENTATION_STANDARDS.md](../DOCUMENTATION_STANDARDS.md) — doc rules

---

**Last verified:** 2.0.0 — 2026-12-30
