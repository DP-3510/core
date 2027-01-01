# Layer-colored terminal output

## What it is

Core resolves a kebab-case **layer id** for every styled terminal surface
(section/table titles, `$ var` rows, module-listing owner rows, `$ help`
layer tables, the approval-prompt title) and maps that id to an SGR style.
The design is deliberately **layer-agnostic**: core ships zero consumer
layer names — every id is either DECLARED by its owner or GENERICALLY
INFERRED from the package namespace, and anything else falls back to a
deterministic auto-palette. Upper layers (L1 SDKs, L2 apps) get colored,
per-layer output for free and can align or override it.

The whole feature is gated by `TERMINAL_OUTPUT_STYLING_ENABLED`
(default `true`); `false` renders every styled surface plain while
`OutputStatus` status colors (ACTIVE/INACTIVE/…) — a separate semantic —
stay untouched. See the knob pages
[TERMINAL_OUTPUT_STYLING_ENABLED](../reference/configuration/variables/terminal/TERMINAL_OUTPUT_STYLING_ENABLED.md),
[TERMINAL_OUTPUT_LAYER_STYLES](../reference/configuration/variables/terminal/TERMINAL_OUTPUT_LAYER_STYLES.md)
and
[TERMINAL_OUTPUT_UNCLAIMED_STYLE](../reference/configuration/variables/terminal/TERMINAL_OUTPUT_UNCLAIMED_STYLE.md).

## Resolving a layer id

`io.github.dp3510.core.tools.LayerOutput` is the single public entry
point for identity AND style resolution.

| Method | Contract |
|--------|----------|
| `resolveCommand(Object)` | Declared-id branch FIRST: an `LxCommandInt` whose `fetchCommandLayer()` returns a non-blank id resolves to it VERBATIM (a throwing override degrades to inference honestly). Otherwise generic package inference. `null` → `"unknown"`. |
| `resolvePackageName(String)` | `io.github.dp3510.core[.*]` → `"core"`; `io.github.dp3510.<seg>[.*]` → `<seg>` with `_`→`-` (first segment only); any other package → `"app"` (foreign/L2 namespace); null/blank/exception → `"unknown"`. |
| `resolveManifestPathLayer(String)` | First `/`-segment of a `.conf` manifest path (`"core/terminal.conf"` → `"core"`); `null` when there is no usable leading segment (callers treat null as unclaimed). |
| `isValidStyleSyntax(String)` | Grammar + whitelist check — the SAME grammar `TerminalConfigurationsModuleBuilder` enforces on the knobs. |
| `isStylingEnabled()` | `TERMINAL_OUTPUT_STYLING_ENABLED`, resolved lazily per call; absent module → shared defaults. |
| `fetchStyleSgr(String)` | The resolved SGR prefix for a layer id through the full precedence chain (below); never null, possibly empty. |
| `applyStyle(String, String)` | `SGR + text + ESC[0m`; returns `text` unchanged when styling is disabled or the style emits no code (`"default"`); null text renders as `""`. |

## Declaring your layer id — `fetchCommandLayer()`

`LxCommandInt` gained a BC-safe default method:

```java
public default String fetchCommandLayer() { return null; }
```

- `null`/blank (the default) keeps the honest package-inference path —
  correct for every conforming in-namespace command. Declare ONLY when
  generic resolution mislabels you: delegating wrappers, foreign
  namespaces, relocated/shaded packages.
- A non-blank id MUST be kebab-case (`[a-z0-9][a-z0-9-]*`, the
  manifest-dir convention). It is resolved verbatim — it is NOT
  validated at the command layer.
- It is also the **alignment seam** for the designed per-provenance id
  divergence: a package-inferred id may legitimately differ from the
  same owner's manifest-dir id (e.g. `gpu` vs `gpu-sdk`). Declaring one
  id aligns styling AND `$ help` grouping onto a single identity.

## Registering layer metadata — `LayerDescriptorRegistry`

`io.github.dp3510.core.core.LayerDescriptorRegistry` is the bounded,
keyed registry of owner-declared layer metadata, latched as the keyed
additional module **`"layer-output"`** (`ModuleRebuildRegistry` shape —
same discipline as the ui-sdk `UiRebuildRegistry`):

```java
LayerDescriptorRegistry registry = LayerDescriptorRegistry.resolve();
if (registry == null) {
    registry = new LayerDescriptorRegistry();
    ModuleManager.addAdditionalModule(
        LayerDescriptorRegistry.ADDITIONAL_MODULE_KEY, registry);
}
registry.register(new LayerDescriptorRegistry.Descriptor(
    "my-layer", "MY-LAYER", "blue+bold"));
```

Contract details:

- `Descriptor{layerId, displayName, styleHint}` — `layerId` kebab-case
  (validated), `displayName` optional ≤64 chars (consumed by `$ help`
  grouping), `styleHint` optional and validated through
  `LayerOutput.isValidStyleSyntax`.
- **Upsert by layerId** — re-declaring an existing id replaces its
  metadata in place; `MAX_DESCRIPTORS = 16` caps DISTINCT ids.
- **Resolve-first, never re-latch** — `addAdditionalModule` silently
  returns `false` on a duplicate key, so latching when a registry
  already exists would DROP your descriptors silently.
