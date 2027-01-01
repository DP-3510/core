# Changelog

All notable changes to this project are documented here. The format is based on Keep a Changelog,
and the project uses semantic versioning once published.

## [Unreleased]

### Changed

- Development line bumped to `2.1.1-SNAPSHOT` after the `2.1.0` release
  (`v2.1.0` tagged at merge commit `4552286` on `main`, published to
  Maven Central 2027-01-01).

### Documentation

- **Publication-status corrections** — `2.1.0` is now on Maven Central,
  and `2.0.2` is confirmed published (2026-12-24); earlier docs claiming
  `2.0.2` was "tagged but never published" were wrong. Consumer-facing
  pages, migration guides, `RELEASING.md`, and the `expl/` consumer
  examples now pin/reference the published `2.1.0` coordinate instead of
  the `2.1.0-SNAPSHOT` local-install flow.

## [2.1.0] - 2027-01-01

### Breaking

- The environment-variable API is renamed to the universal **var** API end to
  end; every `env`-named public contract was removed with NO deprecated
  aliases (explicitly approved breaking change, plan
  `ui-sdk/plan/universal-app-config`):
  - `interfaces.environment.LxEnvironmentInt` →
    `interfaces.variables.LxVariablesInt`; `tools.EnvironmentModule` →
    `tools.VariablesModule`; `ModuleManager.getEnvironment()`/`setEnvironment()`
    → `getVariables()`/`setVariables()`;
    `existEnvironmentVariable`/`setEnvironmentVariable` →
    `existsVariable`/`setVariable`.
  - `interfaces.environment` is SPLIT: var contracts live in
    `interfaces.variables` (`LxVariablesInt`, `LxVarFileParserInt`,
    `LxVariableFileWriterInt`); secrets contracts moved to the new
    `interfaces.secrets` package (`LxSecretStoreInt`,
    `LxRemoteSecretsEntriesInt`, `LxRemoteSecretsSourceInt`,
    `LxDataLoadControllerInt`, `RemoteSecretEntry`).
  - `builders.env.modules` → `builders.variables.modules`,
    `loaders.env.secrets` → `loaders.variables.secrets`,
    `SecretEnvProbe`/`SecretEnvKeys` → `SecretVarProbe`/`SecretVarKeys`,
    `EnvironmentInspectorTool` → `VariableInspectorTool`, and every
    `*EnvLoaderModule` → `*VarLoaderModule`.
  - Commands: `$ env` → `$ var` (list), `$ env-var` → `$ var-get` (inspect
    one var), `$ env-edit` is MERGED into `$ var-set` (one set verb —
    creating a var IS setting it; edits the runtime register only).
    Command classes renamed accordingly (`VarListCommand`, `VarGetCommand`,
    `SetVariableCommand`). The `secret-env` origin state is now
    `secret-var`.
  - The short-lived universal `$ config-set` / `$ config-reload` /
    `$ config-list` command family (added earlier in this cycle) was
    REMOVED as architecturally mismatched: file-sourced vars interact
    through the same `$ var-*` surface as env vars, and `$ var-sync`
    owns register→file persistence. `DotConfSpec*` machinery remains as
    file-source plumbing; reloads run through consumer-registered
    `DotConfSpecReloader` paths.
  - OS-level environment variable NAMES (`*_ENV_VAR` knobs, `PATH`, etc.) are
    unchanged — only the Java/command surface was renamed; consumers read the
    same real env vars through the new API.

### Added

- **Universal var provider (core-owned resolution).** All var resolution —
  OS env vars, `--key=value` args, and file layers — lives inside core
  behind `LxVariablesInt`; upper layers never distinguish sources.
  Provenance (system/file/arg/override/secret-var) is core-internal
  diagnostics surfaced by `$ var`.
- **Bootstrap directives + multi-format file machinery** in
  `io.github.dp3510.core.config`: `CoreVarBootstrap.process(String[] args)`
  parses `--config-source`/`--config-file`/`--config-format`/
  `--config-dir`/`--config-path`/`--config-fallback`/`--config-order`
  directives (consumed by the resolver, never entering the var store) and
  publishes the resolved store; no args → OS env only. File parsers are
  pluggable modules: `DotConf*` (docker `.env`-subset grammar — `.conf` files for builds; the legacy `dotenv` format id stays registered as a docker-compat alias), `Json*`,
  `Properties*`, `Txt*` behind `LxVarFileParserInt`/
  `VarFileParserRegistry`; writers via `DotConfVariableFileWriter` router.
  `DotConfSpec`/`DotConfSpecRegistry`/`DotConfSpecReloader` let each app
  declare its identity (prefix manifest, exception keys, dir sysprops,
  allowed directives) and get the full .conf lifecycle automatically.
- **Unified var interaction surface.** Variable interaction is
  source-agnostic: `$ var`/`$ var-get` inspect the register,
  `$ var-set` edits it (RAM only — never a file, never the OS
  environment, which the JVM holds read-only), and the new
  `$ var-sync` command is the explicit persistence gesture: it writes
  only RUNTIME-EDITED keys (register overrides minus file-layer and
  arg-layer winners) — spec-manifest-claimed keys route through the
  `DotConfVariableFileWriterRouter` into the owning spec's user
  overlay, unclaimed edited keys land in core's built-in
  `configs/runtime.conf`. Successful syncs clear the dirty marks;
  secrets and unedited keys are never written, and with no file source
  configured the command reports honestly. There is no auto-sync.
- **`runtime.conf` built-in file** — `CoreVarBootstrap` resolves it at
  the configs root (`--config-dir` root, else parent of the first
  `--config-file`, else the spec shipped-configs root), appends it
  LAST to the resolved file list so it loads through the normal parser
  path (round-tripping `$ var-sync` output at next boot) and tops
  file-source precedence; the name is exempted from the spec overlay's
  manifest warn+skip scan.
- **Cross-file duplicate keys: warn + latest-wins** — a key declared
  by more than one file source now logs a WARNING and applies the
  latest file in resolution order (docker-style) instead of failing
  the whole bootstrap. Within-file duplicates remain an error.
- **Env is now the fallback var source.** The default precedence chain is
  `args > file > env` (was `args > env > file`): consumer-declared args and
  app file config beat OS environment variables, which fill only keys
  nothing else set. Applies consistently at `CoreVarBootstrap` merge time
  AND on every `DotConfOverlay` resolve — the old
  "real OS var always wins" guards in `VariablesModule.withFileLayer` and
  `DotConfOverlay.resolveOverlay` are replaced by an arg-layer-only guard.
  A bootstrap `--KEY=VALUE` arg still wins over any file value.
- **`VARIABLES_PRECEDENCE_ORDER` var** — csv of var sources
  (`args`/`file`/`env`, highest first, no duplicates) supplying the DEFAULT
  precedence chain when `--config-order` is absent; read from the ACTIVE
  args/env layers only (a file-layer value cannot steer the merge that
  produces it). Latched on `VariablesConfigurationsModule` and printed by
  `$ var-stats` alongside the other `VARIABLES_*` knobs.
- **`LxWorkloadInt.isProgressReportingEnabled()`** — new BC-safe `default`
  method (returns `true`) letting a workload suppress BOTH its
  workload-level and task-level terminal progress sessions for a run;
  `ExecutionManagerModule` honors it when creating the progress handles.
  Perpetual maintenance workloads (gpu-sdk's `GpuMemoryDrainWorkload`
  opts out) no longer repaint a stuck 0%-forever bar into fresh
  console/scrollback lines on every drain cycle.
- **`$ var-stats` var-source observability** — the command gains two
  sections answering "which env mode is in use and where are the
  files": "Var sources" renders the new `config.VarBootstrapReport`
  latch (`CoreVarBootstrap.resolveReport()` — active env/file/args
  sources, the effective precedence order, `--config-dir`, explicit
  `--config-file` entries resolved to absolute paths with
  EXISTS/MISSING marks, and the `runtime.conf` path; INACTIVE when
  bootstrap never ran) and "Config file layers" lists every registered
  `DotConfSpec`'s resolved shipped/overlay dirs, the `.conf` files
  present in each layer (new `DotConfOverlay.listConfFiles` scan seam)
  and manifest files missing from both. Paths and source names only —
  variable values are never printed. `VarBootstrapReport` also latches
  the `--config-manifest` read path: every manifest entry with its
  resolved path (`VAR_CONFIG_MANIFESTS`) plus the file specs each
  manifest expanded to in load order with their resolved paths
  (`VAR_MANIFEST_FILES`), so the full shipped read set is checkable
  from `$ var-stats`.
- **`--config-manifest=<path>` bootstrap directive** — an app ships ONE
  manifest file listing its config paths (one file spec per line,
  `#` comments/blank lines skipped, repeatable — never csv) and passes
  it via main args; core resolves each entry like `--config-file`
  (`--config-dir`/`--config-path` rules) and loads EVERY listed file
  into the in-RAM variables registry. Load order is manifest-expanded
  files → `DotConfSpec` overlay → `--config-file` entries →
  `runtime.conf`, so user-overlay edits and explicit files still
  outrank shipped manifest entries. Identical-value duplicates across
  file sources now merge silently (only differing values warn
  latest-wins); missing/unreadable manifests fail honestly unless
  `--config-fallback=on` (warn + skip). `resolveRuntimeConfPath`
  falls back to the parent of the first manifest file.
- **External terminal-width seam for embedders** —
  `ConsoleControllerModule.noteExternalTerminalWidth(int)` lets a UI
  embedding (e.g. ui-sdk's terminal views reporting their grid column
  count) declare the real render width; `Output.formatTable` caps row
  width to the detected console width so tables fit the surface they
  are actually drawn on instead of the launching terminal's stty size.
- **File-log retention policy + `$ log-retention`** — new
  `tools.debugging.LogRetentionHousekeeper`/`LogRetentionPolicy`/
  `LogRetentionReport` engine over the level-1 app-session directories
  of the file-logging tree: a bounded, best-effort pass that keeps the
  newest `FILE_LOGGING_RETENTION_KEEP_RUNS` sessions and sessions
  younger than `FILE_LOGGING_RETENTION_KEEP_DAYS`, deletes the rest
  capped per pass by `FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS`
  (default 1000) under a `FILE_LOGGING_RETENTION_SCAN_LIMIT` scan bound
  (default 10000), always protects sessions containing an active run,
  and computes the identical plan with zero deletes under the
  `[dry-run]` argument of the new `$ log-retention` command.
  `FILE_LOGGING_RETENTION_ENABLED` (default `false`) gates the whole
  policy — disabled reports `SKIPPED=DISABLED` and deletes nothing;
  per-item failures degrade to WARNING + honest report counters and
  the pass never throws.
- **Consumer module-rebuild registry (`$ rb-modules` fan-out)** — new
  `interfaces.modules.LxModuleRebuildInt` contract +
  `core.ModuleRebuildRegistry` (keyed additional module
  `"module-rebuild"`, ModuleRebuildRegistry shape;
  `MAX_MODULE_REBUILDERS=16`; upsert by stable kebab-case key; absent
  module = honest empty register) let every consumer register ONE
  rebuild builder per configuration surface; `$ rb-modules`
  (`BuildModulesCommand`) invokes them AFTER the core basic and
  additional module rebuild pass so one command rebuilds core modules
  AND every registered application configuration layer from the
  current variables. Per-builder outcomes are isolated — one failing
  or throwing builder never vetoes the others — and the aggregate
  result reports every outcome honestly.
- **Progress-footer console handoff** —
  `TransientProgressFooterControllerModule` now implements
  `LxTerminalLeaseOwnerInt` and delegates render/hide/commit to the
  console footer machinery once `ConsoleControllerModule`'s
  interactive stream controller is installed: the line editor owns
  the physical cursor and repaints the prompt through ORIGINAL_OUT,
  bypassing the transient `\r`-frame wrapper's bookkeeping, so live
  progress frames are routed to the cursor-tracking console footer
  and can no longer paint over the input row; a committed session's
  recorded lease is stale and reclaimable by the console controller.
- **`expl/` consumer examples** — new runnable consumer examples
  under `expl/` (Maven consumer app, JLink runtime template, Docker
  expectations and downstream-integration notes) demonstrating the
  public bootstrap/API surface outside the core build.
