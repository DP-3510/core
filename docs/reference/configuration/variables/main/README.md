# Main module variables (`MAIN_MODULE_*`)

One file per environment variable consumed by `MainModuleBuilder` — application identity and the `CORE_AUTO_START`/`IS_APP_ACTIVE` boot flags. All variables are optional; missing values fall back to the documented defaults.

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
| `MAIN_MODULE_FAILSAFE_MODE` | `false` | [MAIN_MODULE_FAILSAFE_MODE.md](MAIN_MODULE_FAILSAFE_MODE.md) — on core bootstrap failure keeps a non-daemon terminal alive for operator access |
| `MAIN_MODULE_APP_PORT` | `8080` | [MAIN_MODULE_APP_PORT.md](MAIN_MODULE_APP_PORT.md) — server port; grouped here by variable prefix but loaded in Phase 2 and consumed by the network/SSL configuration (the master index lists it under "Network configuration") |

**Loaded in:** Phase 1 (always)

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-18
