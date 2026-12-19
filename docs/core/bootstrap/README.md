# Bootstrap and lifecycle — per-class reference

Per-class pages for the boot/lifecycle surface of core, migrated from
`docs/2.0.0/components/` (copy semantics — the frozen originals are untouched).
For the cross-cutting view — the `CoreStarterModule` step sequence, the six
lifecycle states, and the once-only shutdown — see the gap-fill page
[bootstrap-and-lifecycle.md](../bootstrap-and-lifecycle.md) and the mermaid
diagrams in [architecture/README.md](../../architecture/README.md).

| Page | Covers |
|------|--------|
| [CoreBootstrapModule.md](CoreBootstrapModule.md) | `io.github.dp3510.core.core.CoreBootstrapModule` — preferred upper-layer bootstrap facade (fluent builder) |
| [CoreStarterModule.md](CoreStarterModule.md) | `io.github.dp3510.core.core.CoreStarterModule` — low-level bootstrap entry point, constructors and `processingWithResult` |
| [CoreRuntimeStatus.md](CoreRuntimeStatus.md) | `io.github.dp3510.core.core.CoreRuntimeStatus` — immutable live operational snapshot (`CoreRuntimeStatus.capture()`) |
| [CoreLifecycleStatus.md](CoreLifecycleStatus.md) | `io.github.dp3510.core.lifecycle.CoreLifecycleStatus` — immutable bootstrap-state snapshot (`CoreLifecycleState`) |
| [LifecycleControllerModule.md](LifecycleControllerModule.md) | `io.github.dp3510.core.execution.LifecycleControllerModule` — per-run lifecycle state machine (`LifecycleControllerInt` SPI) |
| [ShutdownControllerModule.md](ShutdownControllerModule.md) | `io.github.dp3510.core.lifecycle.ShutdownControllerModule` — replaceable, re-entry-safe process-shutdown boundary with survivable-mode suppression |
| [TerminalKeepAliveModule.md](TerminalKeepAliveModule.md) | `io.github.dp3510.core.lifecycle.TerminalKeepAliveModule` — single-flight non-daemon terminal keep-alive shared by failsafe, never-terminate bootstrap, and shutdown suppression |
| [JvmLivenessSentinelModule.md](JvmLivenessSentinelModule.md) | `io.github.dp3510.core.lifecycle.JvmLivenessSentinelModule` — single-flight non-daemon JVM liveness pin engaged at bootstrap by the survivable-mode flags |
| [EnvironmentModule.md](EnvironmentModule.md) | `io.github.dp3510.core.tools.EnvironmentModule` — immutable injectable configuration source and typed environment parser |
| [DataLoadControllerModule.md](DataLoadControllerModule.md) | `io.github.dp3510.core.loaders.DataLoadControllerModule` — orchestrates env (Phase 1.5) and secret (Phase 2) data loading during bootstrap |

`EnvironmentModule` and the builder orchestration are also covered by
[environment-and-module-builders.md](../environment-and-module-builders.md);
secret loading by [secrets-management.md](../secrets-management.md).

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-19