- **Public terminal input gate and session output tap** — non-stdin
  frontends (UI terminal docks, embedded panes) previously had to
  mirror `TerminalModule`'s private input pipeline by hand; this lands
  the canonical seams:
  `interfaces.terminal.LxTerminalInputGateInt` +
  `terminal.tools.TerminalInputGateModule` expose
  `submitLine`/`submitSecret` whose queued lines drain exclusively on
  the terminal thread through the SAME pipeline as stdin bytes
  (interactive guard → secret lane → parse → approval → executor),
  with foreign submissions requeued honestly while the lane is busy;
  `TerminalInputStreamModule.injectExternalLine` delivers a line as a
  committed pending line (never fake keystrokes) so it cannot merge
  into a half-typed buffer or deadlock a gate-driven continuation.
  `TerminalInputStreamModule.injectKeyBytes` (surfaced as
  `TerminalModule.injectTerminalKeyBytes`) is the deliberate
  raw-keystroke counterpart: UI keystrokes feed the SAME inner session
  ring as stdin bytes, so the line editor's `processKey` treats them
  as genuine typing — buffer editing, history, TAB completion, the
  `\`-continuation accumulator, the secret echo mask and the `> `
  prompt redraws all run unchanged — interleaving with stdin bytes in
  plain FIFO order; a closed session or full ring rejects honestly and
  the caller re-delivers. The terminal loop also survives an ENDED
  session input source: gate-submitted lines and the gate secret lane
  keep it live (one-time INFO when the source ends, one-time WARNING
  when a pending secret prompt outlives it) while the masked stdin
  lane is skipped honestly. `interfaces.terminal.LxTerminalOutputObserverInt` +
  `TerminalOutputEvent` + `terminal.tools.TerminalSessionTapModule`
  provide byte-exact, sequence-numbered observation of everything the
  terminal emits — installed before the console controller so the tap
  stream becomes ORIGINAL_OUT/ERR; raw-write sites (console
  controller, progress footer) got `emitDirectWriteQuietly` hooks and
  the capture controller unwraps tap streams to avoid double-recording.
  `TerminalSessionTapModule` additionally exposes READ-ONLY probes —
  `hasObserverCapacity()` and `isObserverRegistered(observerId)` — for
  lifecycle verification paths that must not emit a console line or
  churn the observer registry.
- **`$ mod-list` command** — new read-only status command
  (`ModuleListCommand`, registered next to `$ mod-stats`) printing the
  "Core modules" summary (core lifecycle state, app version,
  module-registry entry counts split typed/keyed/fixed-root, builder
  count) plus two tables: "Loaded modules" — one row per active
  module-registry entry with registry key, kind
  ([typed]/[keyed]/[fixed-root]), owner, payload type and [ACTIVE]
  status — and "Module builders" — the registered builder keys on the
  build plane. An absent registry or failed module build is reported
  honestly.
- **Layer-aware terminal output styling** (plan
  `layer-colored-output`) — core now resolves a kebab-case layer id
  for every styled surface and maps it to an SGR style through the
  new `tools.LayerOutput` API: `resolveCommand` (declared
  `LxCommandInt.fetchCommandLayer()` id wins verbatim, else generic
  package inference), `resolvePackageName` (`io.github.dp3510.core.*`
  → `core`, `io.github.dp3510.<seg>.*` → `<seg>` with `_`→`-`, any
  other package → `app`, unresolvable → `unknown`),
  `resolveManifestPathLayer` (first `/`-segment of a `.conf` manifest
  path), plus `isValidStyleSyntax`/`isStylingEnabled`/`fetchStyleSgr`/
  `applyStyle`. Style precedence per call:
  `TERMINAL_OUTPUT_STYLING_ENABLED=false` → plain text;
  null/blank id → `TERMINAL_OUTPUT_UNCLAIMED_STYLE`; a
  `TERMINAL_OUTPUT_LAYER_STYLES` CSV hit → the configured style; then
  the owner-declared `LayerDescriptorRegistry` `styleHint`; then the
  built-in `core → cyan`; then `app`/`unknown` → the unclaimed style;
  every other id → a deterministic 12-entry auto-palette
  (`floorMod(String.hashCode(), 12)` — spec-stable across runs,
  collisions rare and always CSV-overridable). SGR bytes come only
  from fixed whitelist tables over the new `terminal.tools.AnsiText`
  hue/attribute/status constants — config- or descriptor-supplied
  text can never reach the terminal raw.
- **`LayerDescriptorRegistry` + `LxCommandInt.fetchCommandLayer()`** —
  the declaration seam that keeps core layer-agnostic:
  `core.LayerDescriptorRegistry` is a bounded keyed additional module
  (`"layer-output"`, ModuleRebuildRegistry shape; synchronized
  upsert-by-layerId `Descriptor{layerId, displayName, styleHint}`;
  `MAX_DESCRIPTORS=16`; kebab-case layerId validation; an absent
  module is an honest empty register). Core self-seeds ONLY
  `{core, "CORE", "cyan"}` during bootstrap; every other layer is
  declared by its owner at ITS bootstrap — consumers MUST
  resolve-first (`LayerDescriptorRegistry.resolve()`), never re-latch,
  because `addAdditionalModule` silently refuses duplicate keys.
  `LxCommandInt` gains the BC-safe `default String fetchCommandLayer()`
  (`null`/blank = generic package inference; a non-blank kebab-case id
  is resolved verbatim) — the alignment path for the DESIGNED
  per-provenance id divergence (a package-inferred id may legitimately
  differ from the same owner's manifest-dir id; declaring one id
  aligns styling and `$ help` grouping).
- **`Output` layer overloads + `formatSectionHeader`** — arity-mirrored
  layer variants of `printSection`, `printTable` (×2), `formatSection`
  (×2) and `formatTable` (×2) plus the single decorated-title path
  `Output.formatSectionHeader(layerId, sectionName)` (normalize →
  `LayerOutput.applyStyle` → visible-width `=` ruler). Every
  pre-existing signature delegates with `layerId=null`, so plain
  callers stay byte-identical; a null/blank layerId is the caller
  opt-out. `formatSection`/`formatTable` route their header block
  through `formatSectionHeader`; exception paths keep the plain title.
- **`TERMINAL_OUTPUT_*` configuration knobs** — three new optional
  `TerminalConfigurationsModule` vars (all-or-nothing parsed,
  `.conf`-settable under the existing `TERMINAL_` manifest claim):
  `TERMINAL_OUTPUT_STYLING_ENABLED` (master toggle, default `true` —
  `false` renders every styled surface plain while `OutputStatus`
  status colors are untouched), `TERMINAL_OUTPUT_LAYER_STYLES`
  (canonical `layer=style` CSV of per-layer overrides, shipped default
  `core=cyan`; layer tokens are opaque kebab ids, styles pass the
  color+flag whitelist grammar — ≤1 color, unique flags, canonical
  lowercase storage), and `TERMINAL_OUTPUT_UNCLAIMED_STYLE` (default
  `gray`, applied to null/blank ids and the `app`/`unknown` buckets).
  `$ term-stats` prints all three with the other `TERMINAL_*` knobs.
  The three knobs are documented on new var pages
  `docs/reference/configuration/variables/terminal/TERMINAL_OUTPUT_*.md`;
  the full consumer contract (identity resolution, descriptor
  registration, precedence chain, override path, enabled=false
  escape hatch) is documented in
  `docs/guides/layer-colored-output.md`.
- **Layer-styled command output adoption** — every core command surface
  that prints sections/tables now carries a layer id: ~75
  `Output.printSection`/`printTable`/`formatTable` call sites across
  the status/stats, vars, modules and main command families resolve
  `LayerOutput.resolveCommand(this)` (all core commands infer `core`
  through package resolution — no `fetchCommandLayer` overrides were
  needed). `$ var` styles each row by the `.conf` manifest layer owning
  its key (rows no manifest claims render the unclaimed style) with a
  legend line under the table; masked secret values are never styled.
  `$ var-stats` renders one layer-styled `"<app> config file layers"`
  section per registered `DotConfSpec` (the spec's declared appName IS
  its manifest layer dir). `$ mod-list` row identity cells carry each
  module's owner layer (typed rows from the class package, keyed rows
  from the stored instance's class package, builder rows from the
  registered builder instance — unresolvable owners render unclaimed)
  while the STATUS cell keeps its `OutputStatus` color;
  `AdditionalModulesStatsCommand` likewise styles its "Additional
  module keys"/"Typed module classes" table rows by owner package.
  `TerminalApprovalControllerModule`'s approval-prompt table title
  carries the engine layer, and `VariableInspectorTool`'s detail
  section resolves the tool's own package layer (`core`) regardless of
  the invoking command. `CommandDocsFormatterModule` styles every
  `$ help <cmd>`/`--help`/`--opt` docs header and Arguments/Examples/
  Notes title through `Output.formatSectionHeader`, resolving the
  documented command's layer via the terminal registry (unresolvable →
  plain opt-out, never a false `core` claim). Deliberately plain by
  design: `LoadNetworkSecretsCommand`'s `=== ... ===` invocation banner
  and `HelpCommand`'s umbrella `=== Commands ===` headers are
  milestone/multi-layer markers with no single honest layer id.
- **Maven Central publication readiness** — the core jar now packages
  the repository `LICENSE` and `NOTICE` files into `META-INF` per
  Apache-2.0 best practice for Central artifacts, and CI gained a
  `release-dry-run` job that exercises `-Prelease` (sources/javadoc
  jars, GPG skipped, japicmp override for approved breaks) with
  artifact-shape assertions so the release path is verified on every
  push instead of only at tag time.

### Changed

- **App-session log directory naming** — level-1 run directories are now
  `<app-slug>-<yyyy.MM.dd>-<runIndex>` with a per-date 0-based run counter
  (`app-2026.12.15-0`, `-1`, `-2`, …) instead of the
  `<app-slug>-<yyyy.MM.dd-HHmmss>` start timestamp. Core scans the base
  directory for existing index names and takes the next free index;
  legacy timestamp names stay recognizable (retention, audit, recovery)
  but are never produced anymore and do not consume index values.
  Index-named sessions carry no time-of-day: `$ log-sessions`/`$ log-audit`
  report the directory mtime as the session instant, and log retention
  recognizes index-suffixed names even with zero children so crashed
  before-first-write dirs stay deletable.
- **`MAIN_MODULE_CORE_AUTO_START` now defaults to `true`** — Phase-2
  bootstrap (additional modules, HTTP clients, secret loading) was
  opt-in via a var most consumers never set, leaving apps on a
  degraded basic-only bootstrap by accident; the default is now `true`
  and `false` remains the explicit opt-out. A `MAIN_MODULE` fallback
  now runs the full bootstrap on factory defaults instead of skipping
  Phase 2.
- **Hot-path allocation reductions** — JFR-driven cuts on the
  progress/perf/log-pipeline hot paths, no behavior change:
  `WorkloadMetricSeries` replaced per-call interpolated success
  messages that were never rendered with shared constants;
  `ProcessingResult` no longer snapshots `ZonedDateTime.now()` at
  construction for suppressed results (`getCreatedAt()` resolves it
  lazily); the terminal progress line builder skips the full
  footer-line build when a `RenderFrameSignature` proves the rendered
  line cannot change; `RegistryModule` caches the `typedEntryId`
  string concat per `Class`; and `OpenSecurityPolicyModule` caches
  the quiet `authorize` `ProcessingResult` per
  (operation, targetId) — motivated by a JFR profile of a live UI
  session showing ~1.8GB of sampled main-thread allocation from the
  log pipeline.
- **`$ help` listing restructured by source layer, then made
  declaration-driven** — the bare `$ help` listing was restructured
  from group-only sections into LAYER-grouped output: commands are
  grouped BY SOURCE LAYER first (resolved from the registered command
  instance's class package — never the command name), in deterministic
  dependency order with the catch-all `app`/`unknown` buckets last;
  within each layer the rows render as one table per command category —
  every command whose canonical name ends in `-stats` consolidates
  into that layer's single "Statistics" table regardless of its
  declared docs group, and every other command lands under its
  `TerminalCommandDocs.fetchGroup()` label — and commands registered
  by upper layers appear automatically under their own layer section.
  The layer identity, display-name and ordering sources were then made
  declaration-driven: the hardcoded SDK/app layer special cases and
  display-name/order tables are gone — grouping resolves each command's
  layer through `LayerOutput.resolveCommand` (declared
  `fetchCommandLayer()` id wins, else generic package inference),
  display names come from `LayerDescriptorRegistry` descriptors (raw
  layer id when none is registered), and ordering is deterministic —
  `core` first, then descriptor-registered layers in registration
  order, then remaining layers alphabetically, with the
  `app`/`unknown` catch-alls last. Visible consequence: until an
  SDK/app layer registers its descriptor, `$ help` shows its generic
  resolved id (e.g. `gpu-sdk`) rather than a curated display name —
  the designed extension path, not a regression.
- **Perf-plane modules declare teardown ownership** —
  `PerfMetricsRegistryModule`, `MemoryManagerModule`,
  `GcControllerModule` and `AdaptivePolicyEngineModule` migrated from
  `LxStoppableInt` to `LxTeardownInt` with `CORE_INFRA` ownership,
  removing the one-time "participates in teardown without declaring
  ownership" migration WARNING; the declared order matches the former
  undeclared default exactly.
- **Routine diagnostics moved from `MESSAGE` to `INFO`** — the
  documented logging discipline (`LogStatus.MESSAGE` is reserved for
  genuine user-facing milestones; routine/per-invocation diagnostics
  use `INFO`, suppressed by default via `*_OUT_PUT` toggles) was
  enforced across the terminal engine, config machinery, and module
  builders: parse results, chain segment lifecycle, meta-flag
  extraction/application, approval collection/decisions,
  config/secret-loading notices and per-request progress lines that
  previously logged at `MESSAGE` now log at `INFO`, so default console output
  carries only real milestones; failures stay
  `WARNING`/`ERROR`/`EXCEPTION`.
- **Fixed-column log-line layout** — every console/file/task log line
  now renders through the new
  `tools.debugging.LogLineLayout`: the retired format separated the
  `[date] [time]` field, the colored status prefix and the message
  with literal tab characters, which real terminals expand to 8-cell
  stops but every NON-emulator consumer (the UI terminal's text
  painter, scrollback/spool/file views) rendered differently —
  collapsing the columns the console showed aligned. The routed
  console/file line (`LogEventRouterModule.formatEvent`), the
  `ProcessingResult.getLog()` view (`logBuilder`) and the task-log
  file line (`TaskLogSessionControllerModule.buildLogLine`) now emit
  explicit space padding to fixed columns — the date-time field to
  column 32, the message at column 48 — computed on VISIBLE width
  (`AnsiText.fetchVisibleLength` treats the status prefix's SGR
  escapes as zero-width), so the ANSI-colored prefix never shifts the
  columns and the bytes are identical in every renderer.
  `LogLineParserModule` (log audit) still accepts both the new
  space-padded layout and the retired tab layout in older files.
- **Remaining routine diagnostics demoted to `INFO`/`WARNING`** —
  the logging-discipline audit's leftovers: the per-cycle-run outcome
  line ("Cycle run for task [...] finished with outcome [...]") and the
  Vault secrets parse/fetch results ("Secrets were fetched
  successfully.") now log at `INFO` instead of `MESSAGE`; the
  cancellation-abandon escalation notice ("Run [...] ignored
  cancellation for [...] ms; interrupt escalation sent.") logs at
  `WARNING` — it is rare and notable, not a routine per-invocation
  diagnostic.

### Fixed

- **`Output.formatTableCell` SGR sandbox** — a cell carrying a
  well-formed ANSI SGR sequence (e.g. a preserved colored value, or an
  env var whose VALUE is itself raw SGR such as `LESS_TERMCAP_*`) now
  gets `AnsiText.RESET` appended, so pen state (bold/color) can no
  longer leak into cell padding, column separators, or subsequent
  rows. Plain cells remain byte-identical.
- **Exit watchdog before `System.exit`** — `System.exit` runs JVM
  shutdown hooks concurrently, so a lower layer registering a hook
  that wedges in native code (the audited case: a `glfwTerminate`
  deadlock in gpu-sdk) made exit wait on that hook forever — the app
  froze on "wait or force quit" with no recourse. The default shutdown
  handler now arms a bounded daemon watchdog
  (`shutdown-watchdog` thread, `SHUTDOWN_WATCHDOG_DELAY_MS` default
  8000ms — package-private test seams) immediately before
  `System.exit`; on expiry it calls `Runtime.halt(status)` with the
  SAME exit status, terminating the process without waiting on hooks.
  The grace period is long enough for honest hooks (native teardown,
  handle flushes) and short enough that a stuck hook can never pin the
  JVM indefinitely; custom `ShutdownHandler` implementations own their
  own exit path and are untouched.
- **`InterruptibleInputStreamModule.available()` terminal-thread
  deadlock** — `available()` no longer calls
  `BufferedInputStream.available()` for that stream type: its monitor
  is held by the pump's reader thread for the whole blocking native
  read, which parked the terminal thread forever (dead input, dead
  Ctrl+C, dead `$ terminate`). The pump-ring byte count is now
  reported instead — a bounded under-report, never a hang.
- **`TerminalProgressControllerModule.stop()` session accounting** —
  `stop()` now purges finalized sessions BEFORE snapshotting open
  ones: completed sessions were wrongly driven through
  `completeInterrupted()` (an "already final" WARNING) and counted as
  failed at every shutdown; the race where a session completes between
  the purge and the interrupt sweep is handled too.
- **Unbounded final-render-commit wait** —
  `TerminalProgressModule.awaitFinalRenderCommit()` waited on
  `RENDER_LOCK.wait()` with no timeout and swallowed interrupts, so a
  stalled renderer could hang shutdown indefinitely. The wait is now
  bounded at 30 s (`FINAL_RENDER_COMMIT_TIMEOUT_MILLIS`); on timeout
  the caller receives an honest `ERROR` `ProcessingResult` instead of
  blocking forever, while the commit-ordering guarantee (the final
  result is never emitted before live-frame deactivation commits) is
  preserved for every non-stalled renderer.

### Documentation

- **Consumer-facing version corrections** — consumer-facing dependency
  snippets pin the published release line and describe the development
  line as a `-SNAPSHOT`. (Corrected post-release: an earlier revision of
  this entry claimed `2.0.2` was "tagged but never published"; `2.0.2` was
  in fact published to Maven Central on 2026-12-24 and resolves as a
  dependency. The actual fix in this cycle was documentation drift — the
  `2.0.x` published-line references and the `expl/` consumer POM pins.)
- `RELEASING.md` now documents the Maven Central publication flow for
  the 2.1.0 release (version bump, gates, tag, signed deploy, portal
  publish, SNAPSHOT bump).

### Notes

- Minor-version bump: the rename is a breaking API/command change. The
  var-resolution semantics are unchanged from the `2.0.x` line EXCEPT the
  source precedence, which is now `args > file > env` — OS env vars are
  the fallback layer (see Added).

## [2.0.2] - 2026-12-24

### Added

- Untagged unit coverage for previously integration-only paths:
  `CoreStarterModule` bootstrap failure/guard branches, `AsyncFileLogSinkModule`
  overflow/drop/close-marker paths, and `FileLoggingControllerModule`
  lifecycle/recovery/quarantine paths now run in the standard `clean verify`.

### Changed

- `japicmp` compatibility baseline now resolves against the previous `v*`
  release tag instead of `HEAD~1`, so API drift across multiple commits cannot
  hide between releases.

### Documentation

- `RELEASING.md` now mandates `-Pall-tests clean verify` on the release commit
  and documents the periodic jcstress policy.
- CI emits a workflow annotation when `NVD_API_KEY` is absent so a skipped
  OWASP dependency-check lane is visible in run summaries.

### Notes

- No production-code changes and no breaking changes; patch release on the
  `2.0.x` line. The published artifact is functionally identical to `2.0.1`.

## [2.0.1] - 2026-12-23

### Fixed

- Secret-lifecycle wipe gaps closed: `SecretInputModule` now zeroes the UTF-8
  decode scratch buffers on every exit path, and `SecretManagerModule` wipes the
  staged secret copy when storage fails or the secret is rejected.

### Documentation

- Corrected stale pre-release wording now that `2.0.0` is published on Maven
  Central: migration checklists, consumer bootstrap, jlink-runtime, and onboarding
  docs no longer instruct building/installing a snapshot for consumers, and env-var
  counts were corrected (`§6` lists 30 renamed variables; `PERF_*` parses 37 names).

### Notes

- No breaking changes; patch release on the `2.0.x` line.

## [2.0.0] - 2026-12-23

### Breaking

- Version bumped to `2.0.0`; the `1.5.x` line is superseded and no backward
  compatibility is provided.
- The `configs` concept is renamed to `modules` end to end: the `io.github.dp3510.core.configs`
  package is now `io.github.dp3510.core.modules`, the seven `*Configurations` configuration objects
  are now `*Module` (`MainModule`, `DebuggingModule`, `FileLoggingModule`, `NetworkModule`,
  `VaultModule`, `ClientsModule`, `PerformanceModule`), builders live under
  `builders/env/modules/`, the secrets-management package is `modules_secrets_management`, and the
  rebuild command is `$ rb-modules` (was `$ rb-config`). Environment variables gained module
  prefixes: the previously unprefixed SSL/Vault knobs were renamed —
  `SSL_ENABLED`→`NETWORK_MODULE_SSL_ENABLED`, `TLS_VERSION`→`NETWORK_MODULE_TLS_VERSION`,
  `SSL_CONTEXT_NAME`→`NETWORK_MODULE_SSL_CONTEXT_NAME`, `KEY_STORE_*`/`TRUST_STORE_*`→
  `NETWORK_MODULE_KEY_STORE_*`/`NETWORK_MODULE_TRUST_STORE_*` (incl. `*_PWD` env vars),
  `mTLS_ENABLED`→`NETWORK_MODULE_MTLS_ENABLED`, `VAULT_USE`/`VAULT_PROTOCOL`/`VAULT_HOST`/
  `VAULT_PORT`→`VAULT_MODULE_*`, `NTW_VAULT_SECRET_*`→`VAULT_MODULE_SECRET_*`, plus
  `DEBUGGING_MODULE_*`, `MAIN_MODULE_*`, `PERFORMANCE_MODULE_STATS_LOG_*`; secret-store keys
  (`KEY_STORE_PWD`, `TRUST_STORE_PWD`, `NTW_VAULT_SECRET_*`) are unchanged. See
  `docs/2.0.0/migration.md`.
- Module orientation: every core class now implements role-based contracts (`Lx...Int` interfaces
  in `interfaces/`), concrete implementations carry the `Module` suffix, composition-root classes
  moved to the new `io.github.dp3510.core.core` package, and builders/modules are registered in
  `BuilderRegistry`/`ModuleFactoryRegistry` for reconstruction. Deprecated `ModuleManager`
  plural additional-module APIs, the deprecated `CoreStarterModule.processing()` overload, the
  deprecated `ModuleManager.getExecutionWorkerPool()` accessor (use
  `getModule(WorkerPoolInt.class)`/`LxExecutionManagerInt`), and the old
  no-arg builder entry points were removed.
- File logging uses a two-level session tree `<base>/<app-session>/current-run → yyyy.MM.dd-NN`
  for every application; the previous flat layout is no longer produced. Per-task log files live
  under `tasks/` inside the session directory and are gated by `FILE_LOGGING_TASK_LOGS_ENABLED`.
- The log audit surface is split into two commands: `$ log-sessions` lists auditable sessions and
  `$ log-audit` runs the audit on a selected session (the old single-command behavior is gone).
- The universal network adapter moved from `tools/other/HttpRequestSender` to
  `tools/network/NetworkRequestSenderModule`, reports stage-tagged classified errors built from
  specific network exception types, and is registered as the fixed-root `network-request-sender`
  module.
- `LxDataLoadControllerInt` methods now return `ProcessingResult<Boolean>`; loaders implement
  `LxExecutableInt.execute()`. `LxModuleBuilderControllerInt` build methods return
  `ProcessingResult<Boolean>`.
- The flat `io.github.dp3510.core.interfaces` package is split into role-based subpackages:
  `interfaces.lifecycle`, `interfaces.commands`, `interfaces.terminal`, `interfaces.progress`,
  `interfaces.logging`, `interfaces.execution`, `interfaces.configuration`,
  `interfaces.performance`, `interfaces.modules`, `interfaces.environment`, and
  `interfaces.network`. All `Lx*Int` contracts (and the `Processing` alias, now in
  `interfaces.lifecycle`) moved; every importer must update its imports. No forwarding stubs
  are provided.
- The `$ allsec-stats` alias was removed; `$ sec-stats` remains the secrets-status command.
- `LxCommandInt.fetchInteractiveInput()` now defaults to `false` — commands that read
  interactive input must opt in explicitly (BC break for downstream command authors).
- `ModuleManager.getExecutionWorkerPool()` removed entirely; use
  `getModule(WorkerPoolInt.class)` / `LxExecutionManagerInt`.
- Build and runtime floor moved to Java 27: `maven.compiler.release=27`, the
  Maven enforcer requires Java `[27,)`, and emitted bytecode is class-file
  version 71. Consumers on JDK 21–26 must upgrade their runtime or run on the
  bundled jlink runtime image.

### Added

- Universal execution management framework (`io.github.dp3510.core.execution`): workload/task/
  subtask contracts, cycle and task processors, four data strategies, sequential and parallel task
  schedulers, batch-distribution and partitioning strategies, hierarchical configuration
  resolution, cooperative cancellation tokens, lifecycle states including `STOP_REQUESTED`,
  `STOPPING` and `STOPPED`, run listeners, and the `ExecutionManagerModule` composition root
  exposed through `LxExecutionManagerInt` and `$ exe-stats`/`$ exe-status` commands.
- Performance module (`modules/perf`, `PerformanceTuningModule`): app-level and per-workload
  performance configuration, `PerfCoordinatorModule` umbrella, live performance constraints,
  memory manager with pressure machine/scope registry/temp resources, GC monitoring and
  explicit-GC policy, adaptive policy engine, headless metrics registry with per-workload series,
  metric persistence including per-task `perf.log` records, and `$ prf-stats`/`$ gc` extensions.
- Per-task logging: `TaskLogSessionControllerModule` writes `<slug>.log` and `<slug>.perf.log`
  under `tasks/`, driven by the execution engine's observability emission contract.
- `LogSessionDirectoryNaming` shared naming rules, `LogAuditSessionInfo` session model, and the
  `$ log-sessions` session listing command.
- Network failure taxonomy: `NetworkRequestStage`, typed exception classification, and detailed
  stage/attempt/target/scope error reporting through `ProcessingResult`.
- Module factory and builder registries, fixed-root module keys, and the
  `io.github.dp3510.core.core` composition root (`ModuleManagerModule`, `CoreStarterModule`,
  `CoreBootstrapModule`, `TerminalModule`, `TerminalCommandControllerModule`,
  `ConsoleControllerModule`, `LogOutputModule`, `TerminalInputStreamModule`).
- Documentation under `docs/2.0.0/`: execution, performance, logging, network, conventions
  (command naming, module orientation, progress-vs-MESSAGE reporting), migration guide, and
  per-argument reference pages.
- Test-support hook `ModuleManager.resetForTests()` / `ModuleManagerModule.resetForTests()`:
  restores the shared module registry to its post-seed state (reusing the constructor's seed
  block) so tests do not fight static registry state left by earlier classes. Test/embedded
  use only — not part of `LxModuleRegistryInt` and not a production API.
- Configurable HTTP request retry policy via five new `ClientsModule` fields and env
  variables: `HTTP_REQUESTS_RETRY_DELAY_MS`, `HTTP_REQUESTS_RETRY_BACKOFF_BASE_MS`,
  `HTTP_REQUESTS_RETRY_BACKOFF_MAX_MS`, `HTTP_REQUESTS_RETRY_JITTER_MS` (all milliseconds,
  `>= 0`, default `0`) and `HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES` (comma-separated
  `NetworkRequestStage` tags; empty means every classified failure stage stays retryable).
  `NetworkRequestSenderModule` resolves them per send from `ModuleManager.getClientsModule()`;
  a non-zero backoff base replaces the fixed delay with exponential backoff
  (`base * 2^(attempt-1)`, capped by the max), jitter adds a random offset, and a non-empty
  stage allowlist fails non-matching stages fast instead of retrying. All defaults reproduce
  the previous fixed-delay/retry-everything behavior exactly.
- Aggregate HTTP response-body budget (ur-15 / DEV-003, decision D-UR-4): new
  `HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES` env variable and
  `ClientsModule` field (long, `> 0`, default `1073741824` = 1 GiB) bounding
  the sum of concurrently buffered `InputStream` response bodies across **all**
  in-flight `HttpResponseBodyReaderModule` reads via the shared
  `HttpResponseBodyBudgetModule` reservation counter (per-chunk acquire before
  buffering, release on every exit path). The per-response
  `HTTP_RESPONSE_MAX_BODY_BYTES` cap is unchanged; an exhausted aggregate
  budget rejects the read at `[body-read]` with local cause
  `aggregate-body-budget` and WARNING status — the attempt stays retryable
  under the normal stage policy.
- Minimal OOM degraded mode (ki-10 / D4): `ModuleManager.isOutOfMemoryDetected()` flips on the
  first caught `OutOfMemoryError` (exposed via `CoreRuntimeStatus` /
  `$ runtime-status`); `RuntimeDegradedModeModule.reportOutOfMemory` emits exactly one bounded
  emergency report with a preallocated `System.err` fallback; `catch (OutOfMemoryError)` is
  wired ahead of the `Throwable`/`Exception` handlers on the execution and terminal hot paths
  so counters, permits and exactly-once claims still release; observability shed guards skip
  `ExecutionTaskLogSupport.emit*`, `PerfMetricsFacade.record*` and progress-session creation
  while degraded. Full degraded mode (memory reserve, admission freeze) remains future work.
- Opt-in cancellation abandon watchdog (ki-11 / D5): new
  `EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS` env var and
  `ExecutionModule` field (long, default `0` = disabled — bit-identical
  status quo). When `> 0`, the lazily created daemon
  `execution-abandon-watchdog` thread force-finalizes runs that stay
  unresponsive past the timeout: interrupt escalation
  (`interruptThreads=true`) → 250 ms grace → the shared `forceFinalizeRun`
  path with reason `cancellation-abandoned`. Applies to every cooperative
  cancel entry point including `FAIL_FAST` sibling cancels; exactly-once
  notification guarantees are preserved (the zombie's late completion emits
  nothing). New `ExecutionModule` constructor overload keeps the previous
  12-argument signature source-compatible.
- Universal registry framework (`io.github.dp3510.core.registry` +
  `interfaces/registry`, ur-01..ur-08): `LxRegistryInt`, `LxRegistryEntryInt` and
  `LxRegistryManagerInt` contracts with `RegistryModule`/`RegistryManagerModule`
  implementations — typed+keyed entries under one monitor, immutable entry
  metadata, ACTIVE/REMOVED tombstones, UNLOCKED/LOCKED lock states, atomic
  `RegistryMutationBatch`/`mutateUnlocked`, a bootstrap phase driven by
  `RegistryBootstrapModule`, root-registry protection gated by the
  `RegistryUnlockToken` capability, and consumer-owned NON-ROOT stores that
  self-register through `ModuleManager.registerConsumerRegistryStore`.
  The module/builder/factory registries, the terminal command registry, the
  secret store, and the execution workload registry are now backed by dedicated
  registry stores; all pre-existing public contracts keep their signatures.
- Log event interception pipeline (`tools/debugging` + `interfaces/logging`,
  ur-10/ur-11): immutable `LogEvent<T>` model plus the four stage contracts
  `LxLogEventGeneratorInt`, `LxLogInterceptorInt`, `LxLogProcessorInt` and
  `LxLogRouterInt` with `LogEventGeneratorModule`/`LogEventProcessorModule`/
  `LogEventRouterModule`/`LogEventPipelineModule` implementations, hosted by
  `LogOutputModule` (`emitEvent`, `registerLogInterceptor`,
  `unregisterLogInterceptor`).
- Structured registry-operation log events (ur-13): every registry mutation
  emits one `RegistryOperationEvent` (`RegistryOperationKind`, 12 kinds)
  through the log pipeline; read paths, seed batches and test-support clears
  deliberately emit nothing.
- Root protection modes and token-based root mutation (core-2.0 stage 1,
  section 03): `RootProtectionMode` (`STRICT_PROTECTION` fail-safe default /
  `DYNAMIC_ACCESS`) is selected once inside `RegistryBootstrapModule.completeBootstrap()`
  and latched into `RegistryManagerModule` — same-mode re-selection is idempotent,
  different-mode and post-`COMPLETED` selection are rejected, and the mode only
  gates post-bootstrap token issuance (`isRootTokenIssuancePermitted`). Every
  `core-root` mutation now requires an `LxTokenInt` scoped to the registry id —
  `UNLOCK` for `requestUnlock(token)`, `WRITE` inside the atomic
  `mutateUnlocked(token, batch)` window — minted through
  `RegistryBootstrapModule.issueRootUnlockToken()` under the registered
  `registry-unlock` token type (`RegistryUnlockTokenTypeModule`, scope
  `{UNLOCK, WRITE}` on `core-root`, reusable until revoked, capped by
  `ROOT_PROTECTION_MAX_ACTIVE_TOKENS`, default `8`). The specialized
  `RegistryUnlockToken` class is removed in favor of the universal token
  infrastructure (`TokenManagerModule`, `LxTokenManagerInt`). New env vars:
  `ROOT_PROTECTION_MODE`, `ROOT_PROTECTION_MAX_ACTIVE_TOKENS`.
- CORE log-event category (core-2.0 stage 1, section 03): `LogEvent` carries a
  `LogEventCategory` (`ROUTINE`/`CORE`) orthogonal to `LogStatus` severity.
  CORE-category events — registry operations, protection-mode selection,
  module-registry management ops, lifecycle state changes, shutdown steps, and
  token lifecycle (`CoreOperationEventEmitter`, retagged
  `RegistryOperationEventEmitter`/`TokenOperationEventEmitter`) — are created
  regardless of display config, bypass the all-channels-off processor
  suppression, and route only through the dedicated toggles
  `DEBUGGING_MODULE_CORE_EVENT_OUT_PUT` (console) and
  `FILE_LOGGING_CORE_EVENT_OUT_PUT` / `FILE_LOGGING_CORE_EVENT_FILE_NAME`
  (dedicated `core-events.log` audit file in every `FILE_LOGGING_MODE`,
  immediate flush). `LxLogSinkInt` gained a 4-arg `print` overload carrying the
  category; existing sinks keep working through the default delegation.
- Universal module security contract and polymorphic token infrastructure
  (core-2.0 stage 1, section 02 / AUD-002): new `interfaces/security` package —
  `LxModuleSecInt` (opt-in protection contract: `ModuleProtectionState`,
  LOCK/UNLOCK/PROTECT/UNPROTECT transitions, the `checkPermission` pre-execution
  gate), `LxSecurityPolicyInt` decision SPI (`OpenSecurityPolicyModule` default,
  `TokenAuthorizationPolicyModule`, `RootRegistrySecurityPolicyModule`),
  `LxTokenInt`/`LxTokenManagerInt`/`LxTokenScopeInt`/`LxTokenSecretInt`/
  `LxTokenTypeInt` plus the `SecurityOperationKind`, `SecurityTokenState` and
  `ModuleProtectionState` enums. New `security/` implementations:
  `TokenManagerModule` (seeded typed module behind
  `ModuleManager.getTokenManager()`; atomic issue/validate/revoke under one
  `TOKEN_LOCK`, lazy expiry, per-type active-token limits, single-use consume,
  `char[]`-only secret handling with constant-time compare), `TokenModule`,
  `TokenRecordModule`, `TokenScopeModule`, `TokenSecretModule`,
  `RegistryUnlockTokenTypeModule` (`registry-unlock` type), and the
  `TokenOperationEvent`/`TokenOperationKind`/`TokenOperationEventEmitter`
  audit triple. `RegistryModule` and `ModuleManagerModule` expose their
  `LxModuleSecInt` surface through `getSecurityContract()` views
  (`ModuleManager.getModuleRegistrySecurity()`); the privileged registry
  paths (`requestUnlock(LxTokenInt)`, `mutateUnlocked(LxTokenInt, batch)`)
  now take universal tokens instead of the removed `RegistryUnlockToken`
  capability class. User-defined token types are first-class via
  `LxTokenManagerInt.registerTokenType`.
- Per-module custom-configuration switches: twelve new optional boolean
  environment variables (`MAIN_MODULE_IS_CUSTOM`, `DEBUGGING_MODULE_IS_CUSTOM`,
  `FILE_LOGGING_IS_CUSTOM`, `EXECUTION_MODULE_IS_CUSTOM`,
  `PERFORMANCE_MODULE_IS_CUSTOM`, `PERF_MODULE_IS_CUSTOM`,
  `ROOT_PROTECTION_IS_CUSTOM`, `SECURITY_MODULE_IS_CUSTOM`,
  `TERMINAL_PROGRESS_IS_CUSTOM`, `CLIENTS_MODULE_IS_CUSTOM`,
  `NETWORK_MODULE_IS_CUSTOM`, `VAULT_MODULE_IS_CUSTOM`) gate each env module
  builder. Absent or `true` preserves the existing behavior; `false` ignores
  every custom environment variable of that module and builds it with pure
  defaults; an invalid value fails the module build.
- Core bootstrap failsafe mode: new optional `MAIN_MODULE_FAILSAFE_MODE`
  boolean env variable (default `false`) and `MainModule.FAILSAFE_MODE` field.
  When `true`, any core bootstrap failure — both the `CoreStarterModule`
  error-result path and the `CoreBootstrapModule` exception path — engages the
  shared `TerminalKeepAliveModule.ensureNonDaemonTerminalAlive()` helper: the
  `TERMINAL` module is initialized non-daemon, or an existing inactive terminal
  is upgraded to non-daemon **in place** (preserving its command registry), and
  started regardless of the `startTerminal` flag, a `WARNING` is logged, and the
  original failure `ProcessingResult` is returned unchanged. The non-daemon
  input loop pins JVM exit, so the operator keeps a fully workable terminal
  while the core lifecycle stays `FAILED`. The flag is re-read from the
  environment at failure time inside `CoreBootstrapModule.tryFailsafeTerminalKeepAlive`,
  so it still applies when `MainModule` itself failed to build.
- Failsafe mode now also suppresses `ShutdownControllerModule.shutdown(status)`
  with `status != 0` while the bootstrap window is open — gated by the new
  one-way `ModuleManager` markers `KEEP_ALIVE_TERMINAL_ENGAGED` (set by the
  keep-alive helper before `start()`) and `NORMAL_TERMINAL_SESSION_ESTABLISHED`
  (set by a real `TerminalModule.start()` only while the keep-alive is not
  engaged). Once a normal terminal session exists the failsafe suppression is
  permanently inert; a survived keep-alive keeps it for the session. A
  suppressed call returns a `WARNING` result, never claims the shutdown latch,
  runs no teardown and no `SHUTDOWN_HANDLER`, and leaves `SHUTDOWN_RESULT` null
  so a later `shutdown(0)` still works; `status == 0` is never suppressed.
- Survivable never-terminate mode: new optional `MAIN_MODULE_NEVER_TERMINATE_MODE`
  boolean env variable (default `false`). When `true`, every
  `ShutdownControllerModule.shutdown(status != 0)` is suppressed for the app
  lifetime through the same keep-alive-gated path — no latch claim, no
  lifecycle marks, no teardown, no `System.exit` — while `status == 0`
  (`$ terminate`, `stop()`, `GracefulStop`) always runs the full sequence. The
  flag is read at shutdown-call time via `ModuleManager.getEnvironment()`;
  suppression additionally requires `TerminalKeepAliveModule`'s ensure to
  succeed, and `MAIN_MODULE_NEVER_TERMINATE_MODE` subsumes
  `MAIN_MODULE_FAILSAFE_MODE` when both are set.
- Default-preset fallback for module builds: new optional
  `CORE_DEFAULT_PRESET_FALLBACK` boolean env variable (default `false`) and a
  new `LxBuildableInt.buildDefaultPreset()` default method (returns an
  "unsupported" error; BC-safe). When enabled, a failed `build()` inside the
  core module groups (`buildBasicModules`/`buildAdditionalModules`) falls back
  to the builder's factory-default preset — all twelve env builders override
  `buildDefaultPreset()` with an empty-environment rebuild — placing the module
  with a `WARNING` naming its key while the original failure keeps its `ERROR`
  logs. **No module is excluded**: a `main-module` fallback produces
  `CORE_AUTO_START=false` and skips the full bootstrap, and security-posture
  defaults can weaken `vault-module` (`VAULT_MODULE_USE=false`) and `network-module`
  (`NETWORK_MODULE_SSL_ENABLED=false`/`NETWORK_MODULE_MTLS_ENABLED=false`). Builders without preset support
  (e.g. the HTTP client builders) keep the original failure; scope is the L0
  core groups only.
- `TerminalModule.ensureNonDaemon()`: new synchronized pre-start API that
  flips the daemon flag in place (rejected while the terminal thread is alive,
  idempotent) so an existing terminal — including its command registry — can be
  upgraded to non-daemon instead of replaced; `daemonThread` is now `volatile`.
- File-logging file names now own the `.log` suffix: `FileLoggingModule`
  normalizes `FILE_LOGGING_ALL_IN_ONE_FILE_NAME`,
  `FILE_LOGGING_CORE_EVENT_FILE_NAME` and
  `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME` through
  `FileLoggingModule.ensureLogFileSuffix`, appending `.log` when the
  configured value lacks it (any letter case). The env builder validates the
  raw name but runs the differ-checks on the normalized names, so `core` and
  `core.log` collide as before. Extensionless values previously produced files
  the `*.log`-based audit and session scanners could not see; they now resolve
  to the suffixed file. Note: an existing extensionless configuration starts
  writing to the new `*.log` file name on the next run — old extensionless
  files are left untouched.

- Survivable-liveness hardening (`core-survivable-liveness`): when
  `MAIN_MODULE_FAILSAFE_MODE` or `MAIN_MODULE_NEVER_TERMINATE_MODE` is set,
  `CoreStarterModule` engages the new `JvmLivenessSentinelModule` right after
  `BASIC_STARTED` — a single-flight non-daemon `jvm-liveness-sentinel` thread
  that pins the JVM for the app lifetime so a `main()`-return cannot exit the
  process while a survivable mode demands it stays alive. The sentinel never
  initiates an exit (invisible to `shutdown(0)`, `terminate()`, `$ g-stop`,
  `Runtime.halt`) and exits on interrupt or `SHUTTING_DOWN`/`TERMINATED`;
  `ModuleManager.resetForTests()` stops it for test isolation.
  `MAIN_MODULE_NEVER_TERMINATE_MODE` now also engages the non-daemon terminal
  keep-alive at bootstrap so the operator terminal actually works after
  `main()`-return (a keep-alive failure logs `WARNING` and never fails
  bootstrap), and `ShutdownControllerModule` gained the additive
  `terminate()` bypass — the named intentional-terminate entry used by `$ terminate`
  and `stop()` — which skips survivable-mode flag verification unconditionally
  (`shutdown(0)` keeps its immediate-claim behavior for BC). Suppression
  semantics are otherwise unchanged: NEVER_TERMINATE still suppresses every
  `status != 0` shutdown for the app lifetime and FAILSAFE only during the
  bootstrap window; an already-engaged keep-alive keeps NEVER_TERMINATE
  suppressing even when a fresh ensure re-invoke fails (the engaged marker is
  an engagement latch, not a liveness check), while FAILSAFE still requires a
  fresh keep-alive success per suppressed call. `TerminalModule.start()` now
  latches `NORMAL_TERMINAL_SESSION_ESTABLISHED` only for non-daemon sessions,
  so a daemon start can no longer close the failsafe suppression window early.
- `--opt` terminal meta flag: `<command> --opt` prints a compact argument table
  (name + description) as a short alternative to `--help`.
- New env knobs: `TERMINAL_MAX_CONCURRENT_COMMANDS` (default 32, fail-fast permit
  gate for command threads), `EXECUTION_MODULE_BATCH_QUEUE_CAPACITY` (1024) and
  `EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS` (30000) bounding the workload batch
  distributor (block-with-timeout then fail-fast), `MODULE_BUILDING_IS_CUSTOM`.
- New stats commands `$ tok-stats`, `$ root-stats`, `$ filelog-stats`;
  `$ exe-stats` gained an execution-configuration section; `$ all-stats` now
  includes the terminal configuration section.
- `ConsoleControllerModule.refreshTerminalWidth()` /
  `TerminalInputStreamModule.refreshTerminalWidth()` for on-demand terminal
  width re-probe; the footer hierarchy invariant (metrics → progress →
  completion → input) is codified by byte-level tests.
- Five new jcstress scenario classes covering the terminal command controller,
  command input stream, progress display coalescing, metrics registry eviction,
  and file-log sink close/overflow races.
- jlink custom-runtime tooling (`tools/jlink/build-runtime.sh`, opt-in
  `jlink-runtime` Maven profile, `expl/jlink-runtime/` example): produces a
  stripped self-contained JDK 27 runtime image (JDK modules only — the app and
  its dependencies stay on the classpath), measured 44 MB uncompressed / 24 MB
  zipped on Temurin 27.0.1.1. Consumers need no local JDK/JRE; the zipped image
  ships as a release artifact. Docs: `docs/guides/integration/jlink-runtime.md`.
- `expl/jlink-runtime/` consumer example proving `CoreBootstrapModule` boots on
  the jlink image (`run-with-runtime.sh` end-to-end smoke).

### Changed

- Relicensed from GPLv2 to the Apache License, Version 2.0.
- Progress reporting convention: progress-style output renders as nested progress bars;
  `LogStatus.MESSAGE` is reserved for genuine milestones. Documented in
  `docs/2.0.0/usage/progress-and-messages.md`.
- `NetworkRequestSenderModule` retry notices now log at `WARNING` instead of `MESSAGE`.
- `ModuleManager` is a thin static facade over `ModuleManagerModule`; module accessors use the
  `getXModule`/`setXModule`/`initXModule` naming.
- `CommandSetter` is now `CommandSetterModule` with grouped command registration; new commands
  include `$ exe-stats`, `$ exe-status`, `$ log-sessions` and the interactive `$ log-audit`.
- `EXECUTION_MODULE_MAX_WORKLOADS` ceiling semantics are now enforced atomically: a positive
  value is a hard ceiling (overshooting `runWorkload` calls are rejected), and `<= 0` in a
  programmatically built `ExecutionModule` means unlimited concurrent workloads — previously
  `0` rejected every run. The env builder still requires `>= 1`, so unlimited is reachable only
  programmatically.
- Cancellation interrupt escalation is now functional: engine task-run worker threads register on
  their cancellation token, so `requestCancellation(reason)` and the shutdown escalation phase
  actually interrupt tracked threads. Previously the tracking machinery was never wired and
  escalation was inert. Cooperative polling remains the primary mechanism; tasks ignoring
  interrupts are unaffected.
- Closed perf metric scopes are evicted from `PerfMetricsRegistryModule` on `closeScope` after
  the scope-summary is persisted — closed scopes are no longer queryable via
  `fetchSeriesSnapshot`/`fetchAllSeriesSnapshots` (they previously stayed queryable until
  unregistered). This bounds registry growth for per-task scope keys.
- Fixed-root module registry is hardened: `storeFixedRootModule` validates fixed-root
  type/key pairs and rejects `null` modules instead of clearing fixed-root entries;
  `LxProgressControllerInt` is now a fixed-root type whose typed and keyed
  `terminal-progress-controller` entries are written atomically. Consumer calls that previously
  mutated or cleared fixed roots through the registry are now rejected with `WARNING`.
- Remote Vault secret loading (`NetworkSecretsLoaderModule.fetchSecrets`) now honors three new
  per-client fallback flags — `CUSTOM_HTTP_CLIENT_FALLBACK_ENABLED` and
  `DEFAULT_HTTP_CLIENT_FALLBACK_ENABLED` (default `true`), and
  `TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED` (default `false`, secure opt-in). Setting a
  flag to `false` excludes that client from the fallback chain. Behavior change: the insecure
  trust-everything client is no longer an implicit fallback — it is only tried when
  `TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED=true` is set explicitly; an unconfigured
  deployment (missing or non-`ARE_SET` `CLIENTS_MODULE`) also excludes it.
- Execution run state is now single-sourced (ki-12 / D6): `WorkloadRun.getState()` and
  `TaskRun.getState()` derive from the bound `LifecycleControllerInt` instead of a volatile
  mirror field. `setState` was removed from both engine-internal models and
  `TaskRun.trySetTerminalOutcome` no longer takes a lifecycle-state argument; unbound instances
  (tests, hand-built descriptors) fall back to the recorded outcome. The scheduler's
  `taskRunStates` bookkeeping (`ExecutionSchedulerInt.fetch*`/`mark*`) is formally a
  diagnostic-only projection — lifecycle truth remains `fetchWorkloadStates()` plus listener
  events.
- File logging writes are now asynchronous: `FileLoggingControllerModule` installs
  `AsyncFileLogSinkModule`, an ordered bounded-queue wrapper (capacity 8192, blocking-put
  backpressure) drained by a dedicated daemon writer thread, so blocking file I/O no longer
  runs inside `LogOutputModule`'s output lock. Per-file line order is unchanged; orderly
  shutdown still drains the queue before the run directory is renamed, while a hard JVM kill
  can now lose the queued-but-unwritten tail.
- `ProcessingResult` emission is rewired through the log event pipeline
  (ur-11): the constructor builds a `LogEvent` carrying its own `createdAt`
  and routes it through interceptors → processor → router inside
  `LogOutputModule`. Console/file output stays byte-identical and all
  `*_OUT_PUT`/`FILE_LOGGING_*` toggles keep their semantics; `*WithoutOutput`
  factories still emit nothing. Interceptor errors drop the event and
  processor errors suppress it — new failure modes that did not exist when
  emission was a direct `print` call.
- Registry stores expose concrete `getRegistryStore()` accessors on
  `ModuleManagerModule`, `TerminalModule`, `SecretManagerModule`,
  `ExecutionManagerModule`, `BuilderRegistry` and `ModuleFactoryRegistry`
  for inspection/test use — they bypass facade guards and secret-lock
  discipline; production code should use the `Lx*Int` contracts instead.
- `SecretManagerModule.put("", secret)` is now rejected with an `ERROR`
  result: the universal keyed store refuses empty keys, where the previous
  `ConcurrentHashMap` silently stored them (ur-07).
- `storeFixedRootModule` now validates declared fixed-root type↔key pairs
  atomically (ur-06, DEV-002): mismatched or undeclared pairs that were
  previously accepted are rejected with `WARNING`, and the typed+keyed
  write is a single all-or-nothing `RegistryMutationBatch`.
- Registry mutations emit one structured `RegistryOperationEvent` log
  record each (ur-13): routed line text and volume are unchanged, but the
  event payload type is new for custom `LxLogSinkInt` consumers.
- Registry-backed stores add log volume on existing paths: terminal
  command registration now emits the store's `register()` result per
  `placeCommand` (~30 extra INFO lines at startup), and a duplicate
  workload registration emits the store's WARNING plus the module's ERROR
  (two lines where the CHM path emitted one).
- `SecretManagerModule` mutations now propagate the backing store's
  result honestly (ur-07): under a LOCKED consumer store `put`/`remove`/
  `clear` fail with an error and keep the secret ACTIVE (the displaced
  array is not zeroed), and `useAndClear` on a rejected removal skips the
  action entirely — previously CHM mutations always reported success.
  Unreachable through the public API today (consumers cannot lock the
  store); documented for completeness.
- `LxSecretStoreInt` Javadoc and the secrets-management docs now state the
  actual copy semantics — `put` stores a defensive copy of the caller's
  input array (never retained) and `get` returns a defensive copy — replacing
  the earlier reference-semantics claim (BUG-003).
- Docker preset renamed `docker/java-21` → `docker/java-27`
  (`eclipse-temurin:27-jdk` image); all path references, docs mirrors, and
  environment-example comments updated.
- JDK 27 behavior notes (no core code changes required): G1 GC improvements
  (JEP 523) are transparent — core references no GC names; TLS 1.3
  post-quantum hybrid key exchange (JEP 527) is negotiated transparently via
  `javax.net.ssl`; compact object headers (JEP 534) shrink heap footprints
  ~10–20% — percent-based `PERF_*` thresholds self-adjust, absolute-byte
  monitoring should be re-baselined.
- Java 27 feature audit outcomes: Stream Gatherers (JEP 485) audited and
  rejected (no `java.util.stream` pipelines in `core/src/main`); Scoped Values
  (JEP 506) audited to a no-op (no `ThreadLocal` hot path — context already
  propagates via immutable parameters); virtual threads evaluated and deferred
  (platform-thread worker naming/priority/`ThreadLocal` semantics are a
  consumer-visible contract); Vector API (JEP 537, incubator) deferred —
  `--add-modules jdk.incubator.vector` would break the plain-jar contract
  (revisit triggers recorded in `docs/guides/migration.md` §12).
- GitHub CI now builds and tests on Temurin Java 27
  (`actions/setup-java` `java-version: '27'`) in both the verify and the
  dependency-check lanes, matching the new build floor.

### Fixed

- `ExecutionCancellationToken.checkpointVersion` increments are now atomic — `awaitCheckpoint`
  waiters can no longer miss a checkpoint under concurrent `checkpoint()` bursts.
- `ExecutionManagerModule` run admission is atomic and post-registration escapes roll back the
  capacity slot, `activeRuns` entry, and completion latch without leaking slots or firing consumer
  notifications.
- `SecretManagerModule.put` zeroes the previously stored secret on rotation, and all
  fetch/mutate paths are serialized so `get`/`use`/`useAndClear` can never return a partially
  zeroed array.
- HTTP response bodies are bounded by the new `HTTP_RESPONSE_MAX_BODY_BYTES` env variable
  (`ClientsModule`, default 1 GiB). Exceeding the cap fails the request with a `body-read`-stage
  `response-body-size-limit` error; the partial body is discarded and never returned as success.
- `GcControllerModule` rate-limit check-and-record (cooldown, window size, allow-time recording)
  now runs inside one lock — concurrent `evaluateGcRequest` callers can no longer exceed
  `PERF_GC_REQUEST_MAX_PER_WINDOW` or bypass `PERF_GC_REQUEST_COOLDOWN_MS`.
- Terminal command dispatch and the terminal input loop now catch `Throwable`: an `Error` thrown
  by a command's `processing()` is logged and cleaned up on the command thread instead of killing
  it unlogged, and an `Error` in input routing can no longer kill `terminal-thread`. No
  `ProcessingResult` is constructed inside `COMMAND_LOCK`.
- `GcMonitorModule` and `MemoryCaptureModule` now resolve platform MXBeans (and the default
  allocation probe) when an injectable dependency is `null` — "not provided" yields a functional
  module instead of an empty collector/capture list, while an explicit empty collection stays
  respected as the intentional "absent" degrade. This fixes the production path where
  `GcControllerModule`'s convenience constructors forwarded `null` GC beans and every
  `buildSnapshot()`/notification registration saw zero collectors.
- `ShutdownControllerModule.shutdown` isolates every step (execution drain, performance monitor,
  perf module, file logging, shutdown handler): a failing step can no longer skip the remaining
  cleanup or JVM exit, and the aggregate result reports the failure. `WARNING`-level step results
  stay non-fatal.
- `LogEventRouterModule` console gating: `LogEventCategory.CORE` events now require **both**
  `DEBUGGING_MODULE_CORE_EVENT_OUT_PUT` **and** the per-status `*_OUT_PUT` toggle for their
  `LogStatus` — previously the dedicated toggle alone decided console output, so
  `DEBUGGING_MODULE_INFO_OUT_PUT=false` still printed `[INFO]`-prefixed management lines
  (registry stores, module sets, lifecycle marks). The dedicated file channel is unchanged:
  CORE-category events still route to `FILE_LOGGING_CORE_EVENT_FILE_NAME` gated only by
  `FILE_LOGGING_CORE_EVENT_OUT_PUT`.
- The trust-everything `HttpClient` (`TrustEveryOneHttpClientBuilder`) now genuinely bypasses
  **both** TLS chain-of-trust **and** hostname/SAN verification: the builder constructs the new
  `TrustEveryOneHttpClientImpl` (`tools/network`), a `java.net.http.HttpClient` subclass backed
  by OkHttp whose trust-all `X509TrustManager` and always-true `HostnameVerifier` replace the
  previous JDK client — which always enforced HTTPS SAN/hostname verification even with endpoint
  identification disabled, so the old build was never actually trust-all. The SEC-001 double
  opt-in (`BUILD_TRUST_EVERY_ONE_HTTP_CLIENT` + `TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE`), the
  `SECURITY`-level build/use logs, and the configured TLS version pin (now
  via the OkHttp `ConnectionSpec`) are unchanged. (The `DEFAULT` and `CUSTOM`
  clients were subsequently migrated
  onto the same OkHttp transport — see `okhttp-http-clients` below; they are
  no longer plain JDK clients.) Documented adapter limitations: response bodies are fully buffered before the
  caller's `BodyHandler` sees them, `HttpResponse.sslSession()` returns empty, HTTP/2 push
  promises are unsupported, the returned `CookieManager` is not wired into the transport, and
  redirects are never followed (`Redirect.NEVER` parity). New compile dependency
  `com.squareup.okhttp3:okhttp-jvm:5.5.1`.
- Terminal session capture can no longer persist secrets: every capture kind
  (command, continuation, command-answer, invalid, approval-answer) passes
  spec-aware masking plus `SecretScrubber`; parser error echoes are scrubbed;
  approval answers get the same sensitive-flag masking as command lines.
- Unbounded resident state eliminated: progress `FINALIZED_SESSION_IDS`,
  workload batch queue, per-scope metric names, registry REMOVED tombstones,
  cancellation-token checkpoint hooks, stream-failure queue, and continuation
  line length are all bounded with declared overflow policies.
- Lock discipline: consumer progress-renderer callbacks and `ProcessingResult`
  construction moved out of `DISPLAY_LOCK`/`COMMAND_LOCK`/`INPUT_LOCK`;
  file-log sink declares per-category overflow (CORE blocks, ROUTINE
  drop-oldest) instead of blocking console output under `OUTPUT_LOCK`.
- `FILE_LOGGING_ENABLED=true` with unset `FILE_LOGGING_BASE_DIRECTORY` now
  fails with a clear error instead of creating a `not-set/` directory.
- Stale `clearFooterBlock()` after teardown `commitFinal` eliminated
  (`footerBlockVisible` guard in the progress display coalescer).
- Command thread creation is capped by `TERMINAL_MAX_CONCURRENT_COMMANDS`;
  slot claim, scanner install, and stream clear no longer run inside
  `COMMAND_LOCK`.

### Security

- Token scope is now an immutable snapshot (AUD-SEC-001): `issueToken`
  normalizes any caller-supplied `LxTokenScopeInt` into a built-in
  `TokenScopeModule` shared by the record and the handle, so mutating a
  foreign scope object after issuance can no longer alter the token's
  effective privileges; a normalized scope with a null/empty target id or
  operation set now rejects issuance with `scope-rejected`.
- All user-defined token SPI now runs outside `TOKEN_LOCK` (AUD-SEC-003):
  issuance callbacks (`validateScope`, the per-call `getMaxActiveTokens`,
  scope getters) execute in a lock-free phase, the cheap type scalars
  (secret length, default TTL, single-use) are bound once at
  `registerTokenType`, and `validateToken` splits into a lock-free preview —
  `authorizeUse`, `getSecret()`/`useSecret`, and the secret compare — followed
  by a `TOKEN_LOCK` commit that re-verifies record identity, the new record
  `VERSION` epoch, and `ACTIVE` state. Any interleaved revoke/consume/expiry
  transition now denies validation with the new `state-changed` audit detail
  (transitions caught by the `ACTIVE`/lazy-expiry rechecks deny `not-active`);
  revocation-vs-validation and consume-vs-validation linearization are
  preserved, and a blocking callback stalls only its own call.
- Documented the token trusted-identity boundary (AUD-SEC-002): the `owner`
  argument of `LxTokenManagerInt.issueToken` and the `revoker` argument of
  `revokeToken`, `revokeTokensForTarget`, and the impl-only
  `registerPrivilegedRevoker` are unauthenticated claims verified only for
  internal consistency (owner equality or privileged-set membership);
  supplying truthful identities is the composition root's responsibility and
  `TokenManagerModule` stays identity-provider-independent.
- Closed the generic-mint path to root unlock (FINAL-SEC-004, hybrid
  disposition): `LxTokenTypeInt` gained the `isPubliclyIssuable()` default
  method (bound once at registration); public `issueToken` now rejects
  non-publicly-issuable types with `type-not-issuable`, and public
  `registerTokenType` rejects the reserved `registry-unlock` id with
  `reserved-type-id` (anti-squat). Privileged issuance and registration are
  impl-only (`issuePrivilegedToken`, `registerPrivilegedTokenType`) and bind
  a `PRIVILEGED_TYPE_TOKEN` stamp onto issued `TokenModule` handles; on ROOT
  registries, `UNLOCK`/`WRITE` now additionally requires that stamp, so a
  publicly registered permissive type can no longer mint a root-capable
  credential regardless of its declared scope. Custom token types keep every
  non-root capability. Module replacement (`ModuleManager.replaceModule`)
  remains a documented trusted-JVM operation — `STRICT_PROTECTION` is not a
  sandbox against hostile in-process code.
- Moved registry token applicability resolution before `MUTATION_LOCK`
  (FINAL-SEC-002): `requestUnlock(token)`, `mutateUnlocked`, and
  `applySeedBatch` now evaluate `isUnlockTokenApplicable` (scope binding
  plus the ROOT privileged-type stamp check) before acquiring the registry
  monitor, so foreign `LxTokenInt`/`LxTokenScopeInt` implementations never
  run user code inside the critical section; deny details are unchanged.
- Recorded the FINAL-SEC-003 Model A disposition for token identity trust:
  `owner`/`revoker` strings are trusted claims — recorded and compared
  verbatim, never independently authenticated — and the privileged channel
  (`registerPrivilegedRevoker`, `registerPrivilegedTokenType`,
  `issuePrivilegedToken`) stays impl-only on the concrete
  `TokenManagerModule`, reachable only by an in-process cast.
  `RegistryBootstrapModule.issueRootUnlockToken` is documented as the
  authorized production caller for privileged token operations and the
  designated composition-root site for privileged-revoker registration.
  Contract tests now pin the impl-only surface (`SecurityContractsTest`) and
  the verbatim-claim revocation semantics (`TokenManagerModuleValidationTest`).
  No behavior change — documentation and test coverage only.
- Session-capture and approval-answer paths scrub/mask secret material before
  persistence (invalid lines, continuation fragments, interactive answers);
  comments document framework-forced String residuals (Spring `Ssl`, Vault
  response bodies) and the trust-every-one TLS fallback risk.

### lifecycle-hardening (Areas 4-5)

Shutdown teardown walk, ownership model, `ABANDONED` run vocabulary, cancel
acknowledgement, abandoned-run observability, and leaked-permit accounting
(plan/lifecycle-hardening, steps b-01..b-07).

#### Breaking

- `ABANDONED` was added to `ExecutionLifecycleState`, `TaskRunOutcome` and
  `WorkloadOutcome`. Force-finalized runs — abandon-watchdog timeouts
  (`cancellation-abandoned`), shutdown drain exceeded
  (`shutdown-drain-exceeded`), and registered `runWorkload` dispatch escapes — now record
  `ABANDONED`, never `FAILED`: the outcome is a declaration that the run was
  declared terminal while its worker may still be executing, not a claim of
  physical termination. `onWorkloadFinished`/`WorkloadRunResult.outcome`,
  `fetchWorkloadStates()` snapshots, and the `workloads.*`/`tasks.*` outcome
  counters (`*.abandoned`, never `*.failed`) may therefore report `ABANDONED`
  where `FAILED` appeared before. `FAILED` remains reserved for paths where no
  live worker ever existed (admission rejection, pre-dispatch failures).
- `WorkloadStateSnapshot`'s constructor gained three trailing fields —
  `cancelRequestedAtNanos`, `cancelAcknowledgedAtNanos`,
  `lastCheckpointLocation` — breaking direct constructor callers (snapshot
  consumers should use the getters or `fetchWorkloadStates()`).
- `AppActivityControllerModule.stop()` is now re-entrant per the hardened
  `LxStoppableInt` contract: a second call returns success instead of
  re-running teardown.
- `LxStoppableInt.stop()` contract hardened (documentation-level):
  implementations MUST now be idempotent, re-entrant (including concurrent and
  post-failure calls), and MUST NOT block indefinitely — the shutdown teardown
  walk invokes `stop()` on every discovered implementor without per-module
  guards, and a module may observe `stop()` twice in one shutdown.

#### Added

- `LxTeardownInt` (`interfaces.lifecycle`) extends `LxStoppableInt` with
  `teardownOwnership()` (`TeardownOwnership`: `APP`, `CORE_INFRA`,
  `EXTERNAL`) and `teardownOrder()` (default `0`, lower runs first). The
  shutdown sequence gained a registry-driven **teardown walk** step
  (`TeardownWalkModule`): `ModuleManagerModule.snapshotModules()` captures an
  immutable registry snapshot, candidates are classified by
  `TeardownCandidate`, and `stop()` runs APP-first then CORE_INFRA,
  `teardownOrder()` ascending, reverse registration order (LIFO) within a
  class — `EXTERNAL` modules are audit-logged but never invoked. A stoppable
  module that never migrated to `LxTeardownInt` is classified `CORE_INFRA`
  order `0` with a one-time WARNING. Candidates are deduplicated by instance
  and every `stop()` gets per-module failure isolation.
- Shutdown teardown coverage (previously surviving resources, research
  G4.3/G4.4/G4.6): `NetworkRequestSenderModule.stop()` drains and shuts down
  the lazily created body-reader executor bounded by the new
  `HTTP_BODY_READER_SHUTDOWN_DRAIN_MS` env var (default `5000`);
  `SecretManagerModule.stop()` zeroes every stored `char[]` in place and
  `TokenManagerModule.stop()` sweeps all token-record secrets and issued
  handle copies under `TOKEN_LOCK`; `ExecutionManagerModule.stop()` releases
  the abandon watchdog, the app-activity subscription
  (`LxAppActivityInt.unsubscribe` — pre-existing interface, no BC break), and
  the JVM shutdown hook; `ExecutionWorkerPoolModule.stop()`,
  `ExecutionMetricsRegistryModule.stop()` (bounded series maps cleared),
  `AppActivityControllerModule.stop()` (watchdog + listener sweep),
  `TerminalProgressControllerModule.stop()` (open sessions interrupted),
  `TerminalModule`, `TerminalKeepAliveTeardownModule`,
  `JvmLivenessSentinelTeardownModule`, and `LogOutputTeardownModule`
  (`LogOutputModule.shutdownAsyncChannels()` — bounded console sink + route
  dispatcher) all participate in the walk. Module registries themselves,
  `CoreLifecycleStatus`/`APP_VERSION`/`OUT_OF_MEMORY_DETECTED`/keep-alive
  latches, and the abandoned-run registry deliberately survive (freeze ≠
  clear).
- `LxExecutionManagerInt.fetchAbandonedRuns()` — new **default** method
  returning an empty success list so foreign implementations stay
  source-compatible; `ExecutionManagerModule` overrides it with the bounded
  `AbandonedRunRecord` audit registry (abandon reason/timestamps, declared
  open worker-bound slots, uncapped late-arrival count plus a bounded
  `MAX_LATE_OUTCOMES_PER_RUN = 16` forensic sample, `isWorkerObservedComplete`).
- `EXECUTION_MODULE_ABANDONED_RUNS_MAX` env var / `ExecutionModule` field
  (int, default `1024`, `>= -1`): cap of the abandoned-run audit registry —
  `0` disables retention, `-1` is an explicit unbounded-residency opt-in,
  overflow evicts oldest-by-`abandonedAtNanos` (FIFO).
- Cancellation acknowledgement vocabulary: `WorkloadStateSnapshot` now
  carries `cancelRequestedAtNanos` (first cooperative cancel request),
  `cancelAcknowledgedAtNanos` (first engine-observed checkpoint/poll — `0`
  means "requested, never observed"), and `lastCheckpointLocation`, all
  readable via `fetchWorkloadStates()`. First observation hops the lifecycle
  `STOP_REQUESTED → STOPPING` (`cancel-acknowledged`) via the new
  `LifecycleControllerInt.recordCancellationObservation` **default** method.
- Abandoned-run observability and leaked-permit accounting:
  `ExecutionWorkerPoolModule` tracks held permit units of abandoned owners —
  gauges `execution.permits.leaked.units` (self-heals as zombies release)
  and `execution.permits.leaked.total` (monotonic) on the global metrics
  scope, plus `getLeakedPermitUnits()`/`getTrackedAbandonedOwnerCount()`;
  metric `execution.cancellation.escalation.degraded` counts foreign-token
  escalation degradation (one WARNING per run). `$ exe-stats` gained the
  "Abandoned audit" rows (`RUNS`, `DECLARED_OPEN_SLOTS`,
  `LATE_OUTCOMES_OBSERVED`, `WORKER_OBSERVED_COMPLETE`,
  `OLDEST_ABANDON_AGE_MS`), the "Cancellation" requested/acknowledged/
  unacknowledged split, `LEAKED_PERMIT_UNITS`/`ABANDONED_OWNERS` pool rows,
  and the `EXECUTION_MODULE_ABANDONED_RUNS_MAX` configuration row.

#### Fixed

- G4.1 — the shutdown teardown surface is no longer hard-coded to four
  modules: every registered `LxTeardownInt`/`LxStoppableInt` module is
  discovered through the registry snapshot and stopped polymorphically.
- G4.2 — a formal ownership model (`TeardownOwnership`) now orders teardown:
  consumers (`APP`) release holds on providers (`CORE_INFRA`) while the
  infrastructure is still alive.
- G4.3 — token and secret-store `char[]` material is wiped at shutdown
  (Area-5 gap coverage for secret hygiene on non-exiting shutdowns).
- G4.4 — the HTTP body-reader executor is released at shutdown with a bounded
  drain (`HTTP_BODY_READER_SHUTDOWN_DRAIN_MS`).
- G4.5 — per-module `stop()` idempotence is now contractual on
  `LxStoppableInt`/`LxTeardownInt` and implemented across the migrated modules.
- G4.6 — the execution manager's JVM shutdown hook, app-activity
  subscription, and abandon watchdog are symmetrically removed at teardown.
- Area-5 gap 1 — force-finalized runs are recorded `ABANDONED`, not `FAILED`
  (see Breaking).
- Area-5 gap 2 — leaked permit units of abandoned owners are accounted by the
  `execution.permits.leaked.*` gauges and self-heal when the zombie releases.
- Area-5 gap 3 — cancel requested vs acknowledged is now observable through
  the snapshot stamps and the `STOP_REQUESTED → STOPPING` acknowledgement hop.
- Area-5 gap 4 — zombie late outcomes are appended to the abandoned-run audit
  record (uncapped counter + bounded sample) instead of being silently
  discarded; terminal counters tell the truth via `*.abandoned`.
- Area-5 gap 5 — foreign `LxCancellationTokenInt` escalation degradation is no
  longer silent: one WARNING per run plus the
  `execution.cancellation.escalation.degraded` counter.
- Area-5 gap 6 — permanently-blocked workers have a defined disposition:
  observe-only forever (core never kills threads), surfaced through
  `fetchAbandonedRuns()`, the `$ exe-stats` abandoned-audit rows, and the
  leaked-permit gauges.
- Log-sink async writers are released at shutdown
  (`LogOutputTeardownModule` → `LogOutputModule.shutdownAsyncChannels()`:
  bounded console sink and route dispatcher, each draining its own queue
  under a bounded join), closing the sink-writer leak on non-exiting
  shutdowns.

### lifecycle-hardening (Areas 6-8)

Runtime resilience hardening: the degraded-mode state model, emergency memory
reserve, admission control, async logging lock discipline, the terminal secret
input lane, the log redaction pipeline, and secret-hygiene residuals
(plan/lifecycle-hardening, steps c-01..c-07).

#### Breaking

- `ModuleManager.isOutOfMemoryDetected()` is now DERIVED from the degraded-mode
  state machine: once `RuntimeDegradedModeControllerModule` is registered the
  answer is `state != NORMAL`, so PRESSURE sheds identically to EMERGENCY; the
  legacy `OUT_OF_MEMORY_DETECTED` volatile remains only as the pre-registration
  fallback. `ModuleManager.setOutOfMemoryDetected(true)` still latches the flag
  but now also drives the controller's EMERGENCY transition. Every legacy shed
  guard behaves identically — the derivation source is new.
- Route-sink ordering (c-04): user-registered `LxLogSinkInt` routes dispatch
  through `AsyncLogRouteDispatcher` when
  `RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED=true` (default). Per-sink FIFO is
  preserved, but ordering relative to the built-in console/file fan-out is
  best-effort, not serialized — route delivery happens off `OUTPUT_LOCK`.
  `RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED=false` restores synchronous
  dispatch, still off the lock.
- CORE-category log entries no longer block forever under a stalled sink. The
  async sinks (`AsyncFileLogSinkModule`, `AsyncLogRouteDispatcher`,
  `BoundedConsoleLogSinkModule`) apply the `LxLogOverflowPolicyInt` contract:
  CORE gets a bounded `RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS` offer (default
  250 ms) then a COUNTED drop (`DROPPED_CORE_TIMEOUT`); ROUTINE entries evict
  the oldest non-CORE entry then take a bounded offer. Every drop is counted in
  `LxLogSaturationMetricsInt` and surfaced via `CoreRuntimeStatus.LOG_SATURATION_*`
  and `$ res-stats`. Previously a stalled file/console sink could block
  `OUTPUT_LOCK` indefinitely — the block-forever `queue.put` paths are gone.
- `LxLogSinkInt` gained a documented non-blocking contract clause (c-04,
  documentation-level): sinks on lock-held dispatch paths SHOULD complete in
  bounded time — prefer a bounded enqueue drained by a dedicated writer (the
  `Async*` wrappers). No signature change.
- `SecretManagerModule.getRegistryStore()` exposure narrowed (c-07): the live
  stored `char[]` is now reachable only through the package-private owner
  credential on the policy-gated `RegistryModule` — foreign packages get
  `SECURITY` denials. Cross-boundary secret material must use the new
  `LxSecretHandleInt` (`LxSecretStoreInt.openHandle`); the sanctioned container
  for secrets held across a scope.

#### Added

- Degraded-mode state model (c-01): `LxDegradedModeInt`
  (`interfaces/runtime`) + `RuntimeDegradedState`
  (`NORMAL → PRESSURE → EMERGENCY` plus epoch-guarded graded recovery),
  implemented by `RuntimeDegradedModeControllerModule` and surfaced through
  `ModuleManager.getDegradedMode()`. A bounded heap-probe daemon is the sole
  automatic PRESSURE producer (`RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT`,
  default 85%); `reportOutOfMemory` is the only path to EMERGENCY;
  `RUNTIME_RESILIENCE_RECOVERY_PROBE_INTERVAL_MS` (30000),
  `RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT` (3) and
  `RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT` (70) tune graded
  recovery, which is refused while the lifecycle is
  SHUTTING_DOWN/TERMINATED/FAILED. `getState()`/`isDegraded()` are
  allocation-free volatile reads; downward transitions are controller-only.
- Emergency memory reserve (c-02): `MemoryReserveModule` commits a
  preallocated reserve of `RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES`
  (default 4 MiB, `0` disables, sizes above 25% of max heap warn once) once at
  bootstrap while the heap is healthy, and releases it exactly once on the
  first OOM, on bootstrap rollback, and on controller teardown. The knob is
  NOT reloadable — changing it requires a restart; `$ res-stats` prints
  held/released state.
- Admission control (c-03): `LxAdmissionPolicyInt` +
  `AdmissionContext`/`AdmissionDecision`/`AdmissionRejection`/`RejectionKind`
  (`interfaces/execution`) — allocation-free admission verdicts consulted
  before any queue slot, thread, or dispatch is allocated (worker-pool
  `submit`, `runWorkload`, terminal command start, command-input lane).
  `DefaultAdmissionPolicyModule` is the seeded default, reachable through
  `ModuleManager.getAdmissionPolicy()`; L1/L2 substitute their own policy via
  the typed-module replace path. PRESSURE may bounded-defer up to
  `RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS` (default `0` = reject
  immediately); the control-plane allowlist (`ControlPlaneCommandIds` +
  `RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS`) stays reachable;
  `RUNTIME_RESILIENCE_ADMISSION_ENABLED=false` disables the policy entirely.
  See `docs/core/execution/admission-control.md`.
- Async logging pipeline hardening (c-04): `AsyncFileLogSinkModule`,
  `AsyncLogRouteDispatcher`, `BoundedConsoleLogSinkModule`,
  `LxLogOverflowPolicyInt`/`LogOverflowPolicies`/`LogOverflowPolicyResolverInt`,
  `LxLogSaturationMetricsInt`/`LogSaturationMetrics`/`LogSaturationSnapshot`,
  and the `RUNTIME_RESILIENCE_LOG_*`/`RUNTIME_RESILIENCE_CONSOLE_ASYNC_ENABLED`
  knobs (`LOG_QUEUE_CAPACITY` 8192, `LOG_ROUTE_QUEUE_CAPACITY` 1024,
  `LOG_MAX_ROUTES` 32, `LOG_ENQUEUE_TIMEOUT_MS` 250,
  `LOG_SATURATION_REPORT_INTERVAL_MS` 60000). `OUTPUT_LOCK` blocking queue
  operations were removed; lock order is `OUTPUT_LOCK → ROUTES_LOCK`.
- Terminal secret input lane (c-05): `LxSecretInputInt`
  (`interfaces/terminal`) + `SecretInputModule` default (masked `char[]`
  accumulation, `ModuleManager.getSecretInput()`);
  `CommandInputStreamModule.writeSecret(char[])` — consume-and-destroy
  `char[]`→UTF-8 `byte[]` queue in the bounded `PENDING_SECRET_LINES` queue
  (cap `MAX_PENDING_LINES` = 1000, fail-fast overflow);
  `LxCommandInt.fetchSecretInputExpected()`/`consumeSecretInputExpected()`
  per-prompt markers; `RUNTIME_RESILIENCE_TERMINAL_SECRET_INPUT_MAX_LENGTH`
  (default 1024, live-resolved). Session capture records only a `<secret>`
  marker.
- Log redaction pipeline (c-06): `SecretRedactionInterceptor` is the built-in
  FIRST `LogEvent` stage (registered in the `LogOutputModule` constructor
  before any embedder interceptor) plus a `SecretScrubber` pass on flattened
  `print()` lines and stream-failure reports; `LogEvent.withMessage`/
  `withStackTrace` copy-on-write methods let stages rewrite content without
  mutating the original event; `RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED`
  (default `true`, live-resolved). Documented residuals: the opaque
  `LogEvent.data` payload is producer responsibility, and
  `printCommandOutput`/`Output.print*` stay byte-faithful by contract.
- Secret-hygiene residuals (c-07): `LxSecretHandleInt`
  (`interfaces/security`) + `SecretHandleModule` — defensive copy in,
  `copyTo` out (caller owns and wipes the target), idempotent `destroy()`;
  `LxSecretStoreInt.openHandle(key)` default producer; Vault secret
  coordinates cross the `String`-based HTTP boundary as handles;
  `NetworkSecretsEnvLoaderModule`/`VaultSecretsEnvLoaderModule` wipe every
  `char[]` intermediate on all paths; `LxEnvironmentInt.getSecretCharArray`/
  `parseCharArray` give secret consumers a `char[]` env seam; the central
  JVM-erasure-limits contract lives in `docs/core/secret-lifecycle.md`.
- `$ res-stats` terminal command (`RuntimeResilienceStatsCommand`) prints the
  live degraded state, every effective `RUNTIME_RESILIENCE_*` value, the
  memory-reserve held/released state, admission counters, and the log
  saturation counters.

#### Fixed

- `OUTPUT_LOCK` blocking queue operations removed (c-04): every enqueue on
  the log path is now a bounded offer/evict policy — a stalled sink can no
  longer freeze all logging producers.
- Env/Vault secret-loader `char[]` intermediates are wiped in `finally` on
  every path including errors (c-07); `CommandInputStreamModule` wipes
  consumed/queued secret `byte[]`s on consume, `clear()` and `close()`
  (c-05).
- Degraded-mode shed guards (`isOutOfMemoryDetected()` consumers) now read a
  single volatile-derived state instead of a one-way boolean — PRESSURE sheds
  work before the first OOM (c-01).
- prod-audit L-4 — `AdmissionContext.WORK_KIND_NETWORK_REQUEST` is now
  documented as intentionally reserved for embedders that gate egress: the
  default admission policy already sheds the kind under PRESSURE like
  `WORKLOAD`, but no core caller consults it because
  `NetworkRequestSenderModule` deliberately opts out of `LxAdmissionPolicyInt`
  (its ADMISSION-CONTROL EXEMPTION — bootstrap fetches run under planner-A
  gating and EMERGENCY only latches post-bootstrap). No admission behavior
  changed; the constant stays in the vocabulary and policy table.

### adaptive-policy-targets

End-to-end adaptive directive application (plan/adaptive-policy-targets):
the `AdaptivePolicyEngine` emission pipeline gained its real consumer, all
five declared targets are now functional, and two new env knobs bound the
new scheduling surfaces.

#### Added

- `AdaptiveDirectiveApplierModule` (`execution/`) — the sole
  `LxAdaptiveDirectiveConsumerInt` (`interfaces/performance`) and the
  `LxAdaptiveRuntimeStateInt` (`interfaces/execution`) implementation.
  `AdaptivePolicyEngine` emits all five `AdaptiveDirectiveTarget`s —
  `CONCURRENCY`, `BATCH_SIZE`, `WORKER_PRIORITY`, `MEMORY_THRESHOLD`,
  `SCHEDULING_DELAY` (enum is append-only, ordinals load-bearing) — as
  immutable `AdaptiveDirective` records (`modules/perf/models`); the applier
  stores the last accepted directive per target in an O(5)
  `AtomicReferenceArray` with self-disarming expiry (last-push-wins).
  `LxAdaptiveRuntimeStateInt` is the allocation-free read contract —
  consumers reach it through quiet `ModuleManager.getAdaptiveRuntimeState()`
  lookups, never the concrete class or `AdaptiveDirective` objects; an
  absent module or absent/expired directive yields "unconstrained" sentinels
  (`<= 0`), never `null`, never throws. Sole-consumer invariant pinned: at
  most one consumer may register on a policy instance — a foreign consumer
  overwriting the registration is unrecoverable by design.
- `CONCURRENCY` consumer: `ExecutionWorkerPoolModule.resolveLiveCeiling()`
  min()s the directive ceiling against the static ceilings on every permit
  acquire — tighten-only, affects subsequent scheduling decisions only,
  never revokes issued permits.
- `WORKER_PRIORITY` consumer: the worker pool's `LinkedBlockingQueue` is
  replaced by `PriorityAwareWorkerQueue` (`execution/`) — 10 FIFO priority
  lanes under a single `ReentrantLock` with shared capacity and an O(10)
  head-scan; effective level = base level + time-based aging
  (`EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS`, new env knob on
  `ExecutionModule`, default `500` ms, must be `> 0`) so a level-1 entry
  reaches effective 10 after 9 steps (~4.5 s at the default) — no unbounded
  starvation path; a uniform level is pure FIFO, observably identical to
  the previous queue. This is queue ordering only — never JVM
  `Thread.setPriority`, never permit-grant ordering. `ExecutionTask` gained
  an additive `priorityHint` constructor field (Thread scale 1..10,
  `<= 0` = unspecified → adaptive directive or default lane) as a forward
  seam for L2 per-task priority; no core producer sets it this initiative.
- `MEMORY_THRESHOLD` consumer: `MemoryManagerModule` consults the applied
  threshold each sample tick — observed heap-used % ≥ threshold pushes
  `LxDegradedModeInt.reportMemoryPressure` (the c-01 hook), so PRESSURE
  admission/concurrency shedding applies unchanged; dormant configured
  memory budgets are never consulted.
- `SCHEDULING_DELAY` consumer: `runSubmittedTask` applies the directive as
  a bounded pre-permit delay after dequeue (direction-inverted — larger
  directive value = longer delay), sliced through `awaitCheckpoint` 50 ms
  slices so cooperative cancellation stays responsive; the ceiling is the
  new `PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS` env knob on
  `PerformanceTuningModule` (default `30000`, minimum `100` = the engine
  seed), read live per evaluation; disarmed (`<= 0`) adds zero latency.
- `BATCH_SIZE` consumer: `ExecutionProfileResolverModule.resolve()` applies
  the stored directive as a resolution-time min-clamp — `adaptive <= 0` →
  configured value unchanged; `configured == 0` (unbounded default) → takes
  the directive; `configured > 0` → `min(configured, adaptive)` with an
  INFO `logClamp` on tighten. The resolver's documented "no ModuleManager
  reads" purity contract was amended: the adaptive seam is the single
  pinned ambient exception (same consumer-side read class as
  `resolveLiveCeiling`), fetched fail-safe (absent module/`null`/`<= 0`/
  throwing getter → no directive, resolution never fails on the hint).
  `ExecutionProfile` stays immutable — the directive affects subsequent
  resolutions only.

#### Fixed

- prod-audit M-3 — `MEMORY_THRESHOLD` consult flap: the consult in
  `MemoryManagerModule.consultAdaptiveMemoryThreshold` re-armed its report
  on every degraded-mode recovery to NORMAL, so a directive threshold parked
  between the PERF_HEAP classifier bands re-reported each c-01 probe cycle —
  bumping the recovery epoch and voiding the probe streak once per cycle.
  A hysteresis latch (`ADAPTIVE_THRESHOLD_REARMED`) now re-arms only when
  the observed heap % falls below the armed trigger or the directive
  disarms; adaptive semantics (push into PRESSURE only, no recovery logic)
  are unchanged.
- prod-audit L-1 — `AdaptiveDirectiveApplierModule`'s registration throttle
  now reads through its `nanoTime` test seam instead of calling
  `System.nanoTime()` directly.
- prod-audit L-2 — `ModuleManager.initWorkerPool` treated the worker-pool
  slot and the `LxAdaptiveRuntimeStateInt` applier slot as one: an early
  return when a foreign `WorkerPoolInt` was already registered skipped
  applier storage entirely, silently disarming every adaptive directive in
  foreign-pool embeddings. The slots are now independent get-or-init
  operations — foreign registrations always win their own slot while the
  applier still registers under both typed slots.

### okhttp-http-clients

All core HTTP clients migrated to the OkHttp transport
(plan/okhttp-http-clients): the `java.net.http.HttpClient` public contract
is unchanged — OkHttp sits behind a generalized adapter and callers never
see OkHttp types.

#### Added

- `OkHttpHttpClientImpl` + immutable `OkHttpHttpClientConfig`/`Builder`
  (`tools/network`): a `java.net.http.HttpClient` facade over OkHttp 5.x
  generalizing the proven `TrustEveryOneHttpClientImpl` translation.
  `DefaultHttpClientBuilder` and `CustomHttpClientBuilder` now construct it
  (CUSTOM pins its `(SSLSocketFactory, X509TrustManager)` pair —
  `selectX509TrustManager` requires exactly one distinct
  `X509TrustManager`, failing on zero or multiple); `TrustEveryOneHttpClientImpl`
  is now a thin delegate over the same impl keeping the trust-all TLS
  material, empty endpoint-identification, SEC-001 double opt-in, and its
  own accessors authoritative.
- Twelve shared `HTTP_CLIENT_*` env knobs on `ClientsModule` — builder
  parse and validation, `$ cli-stats` rows, docs pages, env examples:
  `HTTP_CLIENT_PROTOCOLS` (default `"h2,http/1.1"`, duplicates deduped
  first-seen), `HTTP_CLIENT_CONNECTION_POOL_MAX_IDLE_CONNECTIONS` (`5`,
  `>= 0` — `0` disables idle connection reuse),
  `HTTP_CLIENT_CONNECTION_POOL_KEEP_ALIVE_DURATION_MS` (`300000`,
  must be `> 0` — OkHttp's `ConnectionPool` rejects non-positive
  keep-alive, verified on okhttp-jvm 5.5.1),
  `HTTP_CLIENT_MAX_REQUESTS` (`64`), `HTTP_CLIENT_MAX_REQUESTS_PER_HOST`
  (`5`), `HTTP_CLIENT_ASYNC_POOL_SIZE` (`16`),
  `HTTP_CLIENT_READ_TIMEOUT_MS`/`HTTP_CLIENT_WRITE_TIMEOUT_MS`/
  `HTTP_CLIENT_CALL_TIMEOUT_MS` (`0` = none),
  `HTTP_CLIENT_RETRY_ON_CONNECTION_FAILURE` (`false`),
  `HTTP_CLIENT_REDIRECT_POLICY` (`"NEVER"`), and
  `HTTP_CLIENT_REQUEST_MAX_BODY_BYTES` (`1073741824` = 1 GiB).
- `ModuleManager.replaceDefaultHttpClient`/`replaceCustomHttpClient`/
  `replaceTrustEveryOneHttpClient` — additive swap methods returning the
  displaced client; the `set*HttpClient` accessors now delegate to them
  (swap + event, previous client discarded without shutdown — shutdown of a
  displaced client happens only on the rebuild path).
- `sendAsync` bounded admission: the caller thread try-acquires one of
  `HTTP_CLIENT_MAX_REQUESTS` semaphore permits, then submits one hop task
  to a bounded executor (`asyncPoolSize` threads, queue capacity
  `maxRequests`, `AbortPolicy`); the permit covers every post-acquire path
  and is released exactly once (any `Throwable` escaping `newCall`/
  `ensureOpen`, pre-enqueue cancel, executor rejection, or the normal
  OkHttp callback). Saturation completes the future exceptionally with the
  new `HttpClientAdmissionSaturatedException` mapped to the new additive
  `NetworkRequestStage.ADMISSION` (provably pre-send; non-idempotent retry
  follows the standard opt-in) plus a rate-limited WARNING.
- Response bodies are materialized for **every** `BodyHandler` through the
  capped+budgeted `HttpResponseBodyReaderModule` loop over
  `response.body().byteStream()` — never `responseBody.bytes()` — so the
  per-response `HTTP_RESPONSE_MAX_BODY_BYTES` cap and the aggregate
  `HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES` budget are enforced chunk by
  chunk during the read for `ofString`/`ofByteArray`/`ofInputStream`
  uniformly (an intentional tightening — previously only the sender's
  `ofInputStream` re-buffer was capped). Breaches surface as
  `HttpResponseBodyReadException` → `[body-read]` stage.
- New compile dependency `com.squareup.okhttp3:okhttp-jvm:5.5.1` (the
  `okhttp` artifact is a Gradle-metadata stub for Maven consumers;
  transitives: kotlin-stdlib, okio(-jvm)).

#### Changed

- Request bodies are drained from the JDK `BodyPublisher` into a `byte[]`
  capped at `HTTP_CLIENT_REQUEST_MAX_BODY_BYTES` (default 1 GiB) — new
  heap exposure versus the streaming JDK client; an oversized declared
  `contentLength` fails fast and a running-total check covers
  undeclared/lying publishers chunk by chunk.
- Documented wire differences (accepted): the JDK client's
  `IllegalArgumentException` for restricted headers is not reproduced;
  cleartext `http://` is always HTTP/1.1 (no h2c upgrade); `sslContext()`
  can diverge from the actual trust material when the
  socketFactory/trustManager pair is null (OkHttp platform trust);
  `newWebSocketBuilder()` is unsupported; the returned `CookieManager` is
  not wired into the transport; redirects are never followed
  (`Redirect.NEVER` parity); `Accept-Encoding` is pinned to `identity`
  when the caller sets none and OkHttp does not transparently decompress a
  caller-set value; `HttpResponse.sslSession()` returns empty and HTTP/2
  push promises are ignored.
