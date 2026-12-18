# MAIN_MODULE_FAILSAFE_MODE

## Name

`MAIN_MODULE_FAILSAFE_MODE`

## Type

**Boolean** — `true` or `false` (case-insensitive); missing or empty values fall back to the default.

## Category

Main configuration (`MainModuleBuilder`), consumed by `CoreBootstrapModule`.

## Required when

Optional.

## Default

`false` — an absent or empty variable behaves exactly like `false`.

## Purpose

Controls the core bootstrap failsafe. When `true` and the core bootstrap fails —
any `CoreStarterModule` failure, on both the error-result and the exception
paths of `CoreBootstrapModule.start()` — core initializes the `TERMINAL` module
**non-daemon** and starts it regardless of the `startTerminal` builder flag,
logs a `WARNING`, and returns the original failure `ProcessingResult`
unchanged. The non-daemon input loop pins JVM exit exactly like an interactive
session, so the operator keeps a fully workable terminal while the core
lifecycle stays in `FAILED`. With `false` (the default) a bootstrap failure
behaves exactly as before: no terminal is started and the failure result is
returned.

Scope and limitations:

- The failsafe applies **only to core bootstrap failure**; a successful
  bootstrap is unchanged.
- The flag is read from the environment **at failure time**, so it still
  applies when `MainModule` itself failed to build; any parse problem falls
  back to the default (off).
- A terminal failure during failsafe activation is logged and swallowed — it
  never masks the original bootstrap failure.
- A consumer that calls `System.exit()` on the failure result still kills the
  process — failsafe keeps the JVM alive only when the caller returns normally.

## Example

```bash
export MAIN_MODULE_FAILSAFE_MODE=true
```

## Used by

| Class | Method |
|-------|--------|
| `MainModuleBuilder` | `tryToBuild()` — reads through `LxEnvironmentInt.parseBoolean()`; stored on the built `MainModule` |
| `CoreBootstrapModule` | `tryFailsafeTerminalKeepAlive()` — re-reads the flag from the environment on every bootstrap failure (both the result-failure and exception paths) |

## Stored in

`MainModule.FAILSAFE_MODE` — and re-read directly from the environment by `CoreBootstrapModule` at failure time.

## Related variables

- [MAIN_MODULE_IS_CUSTOM.md](MAIN_MODULE_IS_CUSTOM.md) — module-level switch; `false` builds `MainModule` with pure defaults (failsafe field `false`), though the bootstrap-time re-read still honors a set `MAIN_MODULE_FAILSAFE_MODE`
- [MAIN_MODULE_CORE_AUTO_START.md](MAIN_MODULE_CORE_AUTO_START.md) — full-bootstrap gate
- [README.md](README.md) — main module variable index
- [../README.md](../README.md) — consolidated configuration reference

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-18
