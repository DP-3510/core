# TERMINAL_OUTPUT_LAYER_STYLES

## Name

`TERMINAL_OUTPUT_LAYER_STYLES`

## Type

**String** — a comma-separated list of `layer=style` pairs (canonical
lowercase form); as a `TerminalConfigurationsModule` knob any malformed
entry fails the module build (all-or-nothing parse).

## Category

Terminal output styling — per-layer-id style overrides for
`LayerOutput`-styled command output.

## Required when

Optional.

## Default

`core=cyan`

## Purpose

The operator-facing style map for layer-aware terminal output. Layer ids
are OPAQUE kebab-case tokens (`[a-z0-9][a-z0-9-]*`) — core ships NO
consumer layer names in the grammar or the default; every id is either
declared by its owner or generically inferred. For each styled print,
`LayerOutput.fetchStyleSgr()` resolves the winning style through this
precedence chain (highest first):

1. `TERMINAL_OUTPUT_STYLING_ENABLED=false` → plain text everywhere (the
   master toggle — see
   [TERMINAL_OUTPUT_STYLING_ENABLED.md](TERMINAL_OUTPUT_STYLING_ENABLED.md));
2. null/blank layer id → `TERMINAL_OUTPUT_UNCLAIMED_STYLE`;
3. a `layer=style` hit in THIS variable → the configured style (operator
   override — highest style precedence, can target ANY id, including
   `core`, `app`, `unknown`, or BOTH sides of a provenance divergence
   such as `gpu` and `gpu-sdk`);
4. a registered `LayerDescriptor.styleHint` for the id
   (`LayerDescriptorRegistry`, keyed additional module `"layer-output"`)
   → the owner-declared default — below the CSV, above every fallback;
   an absent registry/descriptor/hint or an invalid hint falls through
   honestly;
5. layer id `core` → built-in `cyan` (normally redundant with core's
   seeded descriptor; covers absent-registry prints);
6. layer ids `app`/`unknown` → `TERMINAL_OUTPUT_UNCLAIMED_STYLE` (a
   registered descriptor for these ids still wins at step 4 — declared
   beats fallback);
7. every other id → the deterministic auto-palette
   `AUTO_PALETTE[Math.floorMod(layerId.hashCode(), 12)]` where
   `AUTO_PALETTE = {red, green, yellow, blue, magenta, cyan, white,
   red+bold, green+bold, yellow+bold, blue+bold, magenta+bold}`
   (append-only). `String.hashCode()` is spec-stable, so the same layer
   id renders the same style in every run and process; collisions are
   possible (12 slots), rare, harmless, and always fixable by a CSV
   entry — document, don't fear them.

### Style grammar

```text
style     := component ( "+" component )*        // at least one component
component ∈ color ∪ flag
color     ∈ { default, black, red, green, yellow, blue, magenta, cyan, white, gray }
flag      ∈ { bold, dim, italic, underline }
```

- `gray` emits SGR `[90m` (the dim-gray "unclaimed" look); `default`
  emits NO code; flags emit `[1m`/`[2m`/`[3m`/`[4m`.
- At most ONE color per style, no duplicate flags, nothing empty;
  input is case-insensitive and stored canonical lowercase
  (`GREEN+BOLD` → `green+bold`). Emitted SGR concatenates the color code
  first, then flags in canonical order bold, dim, italic, underline,
  and `applyStyle` appends one `ESC[0m` reset. Every emitted byte comes
  from a fixed whitelist SGR table — config text can never reach the
  terminal raw.
- Validation (all-or-nothing): layer tokens must match
  `[a-z0-9][a-z0-9-]*` with NO duplicates; every style must satisfy the
  grammar above. Any violation fails the whole
  `TerminalConfigurationsModule` build (which fails Phase-1 bootstrap).

### Where layer ids come from (manifest-layer → style resolution)

`LayerOutput` resolves a layer id per surface, never from a consumer
hardcode:

- **Command/section/table titles** — `Output.printSection(layerId, …)`,
  `Output.printTable(layerId, …)` and `Output.formatSectionHeader` take
  the id from `LayerOutput.resolveCommand(command)`: a non-blank
  `LxCommandInt.fetchCommandLayer()` declaration wins verbatim, else the
  generic package rule (`io.github.dp3510.core[.*]` → `core`,
  `io.github.dp3510.<seg>[.*]` → `<seg>` kebab-cased, any other package
  → `app`, unresolvable → `unknown`). Passing `layerId = null` opts out
  of title styling entirely (plain output).