- `BootstrapTransactionModule.restoreHttpClients` / the rebuild path now
  `shutdownNow()`s (not `shutdown()`) any client reference it displaces —
  a rebuild is an abort context and must not block on a hung exchange —
  while snapshot refs that are already terminated are skipped so a dead
  client is never restored into a slot.

#### Fixed

- prod-audit C-1 — request-body-cap hang: `PublisherDrainSubscriber.fail()`
  now cancels the subscription **and** counts down the await latch — JDK
  publishers that go silent after `cancel()` (the
  `ofInputStream`/`ofFile`/`ofIterable` and custom subscribers never signal
  `onComplete`/`onError` post-cancel) previously parked `await()` and a
  bounded async-pool thread forever.
- prod-audit M-2 — heap-bounded request cap: the cap check runs **before**
  copying each chunk (`chunkLength > maxBodyBytes - totalBytes`), so a
  single oversized `onNext` is rejected without ever buffering it — heap
  stays bounded by the cap even for a lying publisher.
- prod-audit M-1 — `shutdownNow()` drains the async executor queue and
  aborts every queued `AsyncHopTask` — each dropped task's future completes
  exceptionally and its admission permit is released, so `sendAsync`
  callers can no longer hang on futures whose tasks never ran.
- prod-audit M-4 — iterative response replay: `ByteBufferBodySubscription.drain()`
  uses an explicit re-entrancy-guarded loop instead of recursive
  `request → onNext → request` recursion — stack depth stays 1 regardless
  of chunk count, and demand added mid-drain is picked up by a follow-up
  pass.
