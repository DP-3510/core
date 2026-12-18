# Debugging module variables (`DEBUGGING_MODULE_*`)

One file per environment variable consumed by `DebuggingModuleBuilder` — controls which `ProcessingResult` log statuses print to the console and the log-timestamp hour toggle. All variables are optional.

The canonical index with types, defaults, and validation gates is the
[consolidated configuration reference](../../README.md); the
per-variable directory index is [../README.md](../README.md). Canonical rule for `LogStatus` semantics: [../../../conventions/result-statuses.md](../../../conventions/result-statuses.md).

Controls which `ProcessingResult` log statuses are printed and the time toggle for log stamps.

| Variable | Default | File |
|----------|---------|------|
| `DEBUGGING_MODULE_IS_CUSTOM` | `true` | [DEBUGGING_MODULE_IS_CUSTOM.md](DEBUGGING_MODULE_IS_CUSTOM.md) |
| `DEBUGGING_MODULE_TOGGLE_TIME_HOURS` | `0` | [DEBUGGING_MODULE_TOGGLE_TIME_HOURS.md](DEBUGGING_MODULE_TOGGLE_TIME_HOURS.md) |
| `DEBUGGING_MODULE_CORE_OUT_PUT` | `true` | [DEBUGGING_MODULE_CORE_OUT_PUT.md](DEBUGGING_MODULE_CORE_OUT_PUT.md) |
| `DEBUGGING_MODULE_CORE_EVENT_OUT_PUT` | `true` | [DEBUGGING_MODULE_CORE_EVENT_OUT_PUT.md](DEBUGGING_MODULE_CORE_EVENT_OUT_PUT.md) |
| `DEBUGGING_MODULE_INFO_OUT_PUT` | `false` | [DEBUGGING_MODULE_INFO_OUT_PUT.md](DEBUGGING_MODULE_INFO_OUT_PUT.md) |
| `DEBUGGING_MODULE_MESSAGE_OUT_PUT` | `true` | [DEBUGGING_MODULE_MESSAGE_OUT_PUT.md](DEBUGGING_MODULE_MESSAGE_OUT_PUT.md) |
| `DEBUGGING_MODULE_SECURITY_OUT_PUT` | `true` | [DEBUGGING_MODULE_SECURITY_OUT_PUT.md](DEBUGGING_MODULE_SECURITY_OUT_PUT.md) |
| `DEBUGGING_MODULE_WARNING_OUT_PUT` | `true` | [DEBUGGING_MODULE_WARNING_OUT_PUT.md](DEBUGGING_MODULE_WARNING_OUT_PUT.md) |
| `DEBUGGING_MODULE_ERROR_OUT_PUT` | `true` | [DEBUGGING_MODULE_ERROR_OUT_PUT.md](DEBUGGING_MODULE_ERROR_OUT_PUT.md) |
| `DEBUGGING_MODULE_EXCEPTION_OUT_PUT` | `true` | [DEBUGGING_MODULE_EXCEPTION_OUT_PUT.md](DEBUGGING_MODULE_EXCEPTION_OUT_PUT.md) |

**Loaded in:** Phase 1 (always)

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-17
