# TERMINAL_OUTPUT_UNCLAIMED_STYLE

## Name

`TERMINAL_OUTPUT_UNCLAIMED_STYLE`

## Type

**String** — a single style value (canonical lowercase form); as a
`TerminalConfigurationsModule` knob any malformed value fails the module
build (all-or-nothing parse).

## Category

Terminal output styling — style for unclaimed/special layer ids.

## Required when

Optional.

## Default

`gray` (SGR `[90m` — the mandated dim gray)

## Purpose

The fallback style `LayerOutput` applies to output whose layer id is
UNCLAIMED: a null/blank id, the generic buckets `app` (foreign/L2
namespace) and `unknown` (unresolvable), and — for `$ var` specifically —
every key no `DotConfSpec` manifest claims. Named, configured layers never
see this style unless the operator points a
`TERMINAL_OUTPUT_LAYER_STYLES` entry or a `LayerDescriptor.styleHint` at
`app`/`unknown` (declared/operator beats fallback — see the precedence
chain in
[TERMINAL_OUTPUT_LAYER_STYLES.md](TERMINAL_OUTPUT_LAYER_STYLES.md)).

The value uses the same style grammar as every style in
`TERMINAL_OUTPUT_LAYER_STYLES`: `component ("+" component)*` over the
whitelisted colors `{default, black, red, green, yellow, blue, magenta,
cyan, white, gray}` and flags `{bold, dim, italic, underline}` — at most
one color, no duplicate flags, case-insensitive input stored canonical
lowercase. `gray` renders the dim-gray `[90m` look; `default` emits no
code (plain text for unclaimed rows); combinations like `white+dim` or
`yellow+bold` are legal.

This is the **fifteenth `TerminalConfigurationsModule` knob**:
`TerminalConfigurationsModuleBuilder` parses it once at module build and
the value latches on the module POJO — an `$ var-set` plus `$ rb-modules`
rebuilds the module and the next styled print resolves the new value
through `LayerOutput`'s identity-keyed cache (no restart, no reloader).
Like its siblings it can be overridden per app in the user overlay
`.conf` at `config-overlay/core/terminal.conf` (`TERMINAL_*` is claimed
by `core/terminal.conf` in each app's shipped manifest).

## Overflow policy

**Fail-fast on build.** Any value violating the single-style grammar —
unknown component, two colors, duplicate flag, empty component — fails
the all-or-nothing module build. `TERMINAL_OUTPUT_STYLING_ENABLED=false`
still wins globally: with styling disabled this knob has no effect.

## Example

```bash
export TERMINAL_OUTPUT_UNCLAIMED_STYLE="white+dim"
```

## Used by

| Class | Method |
|-------|--------|
| `TerminalConfigurationsModuleBuilder` | `build()` — `normalizeStyle()` canonicalizes the value or fails the module build |
| `LayerOutput` | `resolveStyle()` — returns this style for null/blank/`app`/`unknown` layer ids (precedence steps 2 and 6); `fetchStyleSgr()`/`applyStyle()` emit it |
| `TerminalStatsCommand` | `$ term-stats` prints the effective value in the "Terminal configuration" section |

## Stored in

`TerminalConfigurationsModule.TERMINAL_OUTPUT_UNCLAIMED_STYLE`
(build-time latch); consumed lazily per styled print by `LayerOutput`.

**Last verified:** 2.1.0-SNAPSHOT — 2027-01-01
