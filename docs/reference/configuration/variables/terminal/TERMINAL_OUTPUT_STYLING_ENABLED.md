# TERMINAL_OUTPUT_STYLING_ENABLED

## Name

`TERMINAL_OUTPUT_STYLING_ENABLED`

## Type

**Boolean** — `true` or `false` (case-insensitive); as a
`TerminalConfigurationsModule` knob an invalid non-empty value fails the
module build (all-or-nothing parse).

## Category

Terminal output styling — master toggle for layer-colored command output.

## Required when

Optional.

## Default

`true`

## Purpose

Master switch for the layer-aware terminal-output styling implemented by
`LayerOutput` (plan `layer-colored-output`): every styled surface resolves
this flag first, and `false` makes `LayerOutput.fetchStyleSgr()` /
`applyStyle()` return plain text everywhere — `Output.printSection`,
`Output.printTable` and `Output.formatSectionHeader` titles lose their
layer color, and per-row cell styling (e.g. `$ var` rows, module-listing
owner rows) renders unstyled. It removes ALL layer styling in one switch;
it does NOT touch `OutputStatus` status colors (ACTIVE/INACTIVE/etc.), which
are a separate semantic.

The ONE deliberate pre-feature delta: `$ var` previously hardcoded
green coloring for app-manifest rows (`isApplicationVariable` /
`colorRowGreen`); that scheme was retired by design when per-row
manifest-layer styling landed. With `TERMINAL_OUTPUT_STYLING_ENABLED=false`
`$ var` shows NO row colors — neither the old app-green nor the new
layer styles. When enabled, `$ var` rows are styled by the `.conf` manifest
layer owning each key (see
[TERMINAL_OUTPUT_LAYER_STYLES.md](TERMINAL_OUTPUT_LAYER_STYLES.md)).

This is the **thirteenth `TerminalConfigurationsModule` knob**:
`TerminalConfigurationsModuleBuilder` parses it once at module build and
the value latches on the module POJO like every sibling `TERMINAL_*` knob.
`LayerOutput` resolves the latched module lazily per print through a
single-slot cache keyed on module instance identity — an `$ var-set` plus
`$ rb-modules` rebuilds the module, and the NEXT printed output picks up
the new value automatically (no reloader, no restart). An absent module
resolves to a stable defaults instance, so styling stays enabled exactly
like every other default.

## Overflow policy

**Fail-fast on build, plain-text on false.** A non-boolean non-empty value
fails the all-or-nothing module build. `false` is never an error — it is
the documented escape hatch that reproduces pre-feature plain output.

## Example

```bash
export TERMINAL_OUTPUT_STYLING_ENABLED=false   # plain terminal output everywhere
```

## Used by

| Class | Method |
|-------|--------|
| `TerminalConfigurationsModuleBuilder` | `build()` — parses through `LxVariablesInt.parseBoolean()`; rejects non-boolean values (fails the module build, all-or-nothing) |
| `LayerOutput` | `fetchStyleSgr()` / `applyStyle()` — returns `""`/unstyled text when disabled; `isStylingEnabled()` exposes the raw flag |
| `Output` | `printSection(layerId, …)` / `printTable(layerId, …)` / `formatSectionHeader(layerId, …)` — layer overloads funnel through `LayerOutput` |
| `TerminalStatsCommand` | `$ term-stats` prints the effective value in the "Terminal configuration" section |

## Stored in

`TerminalConfigurationsModule.TERMINAL_OUTPUT_STYLING_ENABLED`
(build-time latch); consumed lazily per styled print by `LayerOutput`.

**Last verified:** 2.1.0-SNAPSHOT — 2027-01-01
