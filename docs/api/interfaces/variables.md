# Variables contract

**Source:** `io.github.dp3510.core.interfaces.variables`
**Audience:** consumers of the unified variable store
**Built-in implementation:** `VariablesModule`

## `LxVariablesInt`

```java
public interface LxVariablesInt {
    public String get(String key);
    public boolean isSet(String key);
    public ProcessingResult<String>  parseString(String key);
    public ProcessingResult<String>  parseString(String key, String defaultValue);
    public ProcessingResult<char[]>  parseCharArray(String key);
    public ProcessingResult<Integer> parseInt(String key);
    public ProcessingResult<Integer> parseInt(String key, int defaultValue);
    public ProcessingResult<Integer> parsePort(String key);
    public ProcessingResult<Integer> parsePort(String key, int defaultValue);
    public ProcessingResult<Long>    parseLong(String key);
    public ProcessingResult<Long>    parseLong(String key, long defaultValue);
    public ProcessingResult<Long>    parseBytes(String key);
    public ProcessingResult<Long>    parseBytes(String key, long defaultValue);
    public ProcessingResult<Boolean> parseBoolean(String key);
    public ProcessingResult<Boolean> parseBoolean(String key, boolean defaultValue);
    public default ProcessingResult<char[]> getSecretCharArray(String key);   // c-07
    public default ProcessingResult<char[]> readSecretCharArray(String key);  // secret-zero s4
    public LxVariablesInt with(String key, String value);
    public LxVariablesInt withAll(Map<String, String> overrides);
    public LxVariablesInt withFileLayer(Map<String, String> fileValues);      // file-layer origin
    public Map<String, String> asMap();
    public boolean isOverridden(String key);
    public Set<String> fetchOverriddenKeys();
    public Set<String> fetchFileLayerKeys();                                  // default: empty
    public Set<String> fetchArgLayerKeys();                                    // default: empty
}
```

Typed view over process variables plus test/runtime overrides and
file-configuration layers.
Every `parse*` returns a `ProcessingResult` — check `getSuccess()` before using
the value; the two-arg overloads fall back to the supplied default when the
var is unset. `with`/`withAll` return a derived variables carrying
programmatic overrides; `isOverridden`/`fetchOverriddenKeys` distinguish
overridden vars from real variables. `parseCharArray` exists for secret-shaped
values (zero-able char arrays, see `LxSecretStoreInt`);
`getSecretCharArray(key)` (default method, c-07) is the dedicated
secret-consumer seam — it returns the value as an owned `char[]` the caller
can wipe. `readSecretCharArray(key)` (default method, secret-zero s4) is the
secret-grade read: implementations MAY source the value live instead of the
retained snapshot. `VariablesModule` overrides it so the declared secret
keys (`tools.SecretVarKeys` — `VAULT_MODULE_SECRET_PATH`,
`VAULT_MODULE_SECRET_TOKEN`, `NETWORK_MODULE_KEY_STORE_PWD`,
`NETWORK_MODULE_TRUST_STORE_PWD`) resolve through a one-shot
`tools.SecretVarProbe` that produces `char[]` directly with no `String` for
the value and nothing retained; keys present only as runtime overrides
(`with`/`withAll`) still resolve through the snapshot — that `String`-typed
override is a documented, operator-initiated residual. The default
delegates to `getSecretCharArray`, so custom implementations are unaffected
(BC-safe additive method).

`withFileLayer(fileValues)` supplies values from the app-owned file
configuration layers (`.conf` / `application.properties` overlay sets): besides
applying them it records WHICH keys are file-layer-sourced so `$ var` can
render an honest `file` origin. The file layer OUTRANKS genuinely
var-sourced (OS env) values — env is the fallback source — while
arg-layer keys keep top precedence and are never overwritten; declared
secret var keys are never injected into the snapshot. The default
delegates to `withAll` (values apply, origin granularity lost — BC-safe
additive method); `fetchFileLayerKeys()` reports the currently
file-layer-sourced keys (default empty). `fetchArgLayerKeys()` is the
bootstrap-arguments counterpart: keys whose current value arrived from
`--KEY=VALUE` command-line pairs resolved by `config.CoreVarBootstrap`
when the `args` source is active — `$ var`/`$ var-get` render them as
`arg`. `with`/`withAll`/`withFileLayer` re-supply clears BOTH layer
marks, so the origin always describes how the current value arrived.

