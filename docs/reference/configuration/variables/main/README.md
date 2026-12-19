# Main module variables (`MAIN_MODULE_*`)

One file per environment variable under the `MAIN_MODULE_` prefix — application identity, the `CORE_AUTO_START`/`IS_APP_ACTIVE` boot flags, and the survivable-mode switches (`MAIN_MODULE_FAILSAFE_MODE`, `MAIN_MODULE_NEVER_TERMINATE_MODE`). All variables are optional; missing values fall back to the documented defaults.

The canonical index with types, defaults, and validation gates is the
[consolidated configuration reference](../../README.md); the
per-variable directory index is [../README.md](../README.md). Feature surface: [../../../../guides/getting-started.md](../../../../guides/getting-started.md); server port is consumed by the network/SSL configuration — see [../network/README.md](../network/README.md).

Controls application identity and whether the full bootstrap runs.

| Variable | Default | File |
|----------|---------|------|
| `MAIN_MODULE_IS_CUSTOM` | `true` | [MAIN_MODULE_IS_CUSTOM.md](MAIN_MODULE_IS_CUSTOM.md) |
| `MAIN_MODULE_CORE_AUTO_START` | `false` | [MAIN_MODULE_CORE_AUTO_START.md](MAIN_MODULE_CORE_AUTO_START.md) |
| `MAIN_MODULE_IS_APP_ACTIVE` | `false` | [MAIN_MODULE_IS_APP_ACTIVE.md](MAIN_MODULE_IS_APP_ACTIVE.md) |
| `MAIN_MODULE_APP_NAME` | `not-set` | [MAIN_MODULE_APP_NAME.md](MAIN_MODULE_APP_NAME.md) |
| `MAIN_MODULE_FAILSAFE_MODE` | `false` | [MAIN_MODULE_FAILSAFE_MODE.md](MAIN_MODULE_FAILSAFE_MODE.md) — on core bootstrap failure keeps a non-daemon terminal alive and suppresses failure-status shutdowns while the bootstrap window is open |
| `MAIN_MODULE_NEVER_TERMINATE_MODE` | `false` | [MAIN_MODULE_NEVER_TERMINATE_MODE.md](MAIN_MODULE_NEVER_TERMINATE_MODE.md) — suppresses every `status != 0` shutdown for the app lifetime; read at shutdown-call time by `ShutdownControllerModule` |
| `MAIN_MODULE_APP_PORT` | `8080` | [MAIN_MODULE_APP_PORT.md](MAIN_MODULE_APP_PORT.md) — server port; grouped here by variable prefix but loaded in Phase 2 and consumed by the network/SSL configuration (the master index lists it under "Network configuration") |

The `MAIN_MODULE_*` group also hosts `MAIN_MODULE_APP_PORT` (prefix-grouped) and the
cross-module `CORE_DEFAULT_PRESET_FALLBACK` lives in the sibling
[module-build group](../modules/README.md).

**Loaded in:** Phase 1 (always)

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-19
