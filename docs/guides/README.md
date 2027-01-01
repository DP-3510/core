# Core usage guides

Task-oriented guides for consuming `io.github.dp-3510:core` `2.0.2` in real
applications — from first bootstrap to execution workloads, terminal operation, logging, and
performance tuning.

| Guide | Purpose |
|-------|---------|
| [Getting started from zero](getting-started.md) | Create and boot a new core-based application |
| [Configuration](configuration.md) | Variables, rebuilds, secrets, and safe defaults |
| [Execution quickstart](execution-quickstart.md) | Register and run a workload on the execution engine |
| [Logging and diagnostics](logging-and-diagnostics.md) | `ProcessingResult`, file logging, root causes, output control |
| [Output and modules](output-and-modules.md) | Strict output blocks, colored statuses, and module registration |
| [Layer-colored output](layer-colored-output.md) | Layer-id resolution, descriptor registration, `Output` layer overloads, and style precedence |
| [Progress and messages](progress-and-messages.md) | Progress bars vs `MESSAGE` logs — when to use which |
| [Performance tuning](performance-tuning.md) | `PERF_*` var surface, per-workload profiles, `$ gc` / `$ prf-stats` |
| [Migration](migration.md) | `1.5.x` → `2.0.0` breaking-change reference (and the pre-`1.5.x` legacy appendix) |
| [Migration 2.1.0](migration-2.1.0.md) | `2.0.x` → `2.1.0` breaking-change reference — the env→var API/command rename and precedence flip |

## Integration

Layered-integration guides live under [integration/](integration/): the L0/L1/L2 layer model,
core interface contracts with upper-layer examples, shared module registration, the Java 27
Docker application template, and the jlink runtime image for JDK-free deployments.

## Examples

Runnable-shaped consumer examples live under [examples/](examples/):
[consumer bootstrap integration](examples/consumer-bootstrap.md) shows how an L2 application
embeds core — `CoreBootstrapModule`, `LxAppStarterInt` layering, module/builder/factory
registration, and terminal commands.

## Related areas

- Terminal usage (commands, interruption, programmatic invocation) is an operator concern — see
  [operations/terminal.md](../operations/terminal.md).
- Class-level behavior: the public contract pages under [api/](../api/) and the core feature
  pages under [core/](../core/). The per-component reference pages are still being migrated
  from `docs/2.0.0/components/` (see [MIGRATION_MAP.md](../MIGRATION_MAP.md)).
- Every variable with its verified default:
  [reference/configuration/README.md](../reference/configuration/README.md).

Read [Getting started](getting-started.md) first, then pick the guide that matches your task.

**Last verified:** 2.1.0-SNAPSHOT — 2027-01-01