- prod-audit L-3 — bounded `BodySubscriber` wait: the materialized body's
  completion stage is awaited with a 60 s
  `BODY_SUBSCRIBER_STAGE_TIMEOUT_MILLIS` bound so a pathological subscriber
  cannot park a bounded dispatcher thread forever.

### secret-zero

String-materialized secret residuals are being eliminated initiative-wide
(plan/secret-zero); the entries below cover the steps that have landed AND
been review-approved — the test-hardening step (s7) is still pending and is
NOT claimed here.

#### Added

- `LxRemoteSecretsEntriesInt` + `RemoteSecretEntry`
  (`interfaces/environment`): the String-minimizing sibling of
  `LxRemoteSecretsSourceInt` — remote secrets are fetched as a list of
  entries whose values are caller-owned wipeable `char[]`, never
  `String`-materialized `JsonNode` values. The legacy
  `LxRemoteSecretsSourceInt.fetchSecrets` contract is kept unchanged for
  BC; its `JsonNode` return remains the documented contract-forced String
  residual for external callers only.
- `VaultServerAdapterModule` now implements `LxRemoteSecretsEntriesInt`:
  `fetchSecretEntries` sends the request with an `ofByteArray()` response
  handler (the body never materializes as a `String`), wipes the `byte[]`
  body on every path after parsing, and parses through the new
  `VaultSecretEntriesParser` (`tools/adapters`) — a streaming Jackson
  parser that copies secret values out of the parser's text buffer
  directly into fresh `char[]` (never `JsonNode`/`asString()`), bounded by
  `MAX_SECRET_ENTRIES` (128) / `MAX_SECRET_VALUE_CHARS` (4096) with
  wipe-on-overflow. Request `String`s (URI + `X-Vault-Token` header) are
  the documented minimal residual — API-forced, held only inside the
  immutable `HttpRequest` for one send attempt; credentials still cross
  the boundary via `LxSecretHandleInt` handles.