## `LxVarFileParserInt`

```java
public interface LxVarFileParserInt {
    public String formatId();                                  // e.g. "conf"
    public ProcessingResult<Map<String, String>> parseFile(Path file);
}
```

The variable-file parser SPI behind `config.CoreVarBootstrap`'s `file`
source: one stateless, thread-safe contract per supported file FORMAT.
`formatId()` is the `--config-format=` directive value; `parseFile` is
all-or-nothing per file (malformed content, duplicate keys, unreadable
files are error results with an empty map — never a partial apply).
Built-ins self-register in `config.VarFileParserRegistry`: `conf`
(the canonical `DotConfParser` §2.5 grammar), `json` (flat string-valued
object, duplicate fields rejected), `properties` (flat `KEY=VALUE` /
`KEY:VALUE` subset), `txt` (dumb flat `KEY=VALUE`). A new format is a
new parser registered via
`VarFileParserRegistry.register(parser, extensions...)` — zero consumer
changes; parsers never log file contents or values.

## Var bootstrap — `config.CoreVarBootstrap`

The LEVEL-0/LEVEL-1 var resolution engine (universal-app-config plan
S2): the single entry point an L2 `main(String[])` hands its raw
arguments to BEFORE any starter runs. It parses resolver directives
first, resolves the active sources — OS process variables, the app
`DotConfSpec` two-layer overlay plus `--config-manifest`-listed and
explicit `--config-file` entries through the parser SPI, and
`--KEY=VALUE` arguments — into ONE unified
`LxVariablesInt`, and returns it for the app to hand to the starter
chain exactly like the `DotConfOverlay.resolveOverlay` seam (the
starter publishes via `ModuleManager.setVariables` during bootstrap).

```java
// app contract (wired per-app in plan step S5):
ProcessingResult<LxVariablesInt> vars =
    CoreVarBootstrap.process(args, APP_DOTCONF_SPEC);   // spec may be null
if (vars == null || !vars.getSuccess()) { /* honest boot failure */ }
new L2AppStarter(vars.getData()).processingWithResult();
```

**Directive vocabulary** (LEVEL-0 meta-config — consumed by the
resolver, NEVER variables; the `--config*` namespace is core-reserved
and any unknown `--config-*` token fails honestly):

| Directive | Values | Default |
|-----------|--------|---------|
| `--config-source=` | `env`, `file`, `args`, csv, `both` (=env+file), `all` | `env` |
| `--config-file=` | file name/path, repeatable and/or csv | — |
| `--config-manifest=` | manifest file path, repeatable — ONE path per occurrence (never csv); each non-blank, non-`#` line is ONE file spec | — |
| `--config-format=` | registered parser id, repeatable and/or csv | extension inference |
| `--config-dir=` | base dir for relative file specs | cwd |
| `--config-path=` | `relative` (under config-dir/cwd) or `absolute` (cwd-direct) | `relative` |
| `--config-fallback=` | `on` (degrade file failures with WARNING) or `off` | `off` — honest failure |
| `--config-order=` | csv of active sources, HIGHEST precedence first | `VARIABLES_PRECEDENCE_ORDER` var, else `args,file,env` filtered to active |

