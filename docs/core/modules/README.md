# Modules — registry, config POJOs, builders

Per-class reference pages for the module-registry surface of core, migrated
from `docs/2.0.0/components/` (copy semantics — the frozen originals are
untouched). For the cross-cutting view — typed/keyed registries, the four
fixed-root keys, seed modules, and builder/factory registries — see the
gap-fill page [module-registry.md](../module-registry.md); for the twelve
configuration POJOs' field-level contract see
[environment-and-module-builders.md](../environment-and-module-builders.md).

| Page | Covers |
|------|--------|
| [ModuleManager.md](ModuleManager.md) | `io.github.dp3510.core.core.ModuleManager` — process-wide runtime registry: core modules, string-keyed and type-keyed storage, fixed roots |
| [Modules.md](Modules.md) | `io.github.dp3510.core.modules` — the twelve immutable configuration POJOs (`public final` fields, `ARE_SET` flag, default vs full constructors) |
| [ModuleBuilderControllerModule.md](ModuleBuilderControllerModule.md) | `io.github.dp3510.core.builders.ModuleBuilderControllerModule` — orchestrates the env builders, stores each POJO in `ModuleManager` on success |

The per-variable contract for every builder knob lives under
[reference/configuration/variables/README.md](../../reference/configuration/variables/README.md);
the consolidated index is [reference/configuration/README.md](../../reference/configuration/README.md).

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
