# API inventory — core/src/main/java

- Researcher: 88031101 (read-only; artifact persisted by orchestrator)
- Date: 2026-12-17

## 1. Totals

- **367 `.java` files**, **360 public top-level type declarations** — census confirmed.
- 5 `package-info.java` files.
- **~2,900 `public <member>` lines** total; estimated public member surface ≈ **2,550–2,600 members** across 360 types (~7/type average).

## 2. Per-package census (types / notes)

| Package | Public types | Notes |
|---|---|---|
| `interfaces.*` (13 subpkgs) | **100** | ~92 `Lx*Int` contracts + ~8 enums; execution 20, configuration 10, lifecycle 10, logging 10, security 10, performance 9, registry 7, terminal 7, commands 4, environment 4, modules 4, progress 4, network 1 |
| `execution` + `execution.models` + `execution.spi` | **64** | 25 modules/contexts + 28 models + 11 SPI contracts |
| `modules` + `modules.perf` + `modules.perf.models` | **45** | 10 config POJOs + 18 perf modules + 17 perf models |
| `tools` + `tools.debugging`(+audit) + `tools.network` + `tools.performance` + `tools.progress` + `tools.adapters` + `tools.security` | **57** | ProcessingResult/Parse/Output/EnvironmentModule + 23 debugging + 6 audit + 5 network + 3 perf + 15 progress + 2 |
| `terminal` subtree | **41** | TerminalModule, CommandController, 28 `available_commands`, 12 `tools` helpers — shallow (~1 `processing()` each) |
| `core` | **10** | `ModuleManager` alone = **97 public members** |
| `security` | **12** | token modules + policy modules + events (90 public lines) |
| `registry` | **7** | registry modules + mutation batch + events (90 public lines) |
| `builders` subtree | **14** | controller + 3 client builders + 10 env module builders |
| misc (`lifecycle`, `setters`, `secrets`, `processing`, `loaders*`) | ~14 | small |
| **TOTAL** | **360** | |

## 3. Largest API surfaces

`ModuleManager` **97** · `PerfMetricsFacade` 34 · `ProcessingResult` 29 · `ExecutionManagerModule` 26 · `EnvironmentModule` 22 · `TerminalModule` 19 · `Output` 18 · `RegistryManagerModule` 16 · `TerminalProgressModule` 15 · `Parse` 14.

## 4. Contracts vs implementations

- **Contract layer:** `interfaces.*` = 100 types + `execution.spi` 11 + `modules.perf/MemoryAllocationProbeInt` = **~104 interface types (~29%)** — contract-level docs (semantics, invariants, error conventions).
- **~256 implementation types** — modules, models/enums, terminal commands, builders.

## 5. Existing Javadoc coverage (uneven)

`/**`-block counts: `interfaces` **536** (fully documented, `@since 2.0.0-beta` tags), `execution` 107, `tools` 39, `modules` 39, registry+security+builders+loaders+lifecycle ~169 combined, `terminal` **2**, `core` package **2**. Interface contracts done in-source; implementation modules/terminal/core largely undocumented.

## 6. Machine-readable API listings

- `core/pom.xml:280-330`: japicmp-baseline + japicmp-maven-plugin → `target/japicmp` (no build on disk).
- `maven-javadoc-plugin` at `core/pom.xml:406`.
- No revapi config, no api-dump files.

## 7. Recommended doc partitioning

1. `core` package (ModuleManager 97 members — own section)
2. `interfaces.*` contract reference — 100 types, mostly extraction from existing Javadoc
3. `execution` + spi + models — 64 types, split SPI contracts vs runtime modules
4. `modules.perf` (+models) — 35 types
5. `tools.debugging`(+audit) + ProcessingResult/LogEvent — 29 types (ProcessingResult convention first)
6. `tools.progress` + interfaces.progress — 19 types
7. `security` + `registry` + interfaces.{security,registry} — ~29 types (one narrative)
8. `terminal` subtree — 41 types, shallow; one built-in-commands section, terse entries
9. `builders.*`, `loaders.*`, `setters`, `lifecycle`, `processing`, `secrets` — ~27 types, combined wiring section
10. Remaining `tools.*`, `modules` root — misc

Highest-leverage targets: `ModuleManager`, `ProcessingResult`, `TerminalProgress*`, `Lx*Int` contracts.