- An ABSENT registry is an honest empty register: style-hint lookup
  and `$ help` descriptor scans simply find nothing — never an
  exception, never a fabricated descriptor.
- Core self-seeds ONLY `{core, "CORE", "cyan"}` at bootstrap; every
  other layer is declared by its owner at ITS bootstrap.
- Threading: every method is synchronized; `snapshot()` returns a
  detached first-registration-ordered list.

## Printing with a layer — `Output` overloads

`io.github.dp3510.core.tools.Output` gained arity-mirrored layer
variants; every pre-existing signature delegates with `layerId=null`,
so plain callers stay byte-identical:

```java
Output.printSection(LayerOutput.resolveCommand(this), "My section", rows);
Output.printTable(LayerOutput.resolveCommand(this), "My table", headers, rows);
String rendered = Output.formatSection(layerId, "My section", value);
String rendered = Output.formatTable(layerId, "My table", headers, rows);
```

`Output.formatSectionHeader(layerId, sectionName)` is THE single
decorated-title path (`=== styled title ===…` with a visible-width `=`
ruler): normalize first (ESC in caller input is flattened), then
`LayerOutput.applyStyle`, then measure by `AnsiText.fetchVisibleLength`
so the ruler stays aligned. A null/blank `layerId` is the caller opt-out
→ plain title. `formatSection`/`formatTable` route their header block
through it; exception paths keep the plain title.

Non-command owners (tools, controllers) resolve their own package via
`LayerOutput.resolvePackageName(MyClass.class.getPackageName())` — e.g.
`VariableInspectorTool` resolves `core` regardless of the invoking
command, so a foreign caller cannot relabel core's detail block.

## Style grammar and precedence

A style is `component ("+" component)*` — components are whitelisted
colors (`default black red green yellow blue magenta cyan white gray`)
and flags (`bold dim italic underline`): at most one color, no
duplicate flags, case-insensitive, canonical lowercase storage. SGR
emission goes through fixed whitelist tables only — config/descriptor
text can never reach the terminal raw (injection-proof), flag order is
canonical `bold,dim,italic,underline`, and `"default"` emits no code.

Per call, `LayerOutput.fetchStyleSgr` resolves:

1. `TERMINAL_OUTPUT_STYLING_ENABLED=false` → `""` (plain everywhere).
2. null/blank layerId → `TERMINAL_OUTPUT_UNCLAIMED_STYLE` (default `gray`).
3. `TERMINAL_OUTPUT_LAYER_STYLES` CSV hit → the configured style
   (operator override — highest precedence, can target ANY id).
4. `LayerDescriptorRegistry` `styleHint` for the id (owner-declared
   default; absent registry/descriptor/hint → skip honestly; an
   invalid hint is ignored).
5. `"core"` → built-in `"cyan"`.
6. `"app"`/`"unknown"` → the unclaimed style.
7. every other id → `AUTO_PALETTE[floorMod(layerId.hashCode(), 12)]` —
   `String.hashCode()` is spec-stable so the same id renders the same
   style in every run; the palette is APPEND-ONLY (never reorder or
   remove entries).

The CSV is cached per effective `TerminalConfigurationsModule`
INSTANCE (identity-keyed single slot): a rebuilt module reparses on the
next print — no latch, no reloader needed.

## Per-provenance id divergence — by design

A package-inferred id may legitimately differ from the same owner's
manifest-dir id (e.g. a package segment `gpu` vs manifest dir
`gpu-sdk`). This is the DESIGNED extension path, not a bug: style BOTH
ids in `TERMINAL_OUTPUT_LAYER_STYLES` if you want identical rendering,
or declare ONE id via `fetchCommandLayer()`/descriptor/manifest
convention to align them everywhere. `$ var` rows and `$ var-stats`
per-spec sections resolve through `resolveManifestPathLayer` — the
first manifest path segment IS the owner's declared layer dir.

## Overriding styles — the `.conf` path

`TERMINAL_OUTPUT_LAYER_STYLES` is an ordinary var knob: set it in your
user config-overlay `.conf` (e.g.
`config-overlay/core/terminal.conf` under the layered DotConfSpec
layout — manifest-claimed by `core/terminal.conf`, user-overlay wins on
conflicts) or pass `--TERMINAL_OUTPUT_LAYER_STYLES=...` at bootstrap.
Values are canonicalized at module build (lowercase, validated); a
malformed value fails the whole module build honestly (all-or-nothing).
Runtime edits go through `$ var-set` + `$ rb-modules`; the style cache
reparses on the next print after the rebuild swaps the module instance.

## The `ENABLED=false` escape hatch

`TERMINAL_OUTPUT_STYLING_ENABLED=false` is the universal off-switch:
`fetchStyleSgr` returns `""`, `applyStyle` passes text through
unchanged, and every `Output` layer overload renders byte-identical
plain output — titles lose their layer color, `$ var` rows and
module-listing owner rows render unstyled, `$ help` layer tables keep
their grouping but print plain titles. It removes ALL layer styling in
one switch; `OutputStatus` status colors are a separate semantic and
are NOT affected.

---

**Last verified:** 2.1.0-SNAPSHOT — 2027-01-01