Non-directive arguments are APP arguments: only `--KEY=VALUE` pairs
become vars, and only when the `args` source is active; everything
else passes through untouched. NO arguments at all reproduces the
historical behavior byte-for-byte — OS variables only. The canonical
default precedence is `args > file > env` — OS env vars are the
FALLBACK layer: consumer-declared args and file config win, env fills
only keys nothing else set. When `--config-order` is absent the
`VARIABLES_PRECEDENCE_ORDER` var (a csv of source names, read from
the ACTIVE args/env layers only — a file-layer value cannot steer
the merge that produces it) may replace the default chain; an
explicit `--config-order` always wins over the var. Precedence
merges sources highest→lowest; file-layer winners
mark `fetchFileLayerKeys` (`file`), arg winners mark
`fetchArgLayerKeys` (`arg`), process-variable winners stay genuinely
system-sourced. Declared secret var keys are never injected from file
layers; arg-supplied secret keys follow the documented `withAll`
runtime-override residual. `--config-manifest=<path>` is the
app-shipped file list: an app ships ONE manifest naming its config
file paths and passes it via main args; core expands every listed
spec (same `--config-dir`/`--config-path` resolution as
`--config-file`) and loads those files BEFORE the spec overlay
merges, so user overlay edits still outrank shipped manifest files
and `--config-file`/`runtime.conf` keep their later positions. A
missing/unreadable manifest is an honest error unless
`--config-fallback=on` skips it; an empty manifest contributes
nothing. Honest failure is the default: unknown
directives, invalid values, missing/unreadable files, within-file
duplicate keys and invalid arg keys are all error results; a key
declared by MORE THAN ONE file source is NOT an error — core logs a
WARNING naming the key and its sources and applies the LATEST file in
resolution order (docker-style last-wins; `runtime.conf`, resolved
last, therefore tops file precedence). A duplicate whose incoming
VALUE is identical to the existing one merges silently — only
differing values warn. `--config-fallback=on` degrades
FILE-source failures only
(the offending file — or the whole spec overlay — is skipped with a
WARNING) while directive and argument errors stay fatal.

Every SUCCESSFUL `process()`/`resolve()` also latches a
`config.VarBootstrapReport` (`CoreVarBootstrap.resolveReport()`): the
active sources, the effective precedence order, `--config-dir`, the
explicit `--config-file` entries with their resolved absolute paths,
every `--config-manifest` entry with its resolved path plus the file
specs each manifest expanded to (load order) with their resolved
absolute paths, and the `runtime.conf` path — paths and source names
only, never values. The latch clears at the start of every resolve and is set only
on success, so a failed bootstrap never leaves a stale report;
`resetReport()` is the test seam. `$ var-stats` renders it in its
"Var sources" section (INACTIVE when bootstrap never ran) alongside a
"Config file layers" section listing every registered `DotConfSpec`'s
resolved shipped/overlay dirs and the `.conf` files present in each
layer via `DotConfOverlay.listConfFiles`.

Since secret-zero s4, `VariablesModule.system()` also EXCLUDES the declared
secret keys from its snapshot entirely — `get`/`isSet`/`asMap` treat them as
absent so core retains no second `String` copy. The JVM floor remains:
`ProcessEnvironment` holds `String` copies for the process lifetime
(see [core/secret-lifecycle.md](../../core/secret-lifecycle.md)).

Obtain via `ModuleManager.getVariables()`; the var builders under
`builders/variables/**` are the canonical consumers.

## `LxVariableFileWriterInt`

```java
public interface LxVariableFileWriterInt {
    public static final String MODULE_KEY = "variable-file-writer";
    public ProcessingResult<Boolean> setValue(String key, String value);
}
```

The file-layer write seam consulted by `$ var-sync` for every
runtime-edited key whose name a registered spec's manifest claims.
An application that owns a writable file configuration layer (the
app-owned `.conf` / `application.properties` overlay set behind
`withFileLayer`) registers an implementation via
`ModuleManager.addAdditionalModule(LxVariableFileWriterInt.MODULE_KEY, writer)`
during bootstrap — typically backed by the app's conf/properties overlay
writer. With no writer registered a claimed key cannot be synced and
`$ var-sync` reports that honestly per key; a failing writer never
vetoes the other keys.
Declared secret var keys are never offered to the writer.

`$ var-set` is RAM-only: it edits the unified register and does NOT
consult this seam — persistence is the explicit `$ var-sync` gesture.

Apps that register their `DotConfSpec` through `config.DotConfSpecRegistry`
(see below) do NOT wire this seam manually — the registry latches the
shared `config.DotConfVariableFileWriterRouter`, which routes each
`$ var-sync` persistence call to the one spec whose manifest claims
the key's prefix.
A foreign writer already occupying the seam makes spec registration fail
honestly (and roll back); the router is released when the last spec
unregisters.

## Universal app-config surface — `config.DotConfSpecRegistry`

The minimal-declaration contract (universal-app-config plan S6): an app
registers its `DotConfSpec` ONCE and receives the whole file-config
surface with zero per-app command or writer classes:

```java
ProcessingResult<Boolean> registered =
    DotConfSpecRegistry.register(APP_DOTCONF_SPEC);   // appName-keyed
```

- **Registry** — static, bounded (`MAX_DOTCONF_SPECS = 8`), synchronized,
  keyed by `DotConfSpec.appName()`. Re-registering the same instance is an
  idempotent success; a different spec under a taken app name, a manifest
  prefix collision (identical or `startsWith`-nested — every config key
  must route to exactly one spec), or a full registry is an honest error.
  `snapshot()`/`find()`/`specForKey()`/`unregister()` mirror the
  `ModuleRebuildRegistry` discipline.
- **Var-sync routing** — there is no separate config command family:
  variable interaction stays on the unified `$ var` / `$ var-get` /
  `$ var-set` / `$ var-sync` surface regardless of var source. `$ var-sync`
  persists only RUNTIME-EDITED keys (the register's overridden set minus
  file-layer and arg-layer winners): a key claimed by exactly one spec's
  manifest prefix routes to that spec's `DotConfWriter` overlay file;
  an edited key no spec claims lands in core's built-in `runtime.conf`
  at the configs root (see below). Declared secret keys and unedited
  keys are never written; dirty marks clear for every successfully
  persisted key so a repeated sync is a no-op.
- **Reload** — `config.DotConfSpecReloader.reloadAll()` is the shared
  fan-out invoked by CONSUMER reload paths (per-app `*-reload-config`
  commands and `ModuleRebuildRegistry` `[module-rebuild]` builders):
  per spec, `DotConfOverlay.resolveOverlay` against the CURRENT
  registered variables then `publishResolvedOverlay` (the only swap
  point), then the `[module-rebuild]` builders with per-builder failure
  isolation. `resolveOverlay` merges `runtime.conf` into the file
  layer LAST (latest-wins, exception-denylist still enforced), so
  `$ var-sync` output round-trips through reloads exactly like through
  restarts. Per-spec and per-builder independence — one failure never
  vetoes the others and every outcome is reported. Other file edits
  made outside the register apply only through such a consumer reload
  or at next boot — there is no universal `$ config-reload`.
- **Persistence** — registration latches
  `DotConfVariableFileWriterRouter` under `LxVariableFileWriterInt.MODULE_KEY`
  so `$ var-sync` persists into the owning spec's user overlay with no
  app wiring (rolled back honestly if the seam is occupied).
- **`runtime.conf`** — core's built-in catch-all file for edited vars no
  spec claims. `CoreVarBootstrap` resolves its path once per `process()`
  call (`RuntimeConfFile`): the root of the active file configuration —
  the `--config-dir` root, else the parent of the first `--config-file`
  (else the first `--config-manifest` entry),
  else the spec's shipped-configs root — and appends it LAST to the
  resolved file list so it loads through the normal parser path (and
  therefore wins file-source duplicates by the latest-wins rule). The
  name is exempted from the spec overlay's manifest warn+skip scan so a
  hand-placed file at the configs root loads silently. With NO file
  source configured (pure env/args mode) no `runtime.conf` exists and
  `$ var-sync` reports that honestly.

Per-app commands (e.g. the lab's `$ lab-reload-all-config`) remain
valid thin wrappers over the same machinery — the universal layer adds
capability, it does not fork semantics.

**Usage** — the real builder pattern (`builders/variables/modules/VaultModuleBuilder.java`):

```java
LxVariablesInt variables = ModuleManager.getVariables();

ProcessingResult<Boolean> vaultUseResult =
    variables.parseBoolean("VAULT_MODULE_USE", false);
ProcessingResult<Integer> vaultPortResult =
    variables.parsePort("VAULT_MODULE_PORT", DEFAULT_VAULT_PORT);
ProcessingResult<String> vaultHostResult =
    variables.parseString("VAULT_MODULE_HOST");   // no default -> error when unset
```

The secrets and remote data-load contracts that share the variable store
(`LxSecretStoreInt`, `LxRemoteSecretsSourceInt`, `LxRemoteSecretsEntriesInt`,
`RemoteSecretEntry`, `LxDataLoadControllerInt`) live in the sibling
`interfaces.secrets` package — see
[secrets.md](secrets.md).

---

**Last verified:** 2.1.0-SNAPSHOT — 2026-12-31