- `NetworkSecretsLoaderModule` consumes the entries contract end to end:
  the Vault fetch leg uses `fetchSecretEntries`, stores the required
  entries' `char[]` into the secret store (with rollback of the first put
  on failure), and wipes every entry — used, unused and extra — after use
  (`put` keeps defensive copies). The remote-secrets path no longer builds
  a `JsonNode` secret tree at all.
- Piped/non-TTY masked secret lane (secret-zero s2): the default
  `SecretInputModule` lane-readiness supplier now answers `true`
  unconditionally — `isInteractiveSecretInputAvailable()` reports lane
  readiness, not TTY presence, so piped stdin engages the same
  `char[]`-only masked lane (echo suppression degrades to the existing
  WARNING; piped stdin has no tty echo anyway). The transient-`String`
  fallback now fires only for custom `LxSecretInputInt` implementations
  that genuinely cannot read and for the late-flag race.
- Declared secret env keys are excluded from the environment snapshot
  (secret-zero s4): new `tools.SecretEnvKeys` (the four declared keys —
  `VAULT_MODULE_SECRET_PATH`, `VAULT_MODULE_SECRET_TOKEN`,
  `NETWORK_MODULE_KEY_STORE_PWD`, `NETWORK_MODULE_TRUST_STORE_PWD`) and
  `tools.SecretEnvProbe` (one-shot live probe: `/proc/self/environ`
  byte-parse → `char[]` with the environ block wiped in `finally`;
  `System.getenv` fallback only when `/proc` is unreadable).
  `EnvironmentModule.system()` filters the declared keys out during the
  snapshot copy so core retains no second `String` copy of them;
  `LxEnvironmentInt.readSecretCharArray` (new default method, BC-safe)
  resolves them live — runtime `with`/`withAll` overrides still take
  precedence (documented `String`-typed residual). The env secret loaders
  now read through `readSecretCharArray`; `ModuleManager.
  existEnvironmentVariable` probes the live source for declared keys;
  `$ env` renders live-only declared keys as masked `secret-env` rows
  (`VALUE=<hidden>`, `LEN=-`).