- **`$ var` rows** — each row's layer id is DECLARED manifest
  provenance, never a name guess: `DotConfSpecRegistry.specForKey(key)`
  finds the spec claiming the key, `spec.manifestFileForKey(key)` yields
  the claiming manifest path, and `LayerOutput.resolveManifestPathLayer`
  takes its first `/`-segment (`core/…` → `core`, `gpu-sdk/…` →
  `gpu-sdk`, `ui-sdk/…` → `ui-sdk`, `<appName>/…` → `<appName>`). Keys
  with no spec or no manifest claim get `null` → the unclaimed style.
  Masked secret rows keep the manifest-layer style — the VALUE stays
  redacted and the STATE column exposes origin, so styling leaks
  nothing.
- **`$ var-stats` "Config file layers"** — the summary section stays one
  command-layer section; each registered `DotConfSpec` gets its OWN
  `<appName> config file layers` section titled and styled by
  `spec.appName()` (the declared kebab-case id, which by the
  manifest-dir convention IS the app's layer dir).
- **Module listings** (`$ mod-list`, `$ mod-stats`, …) — owner rows are
  styled by the generic package rule applied to the owner class FQN;
  non-class owners fall back to unclaimed.

### Per-provenance id divergence + alignment

Package-inferred ids and manifest-dir ids can legitimately DIFFER for the
same owner — e.g. package inference maps `io.github.dp3510.gpu.*` to `gpu`
while the manifest layer dir is `gpu-sdk/…` → `gpu-sdk`. This divergence
is BY DESIGN (different provenance channels); owners align the ids by
declaration — `fetchCommandLayer()` on the command, or a
`LayerDescriptorRegistry` descriptor (`{layerId, displayName, styleHint}`,
registered via the keyed `"layer-output"` additional module; core seeds
only `{core, "CORE", "cyan"}`) — and operators may simply style BOTH ids
in this CSV.

### Reload / latency

Lazy per-print: `$ var-set` + `$ rb-modules` rebuilds
`TerminalConfigurationsModule`; the next styled print reparses the CSV
through `LayerOutput`'s identity-keyed single-slot cache (a rebuilt
module is a new instance → automatic reparse). No latch, no reloader, no
restart.

### Per-app override path

`TERMINAL_*` is claimed by `core/terminal.conf` in each app's shipped
manifest, so an app overrides the knob in its USER overlay `.conf` layer
at the same relative path (`config-overlay/core/terminal.conf`) — the
shipped `configs/` layer is never touched. `$ var-sync` persists the
edit into the overlay; `$ rb-modules` applies it.

### Extensibility

A future style characteristic is ONE whitelist entry + ONE SGR constant
in `LayerOutput` (plus the mirrored whitelist in
`TerminalConfigurationsModuleBuilder`) — no grammar or call-site
redesign; the auto-palette is append-only for the same reason.

## Overflow policy

**Fail-fast on build.** Blank values, malformed pairs, unknown colors or
flags, duplicate layers, or a second color in one style all fail the
all-or-nothing module build — there is no warn-and-default path. Runtime
parsing in `LayerOutput` is defensive (hand-built module instances skip
malformed CSV entries) so a bad value can never break the print path or
emit raw bytes.

## Example

```bash
export TERMINAL_OUTPUT_LAYER_STYLES="core=cyan,gpu-sdk=green+bold,ui-sdk=magenta,my-app=yellow"
```

## Used by

| Class | Method |
|-------|--------|
| `TerminalConfigurationsModuleBuilder` | `build()` — `normalizeLayerStyles()` canonicalizes the CSV or fails the module build; rejects duplicates/unknown tokens |
| `LayerOutput` | `fetchCachedLayerStyles()` / `parseLayerStyles()` — reparses the canonical CSV per module instance; `resolveStyle()` applies the precedence chain |
| `LayerOutput` | `fetchStyleSgr()` / `applyStyle()` / `isValidStyleSyntax()` — emission + grammar check shared with `LayerDescriptorRegistry` validation |
| `TerminalStatsCommand` | `$ term-stats` prints the effective value in the "Terminal configuration" section |

## Stored in

`TerminalConfigurationsModule.TERMINAL_OUTPUT_LAYER_STYLES` (canonical
lowercase CSV, build-time latch); consumed lazily per styled print by
`LayerOutput`.

**Last verified:** 2.1.0-SNAPSHOT — 2027-01-01
