# Core Documentation

Documentation for the **`io.github.dp-3510:core`** library. This index covers the
purpose-based top-level tree approved under decision **D24** (external-audit,
2026-12-16): evergreen, version-agnostic pages live in the directories below;
version-frozen snapshots live under `docs/<version>/`.

The migration from `docs/2.0.0/` into this tree is complete: every area below is
populated, and the frozen snapshot remains only as the point-in-time archive of
the 2.0.0 line. The page-by-page migration record is
[MIGRATION_MAP.md](MIGRATION_MAP.md).

## Information architecture

| Directory | Audience | Content | Status |
|-----------|----------|---------|--------|
| [architecture/](architecture/) | Contributors, integrators | System design: package layout, boot phases, module system, state machines, diagrams | populated — [architecture/README.md](architecture/README.md) + [module-orientation.md](architecture/module-orientation.md) (doc-04b; copied from `docs/2.0.0/` per MIGRATION_MAP, mermaid suite embedded) |
| [core/](core/) | Contributors, operators | Core framework features: execution engine, perf-module, memory/GC, network egress, secrets, logging, terminal | populated — [core/README.md](core/README.md) gap-fill pages (doc-03a/b/d) + feature deep-dives `execution/`, `performance/`, `network/`, `logging/`, `terminal/` migrated from `docs/2.0.0/` (doc-08b) |
| [api/](api/) | Consumers (Java) | Public API reference: `Lx*Int` contracts, per-component pages, per-interface pages with usage examples | populated — [api/README.md](api/README.md) + 12 grouped contract pages under `api/interfaces/` + `api/spi/` (doc-03b; Javadoc retrofit per D29 landed in doc-03c) |
| [guides/](guides/) | Consumers | Task-oriented guides: getting started, quickstarts, integration, examples, migration | populated — [guides/README.md](guides/README.md) + `getting-started.md`, `migration.md`, `migration-2.1.0.md` (the `2.0.x`→`2.1.0` var-API rename), usage quickstarts, `integration/` (doc-08a; migrated from `docs/2.0.0/`) |
| [operations/](operations/) | Operators | Runtime operations: terminal commands, diagnostics, known issues, platform support | populated — [operations/README.md](operations/README.md) + `terminal.md`, `known-issues.md`, `platform-support.md` (doc-08a; migrated from `docs/2.0.0/`) |
| [testing/](testing/) | Contributors | How core is tested: suite layout, running tests, test conventions | populated — [testing/README.md](testing/README.md) + [testing/guarantees-registry.md](testing/guarantees-registry.md) (mat-12a; guarantees registry per D28) |
| [reference/](reference/) | All | Configuration reference (every variable with real defaults), conventions | populated — [reference/configuration/README.md](reference/configuration/README.md) consolidated config reference (all 206 variables) + per-variable pages under [reference/configuration/variables/](reference/configuration/variables/) (doc-08c) + [reference/conventions/](reference/conventions/) coding conventions (doc-08c); the `$` command reference lives in [api/interfaces/commands.md](api/interfaces/commands.md) |
| [development/](development/) | Contributors | Onboarding: clone → build → test → first contribution; repo internals | populated — [development/README.md](development/README.md) + [onboarding.md](development/onboarding.md) + [versioning.md](development/versioning.md) + [maintenance.md](development/maintenance.md) (doc-06/doc-07a) |
| [templates/](templates/) | Doc authors | Page templates every subsystem page follows | populated — [templates/subsystem-page.md](templates/subsystem-page.md) |
| [2.0.0/](2.0.0/) | All | Frozen snapshot of the 2.0.0 documentation line | frozen — point-in-time archive; superseded by the evergreen tree above for all topics |

## Reading order

1. **New to core:** [guides/getting-started.md](guides/getting-started.md) →
   [guides/](guides/) usage quickstarts → [core/execution/](core/execution/) deep-dive.
2. **Integrating core into an application:** [guides/integration/](guides/integration/)
   → [architecture/](architecture/) for the boot/module model.
3. **Operating a running core:** [operations/terminal.md](operations/terminal.md) →
   [operations/known-issues.md](operations/known-issues.md).
4. **Configuring:** [reference/configuration/README.md](reference/configuration/README.md)
   consolidated reference (all 206 variables) → per-variable pages under
   [reference/configuration/variables/](reference/configuration/variables/)
   (doc-08c) → [reference/conventions/](reference/conventions/) for coding rules.
5. **Contributing to core:** [development/](development/) →
   [CONTRIBUTING.md](../CONTRIBUTING.md) → [STYLE_GUIDE.md](../STYLE_GUIDE.md).

## Rules for this tree

- Every page follows [DOCUMENTATION_STANDARDS.md](DOCUMENTATION_STANDARDS.md) and,
  for subsystem pages, [templates/subsystem-page.md](templates/subsystem-page.md).
- Every factual claim is verified against source — no invented behavior, defaults,
  or commands. Config defaults cite `modules/*Module.java` + `builders/variables/*`.
- Pages carry a **Last verified** marker (version + date); stale pages are listed
  in the maintenance process owned by doc-07.
- Diagrams are Mermaid and must be verified against real wiring before landing.

---

**Last verified:** 2.1.0-SNAPSHOT — 2027-01-01