- Late-flag `char[]` routing (secret-zero s3): the terminal loop now reads
  each submitted line as BYTES first (`readTerminalInputLineBytes`) and
  re-checks `isSecretInputExpected()` LIVE after the read — a pending
  secret answer is decoded via `decodeSecretLineChars` (UTF-8
  `CharsetDecoder` → caller-owned `char[]`, source bytes wiped) straight
  into `writeSecretCommandInput`, so the committed secret line never
  re-materializes as a `String` on that path. `TerminalModule` pushes the
  computed flag onto `TerminalInputStreamModule`'s volatile snapshot once
  per await cycle (`setSecretInputExpectedSnapshot` — pushed state, no
  callback under `CONSOLE_CONTROLLER`), so `submitLine`/
  `commitContinuationFragment` route a flagged line through mask-echo and
  skip `String` materialization; a single-slot consume-once
  `lastLineSecret` marker plus the `$` escape hatch (byte-level,
  trim-parity) keep `$`-prefixed lines on the normal path, and the
  `hasActiveInputCommand()` guard prevents a dead command's stale
  snapshot from destroying input. Documented residuals: a flag rising
  mid-edit still commits through the editor's normal `String` branch
  (transient `String`s + live echo — delivery still lands on the `char[]`
  lane via the live check), and a flag rising between that check and the
  interactive guard reaches the `toCharArray()` fallback micro-window.

#### Changed

- `SslSetterModule` no longer builds Spring's `Ssl` bean (whose
  `setKeyStorePassword`/`setTrustStorePassword` took `String`s): when SSL
  is enabled it now loads the stores itself via `char[]` passwords and
  installs a connector customizer wiring a custom
  `CoreTlsSSLImplementation`/`CoreTlsSSLUtil` (Tomcat 11) backed by a
  pre-built `javax.net.ssl.SSLContext` — Tomcat never sees a password
  `String` (its `kmf.init` path is `String`-derived only, verified against
  tomcat-embed-core bytecode). HTTPS wiring, `_default_` SSL host config,
  `JSSEKeyManager` alias wrapping, enabled-protocol/cipher resolution
  (`SSLUtilBase.getEnabled` semantics ported — configured ∩ implemented,
  never the raw supported list), `ClientAuth.NEED`→`required` host-config
  verification, and password wipe on every exit path are preserved; all
  owned `char[]` passwords are wiped before the connector starts.
- New `tools.network.TlsContextSupport` (shared by `SslSetterModule` and
  `CustomHttpClientBuilder`, which now delegates its keystore/truststore/
  `SSLContext` assembly to it — identical behavior and wipe discipline)
  and `tools.network.CoreTlsSSLImplementation`.
- Docs: secret lifecycle, secrets management, module security, TLS setup,
  environment module/API pages, known-issues residual lists, and the
  guarantees registry updated to the landed behavior; the documented
  residual set is exactly the plan's: request-build URI + `X-Vault-Token`
  header `String`s (API-forced, request-scoped), JVM/HttpClient internals,
  editor working-buffer Strings, the mid-edit/late-flag residuals above,
  and the JVM `ProcessEnvironment` floor.

## [1.5.1] - Unreleased

### Added

- Reusable terminal progress output in `io.github.dp3510.core.tools.progress`: percent- and
  step-based sessions with immutable `TerminalProgressState`, interchangeable interactive,
  pre-terminal, and simple renderers selected by environment, a process-wide
  `TerminalProgressControllerModule` registered in `ModuleManager`, `TerminalProgressRunnerModule` for
  synchronous compositions, and `TerminalProgressCommandAdapter` for interruption-aware `$`
  commands. Running progress lines render yellow, completion green, and
  interrupted or failed states red; the final state is emitted exactly once as a colored
  `ProcessingResult` line while file logs keep the plain-text form.
- Terminal progress sessions gained an optional description and richer live/final output:
  `startProgress(name, description)` and `startStepProgress(name, totalSteps, description)`
  overloads on `LxProgressControllerInt` (the original signatures delegate with `null`,
  so existing callers are unaffected), the description renders inside the `DESC` column of the
  same strict progress line and appears in the start and final log messages, a fixed 9-character
  ETA column shows `~HH:MM:SS` while running — computed from the velocity between the last two
  progress samples combined with the since-start average, taking the larger estimate so the ETA
  never underestimates the long-run pace (`~--:--:--` at 0% or 100%, on final or interrupted
  states, and when under a second remains) — and final messages now report
  the elapsed duration (`completed in ...`, `interrupted after ...`, `failed after ...`).
  `TerminalProgressRunnerModule.processing(name, steps, description, task)` gained a matching
  description overload.
- Strict fixed-width terminal progress lines: every live and final progress row renders as one
  `NAME(24) [BAR] PCT(13)% ETA(9) DESC(D)` line — the percent always shows exactly 9 decimals
  (`0.000000000%` … `100.000000000%`), the ETA column is always reserved, names are capped at 24
  characters and descriptions at 48 with a trailing `~` truncation marker, the effective line
  width is clamped to `[71, 120]`, and nested sessions render as flat strict rows root→leaf with
  the collapsed `… +N more` summary emitted as a valid strict line. The former caption row, the
  ` · ~HH:MM:SS left` suffix, and the one-third-width bar cap were removed.
- New terminal commands: `$ env` lists the environment variables visible to core as a strict
  table (`EnvListCommand`), `$ env-var` inspects one variable in detail (`EnvVarInspectCommand`
  plus `terminal/tools/EnvironmentInspectorTool`), `$ env-edit` edits an existing runtime
  environment variable and then prints the same detail view
  (`EditEnvironmentVariableCommand`), and `$ log-audit` audits the core log files of the current
  or latest run (`LogsAuditCommand` plus `tools/debugging/audit/` — log line parser, streaming
  file reader, per-file and aggregate audit statistics, and `LogAuditTargetResolverModule` for active
  and archived run-folder selection). `$ env` implements
  `LxNonInteractiveCommandInt`; `$ log-audit`, `$ env-var`, and `$ env-edit` stay interactive
  `LxCommandInt` implementations (`quit` cancels).
- `CoreStarterModule` bootstrap progress through `CoreBootstrapProgressModule`: a 14-unit
  `core-bootstrap` step-mode session with aggregate skipped-step accounting when
  `CORE_AUTO_START=false`, finalized exactly once without changing bootstrap results or terminal
  startup order.
- Live btop-style performance metrics in the terminal footer through the new
  `io.github.dp3510.core.tools.performance` package: `PerformanceMetrics` captures an
  immutable `java.lang.management` MXBean snapshot (heap, non-heap, garbage collection,
  threads, uptime, process and system CPU, and load), `PerformanceLineBuilderModule` renders it
  as a width-aware `TerminalFooterLine` whose segments are load-colored green, yellow, or
  red at `<0.50`, `0.50-0.80`, and `>=0.80` utilization ratios, and `PerformanceMonitorModule`
  refreshes the row on a 1-second daemon that self-stops when the console streams
  uninstall. `ConsoleControllerModule` gained an independent metrics-line slot with its own
  owner lease, composed above the existing progress row and the editable input row; the
  monitor is exposed through `interfaces/LxPerformanceMonitorInt` and the typed
  `ModuleManager` module `PERFORMANCE_MONITOR`. `$ prf-stats` toggles the live row,
  prints a one-shot `Output.printSection` summary in
  non-interactive mode, and is included in `$ all-stats` and `$ help`.
- Periodic file-log persistence of the live performance stats line: while the monitor is
  active, `PerformanceMonitorModule` emits the trimmed plain-text metrics line once on activation
  and then at most every `PERF_STATS_LOG_INTERVAL_MS` milliseconds. Entries are emitted as
  `LogStatus.INFO` through `ProcessingResult`, so they carry the standard timestamped log
  prefix, reach the file only when `FILE_LOGGING_ENABLED` plus `FILE_LOGGING_INFO_OUT_PUT`
  are enabled, and also reach the console when `INFO_OUT_PUT` is enabled. The new
  `PerformanceModule` is built from `PERF_STATS_LOG_ENABLED` (default
  `true`) and `PERF_STATS_LOG_INTERVAL_MS` (default `60000`, must be greater than `0` when
  enabled) by `PerformanceModuleBuilder`, held as the typed `ModuleManager` module
  `PERFORMANCE_MODULE`, and the monitor falls back to the defaults when the module
  is absent. Entries are emitted as `LogStatus.INFO` file lines, so they follow file
  logging being enabled and the `FILE_LOGGING_INFO_OUT_PUT` toggle like any other `INFO`
  file entry.
- `$ gc` terminal command: invokes `System.gc()`, waits briefly
  for the collection to settle, and reports the before/after heap usage, the freed heap, and the
  cumulative garbage-collection counters as an `Output.printSection("Garbage collection", ...)`
  block followed by a `MESSAGE` summary. It implements `LxNonInteractiveCommandInt`, so it stays
  available while an interactive command is active.
- Strict table rendering in `io.github.dp3510.core.tools.Output`: `formatTable(...)` and
  `printTable(...)` (with a `redactSensitiveCells` overload) render aligned rows through the
  shared output boundary, and `terminal/tools/AnsiText` gained `padLeft`, `padRight`, `truncate`,
  and `repeatChars` helpers used by the progress line builder, the performance line builder, and
  the help/env command tables.
- Runtime-environment override tracking in `EnvironmentModule`: `isOverridden(key)` reports whether a
  variable was supplied through `with(...)`/`setEnvironmentVariable` rather than read from the
  underlying source, and `fetchOverriddenKeys()` returns the overridden key set — used by `$ env`
  and `$ env-var` to mark edited variables.
- Quiet `ProcessingResult` factories `successWithoutOutput(...)` and
  `errorWithoutOutput(...)`: the constructed result skips console/file emission entirely, for
  callers that must report status without producing a log record (used per scanned line by the
  `$ log-audit` engine).

### Changed

- Performance stats file entries are emitted through `ProcessingResult.success(LogStatus.INFO, ...)`
  instead of a raw `LogOutput.print(...)`, so each persisted metrics line carries the standard
  `[yyyy-MM-dd] [HH:mm:ss.SSS] [INFO]` log prefix and follows the same toggles as any other `INFO`
  entry: console output under `INFO_OUT_PUT`, file output under `FILE_LOGGING_INFO_OUT_PUT`.
- `FileLogSinkModule` batches writer flushes: file writers flush after every `FLUSH_EVERY_LINES` (10)
  written entries instead of after every entry, while `ERROR`, `EXCEPTION`, and `SECURITY` entries
  still flush immediately. In `MIXED` mode each target file is written under its own try/catch, so a
  failing file no longer loses the entry in the remaining files, and the ANSI-stripping pattern is
  compiled once instead of per entry.
- Console footer repaints are emitted as one batched write — cursor-up erase, footer rows, and the
  cursor restore reach the console in a single print+flush — instead of several writes per repaint.
  `TerminalSessionCaptureControllerModule.captureDirectWrite(...)` returns early while capture is
  inactive, and a manual `ConsoleControllerModule.restoreConsole()` now unregisters its JVM restore
  shutdown hook so the hook cannot restore the console a second time at process exit.
- The three `ModuleBuilderControllerModule` HTTP-client build methods were collapsed into one
  parameterized `buildHttpClient(HttpClientKind)` path, and the duplicated ANSI helpers (colors,
  padding, visible length, repeated characters) across the progress and performance line builders
  moved into the shared `terminal/tools/AnsiText` utility.
- Terminal command names were normalized to the final canonical `<verb>-<noun>` surface and all
  hidden aliases were removed. New canonical names: `$ rtm-stats` (was `$ runtime-stats`),
  `$ dbg-stats` (was `$ debugging-stats`), `$ ntw-stats` (was `$ network-stats`), `$ vlt-stats`
  (was `$ vault-stats`), `$ cli-stats` (was `$ clients-stats`, `$ clnts-stats`, `$ clnt-stats`),
  `$ sec-stats` and `$ allsec-stats` (were `$ secrets-stats` and `$ all-secrets-stats`),
  `$ prf-stats` (was `$ perf-stats`), `$ mod-stats` (was `$ modules-stats`, `$ add-modules-stats`),
  `$ env`, `$ env-var`, `$ env-edit` (was `$ edit-env-var`, `$ edit-env`), `$ rb-tools` (was
  `$ rebuild-tools`), `$ rb-config` (was `$ rebuild-config`, `$ rebuild-conf`), `$ ld-ntw-sec`
  (was `$ load-network-secrets`, `$ load-ntw-secrets`), `$ rm-sec` (was `$ remove-secrets`), and
  `$ log-audit` (new). Every spelling outside the canonical list — including the hidden aliases
  `$ gc-collect`, `$ stats`, `$ clnts-stats`, `$ clnt-stats`, `$ edit-env`, `$ rebuild-conf`,
  `$ add-modules-stats`, `$ load-ntw-secrets`, `$ all-secrets-stats`, and the earlier-removed
  `$ run-stats`/`$ src-stats` — is no longer registered; no hidden aliases remain. `$ help` and
  the documentation list canonical names only.
- The coordinated development artifact advanced from `1.5.0-beta-01-SNAPSHOT` to
  `1.5.1-beta-01-SNAPSHOT` on the same unreleased 1.5.x line. The `docs/1.5.0` documentation tree
  continues to document the line, including the progress API.
- The progress line format changed from `<[bar] NN%>` to the strict
  `NAME(24) [BAR] PCT(13)% ETA(9) DESC(D)` grammar described above; final lines keep the same
  columns and color only the filled cells and the percent number (green on success, red on
  failure/interruption).
- The file-logging active run folder was renamed from the literal `<run>` to `current-run`
  (collision variants `current-run-2`, `current-run-3`, ...). Startup recovery recognizes both the
  new names and legacy `<run>`/`<run>-N` directories, migrating leftover interrupted runs to the
  `!yyyy.MM.dd-NN` archive format; graceful-shutdown archive names are unchanged. The portable
  name also removes the Windows reserved-character caveat for file logging.

### Fixed

- Pre-terminal progress frames no longer corrupt application logs: a
  `TransientProgressFooterControllerModule` wraps `System.out` for the session, erases the bottom-row
  footer before app writes and redraws it after newline-terminated writes, and restores the
  original stream on commit before the enhanced console installs.
- `TerminalModule.stop()` now genuinely unblocks the terminal read loop: the scanner source is
  interruptible — plain input streams are wrapped into `terminal/tools/InterruptibleInputStream`
  and `TerminalInputStreamModule` internally delegates to one — so `close()` wakes the blocked read, the
  loop exits, and `stop()`/`stopAndWait(...)` terminate the `terminal-thread` deterministically
  instead of leaving it parked inside a console read.
- Footer and metrics owner leases are liveness-checked through the new
  `interfaces/LxTerminalLeaseOwnerInt` contract (`isLeaseOwnerAlive()`): a recorded owner that is
  provably dead has its stale lease reclaimed automatically with a `WARNING`, so a dead progress
  renderer or performance monitor can no longer wedge the console footer.
- `ShutdownControllerModule.shutdown(...)` stops an active `PerformanceMonitorModule` before finishing file
  logging and invoking the shutdown handler, so the 1-second refresh daemon no longer lingers
  during process shutdown.
- `NetworkRequestSenderModule` no longer dereferences a null request: the `request` null check runs before
  `request.uri()` is read, and the one-argument timeout overload returns an error result when the
  `CLIENTS_MODULE` module is absent instead of throwing a `NullPointerException`.
- ABBA deadlock between the console/output write lock and the terminal-session capture lock is
  fixed: stream-failure reporting now goes through `LogOutput.printStreamFailure(...)`, direct
  capture writes use the non-blocking `captureDirectWriteQuietly(...)` path, and
  `ProcessingResult` construction was moved outside the `WRITE_LOCK`/`INSTALL_LOCK` critical
  sections in `TransientProgressFooterControllerModule`, eliminating the lock-ordering cycle that could
  wedge footer repaints and session capture.

## [1.5.0] - Unreleased

### Breaking

- Changed the Maven group ID from `DP-3510-frameworks` to `io.github.dp-3510`. Maven treats the old
  and new coordinates as different artifacts rather than versions of one artifact.
- Renamed every Java package from `core.*` to `io.github.dp3510.core.*`. This is source and binary
  incompatible: old imports must be rewritten and all consumers must be recompiled.
- Migrated the optional Spring integration surface to the Spring Boot `4.2.0` generation and the
  optional `spring-boot-starter-webmvc` dependency. Consumers using `SslSetterModule` must align with a
  compatible Boot 4 line; Boot 3 compatibility is not claimed.
- Migrated public Jackson-bearing types to Jackson 3 through `tools.jackson.core:jackson-databind`,
  resolved as Boot-managed `3.1.8`. Consumers using `ObjectMapper`, `JsonNode`, Vault parsing, or
  module-builder APIs must align with Jackson 3 rather than Jackson 2.
- Moved core's own tests to Boot-managed JUnit `6.1.3` by removing the stale explicit JUnit 5 pin.
- The coordinated development artifact for this line was `1.5.0-beta-01-SNAPSHOT`; development
  continued as `1.5.1-beta-01-SNAPSHOT` (see the 1.5.1 section). The maintainer treats the line as
  pre-first-public development; this is a documented
  semantic-versioning tension, not a claim of compatibility for old consumers. No non-SNAPSHOT release
  date or Maven Central publication is recorded here.

### Added

- `$ edit-env` / `$ edit-env-var` interactive terminal commands for editing existing runtime
  environment variables; secret-like values are redacted when the current value is shown.
- `$ interrupt` terminal command and the `LxInterruptibleCommandInt` cooperative interruption
  contract for stopping active command processing without stopping the application.
- `TerminalCommandControllerModule` and `TerminalModule.invokeCommand(...)` as the programmatic command
  invocation boundary for future REST/control-plane integrations.
- `LxNonInteractiveCommandInt` for commands that do not consume terminal input and can run while
  an interactive command is active.
- Runtime environment storage in `ModuleManager`, including `setEnvironmentVariable(...)`; core
  builders and loaders now consume the runtime environment by default, so `$ rebuild-conf` and
  secret reload commands observe terminal edits.
- Built-in compact exception diagnostics in `ProcessingResult`: reported-caller location, direct
  root-cause type/message/location, bounded cause chains, cycle detection, truncation notes, and
  suppressed-exception counts.
- Optional file logging with explicit base-directory configuration, independent per-status file
  output toggles, `ALL_IN_ONE`/`PER_TYPE`/`MIXED` file modes, and runtime reload through `$ rebuild-conf`.
- Run-specific file-logging folders: active runs use the literal `<run>` folder name, graceful
  shutdown renames them to `yyyy.MM.dd-NN` using their start date, and interrupted runs recovered on
  the next startup are marked as `!yyyy.MM.dd-NN`.
- Strict reusable terminal section formatting in `Output`, including fixed-width topic lines,
  nested `[block]` groups, compact empty-value summaries, and synchronized atomic command-block
  printing through the console output boundary.
- Semantic colored module-status summaries through `Output.OutputStatus`, rendered as
  `[MODULE] => [STATUS]`; loaded/active states are green, fallback/failed/missing states are red,
  and disabled/inactive/skipped states are yellow.
- Strict output now uses tab-character indentation and deterministic fixed-width column alignment for
  key/value rows and module-status arrows, so output forms stable tables independent of terminal tab width.

### Changed

- Terminal commands now execute on separate command threads instead of blocking the terminal
  input loop. The `> ` prompt remains active while commands and application output are running.
- Interactive command input is routed through an interruption-aware command input stream, so
  `$ interrupt` can unblock commands waiting in `Scanner.nextLine()`.
- Terminal history is limited to `$ ...` commands, so interactive input values are not stored for
  history recall.
- Core operational log and terminal messages were reviewed and normalized for clearer English,
  consistent HTTP/URI terminology, punctuation, articles, and sentence structure.
- Core stats, help, business-activity, rebuild, runtime, network, vault, client, debugging, and
  additional-module commands now use the centralized strict output blocks and module-integration
  summaries instead of manually formatted or type-noisy output.

### Fixed

- `CoreBootstrapModule` no longer emits a duplicate `Core bootstrap completed successfully.` message after
  `CoreStarterModule` has already reported the same successful startup.
- Human-readable help labels such as `$ secrets-stats` and `Configurations & secrets management` are
  no longer redacted merely because they contain descriptive plural secret-related words.
- `SslSetterModule` now maps `NETWORK_MODULE_MTLS_ENABLED=true` to Tomcat `ClientAuth.NEED`, so Spring Boot servers
  actually require a client certificate instead of only configuring one-way TLS with a truststore.
- Added a regression test covering the server-side mutual-TLS client authentication mapping.
- `$ rebuild-conf` now applies a successfully rebuilt file-logging configuration even when an
  unrelated configuration module fails, so the runtime emission gate and the active file sink cannot
  keep different output toggles.

## [1.4.5] - Unreleased

### Compatibility

The notes in this section record the historical pre-migration compatibility design. They do not
describe compatibility of the current renamed `1.5.1-beta-01-SNAPSHOT` artifact.

- Kept the `DP-3510-frameworks` Maven group ID used by the `1.3.x` line.
- Kept all Java packages under `core.*`; the reverse-DNS package migration was reserved for a
  future breaking release line in that pre-migration design.
- Kept the legacy `VaultServerAddapter` and `Command_Setter` class names as compatibility types.
- Kept the legacy `builBasicConfigModules` method name beside the corrected `buildBasicConfigModules`.
- Kept legacy no-argument `void` startup, builder, loader, and module-registration signatures.
- Marked all legacy-only compatibility members as `@Deprecated(since = "1.4.5", forRemoval = true)`:
  the misspelled adapter/setter types and builder method, and the legacy `void` methods that discard
  operation status. Deprecation is a compile-time warning only; the members stay fully functional
  through the `1.4.x` line.
- Migrated core internals and terminal commands to the result-returning API so the library itself
  uses only the non-deprecated surface.
- Added result-returning overloads and explicit `...WithResult` methods for callers that need the
  hardened `1.5.0`-style programmatic startup status.
- Added status-returning singular module methods `addAdditionalModule`, `replaceAdditionalModule`,
  and `removeAdditionalModule` while the legacy plural methods keep their original `void` signatures.
- Documentation moved from `core/src/main/description` into versioned `docs/<version>` trees.

### Added

- `CoreBootstrap` fluent bootstrap facade for upper layers.
- Injectable immutable `Environment` configuration source with overlay support.
- Typed `Environment` parsing methods for strings, character arrays, integers, ports, longs, and booleans.
- Type-safe module registration through `ModuleManager.addModule(Class<T>, T)` and
  `ModuleManager.getModule(Class<T>)`.
- Required module access through `ModuleManager.requireModule` and
  `ModuleManager.requireAdditionalModule`.
- `CoreRuntimeStatus` operational snapshots and `$ runtime-stats` / `$ run-stats` terminal commands.
- `CoreLifecycleStatus` and observable lifecycle states.
- Synchronized replaceable `LogOutput` boundary; error/security entries use standard error by default.
- `@Sensitive` output redaction and automatic redaction of secret-like variable, field, map-key, and
  section names.
- Replaceable `ShutdownController` lifecycle boundary.
- Optional HTTP retry delay and corrected remaining-attempt reporting.
- Daemon-terminal creation through `ModuleManager.initTerminal(true)` and terminal stop-and-wait API.
- Human-readable `Output` formatter for scalars, arrays, collections, maps, and objects.
- `ProcessingResult` data-output factories for explicit payload printing.
- Maven test infrastructure, JaCoCo coverage, compiler warnings as errors, and build enforcement.
- Maven publishing metadata and release build profile.
- Open-source project governance, security, contribution, and community documentation.
- Reflection-based backward-compatibility tests for the public `1.3.0` API surface.

### Changed

- Environment configuration now has safe defaults; only feature-specific values are required when
  a feature is enabled.
- Core configuration builders now consume the typed `Environment` parsing API directly instead of
  repeating raw environment reads and parse calls.
- Core startup stops clearly when configuration, secret loading, or required client construction
  fails, and startup results are propagated programmatically.
- HTTP clients validate TLS versions and use hostname verification for secure clients.
- Vault secret loading tries the custom and default HTTP clients first; the insecure trust-all client
  is an explicit opt-in final fallback when it is enabled.
- Secret storage uses defensive copies, thread-safe storage, and explicit clearing.
- Terminal startup is idempotent, command registration is thread-safe, and command names are
  normalized case-insensitively.
- Processing loops now respond correctly to interruption.
- Copyright and developer metadata use the full author name Dmytro Pylypenko.

### Fixed

- `SecretManager.get(null)` no longer returns an unexpected non-empty array.
- `CallerUtil` no longer reports its own frame.
- `CUSTOM_HTTP_CLIENT_TLS_VERSION` and `DEFAULT_HTTP_CLIENT_TLS_VERSION` are honored.
- `MESSAGE_OUT_PUT` and `SECURITY_OUT_PUT` are validated correctly.
- `$ rebuild-tools` no longer discards the terminal input stream scanner.
- Retry logging no longer reports a retry when no attempts remain.
