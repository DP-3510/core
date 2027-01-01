# Migration guide — `2.0.x` → `2.1.0`

This guide is the breaking-change reference for consumers upgrading core from the
`2.0.x` line (`2.0.1` and earlier) to `2.1.0`. Consumers still on `1.5.x` must first apply
[Migration — `1.5.x` → `2.0.0`](migration.md), then this guide.

## Status and scope

- `2.1.0` is the upcoming release — it is **not yet on Maven Central**. The
  renames below are final for the `2.1.0` line: no deprecated aliases, forwarding stubs, or
  dual packages are provided, and `2.0.x` bytecode does not link against `2.1.0`.
- The Maven coordinate is unchanged: `io.github.dp-3510:core` — consumers only bump
  `<version>` (and recompile). The Java package root `io.github.dp3510.core` is unchanged.
- The breaking surface of `2.1.0` is the **environment-variable → var API rename** plus the
  associated command renames. Everything else added in `2.1.0` (the universal var provider,
  `.conf` file machinery, layer-colored output, `$ rb-modules` fan-out, `$ var-sync`, …) is
  additive — see [CHANGELOG.md](../../CHANGELOG.md) `[Unreleased]`.
- OS-level environment variable NAMES are unchanged: `*_ENV_VAR` knobs, `PATH`, and friends
  are still read from the real process environment. Only the Java/command surface was renamed.

## Compatibility matrix

| Line | Maven coordinate | Var API | Consumer effect |
| --- | --- | --- | --- |
| `2.0.x` | `io.github.dp-3510:core:2.0.1` | `interfaces.environment.*`, `$ env`/`$ env-var`/`$ env-edit` | Published line (`2.0.1` is the latest Central release; `2.0.2` exists as tag `v2.0.2` but was never published); source/binary identity of the previous line; not compatible with `2.1.0`. |
| `2.1.0` | `io.github.dp-3510:core:2.1.0` (upcoming release — not yet on Maven Central) | `interfaces.variables.*` + `interfaces.secrets.*`, `$ var`/`$ var-get`/`$ var-set`/`$ var-sync` | Same coordinate and package root; requires version bump, import/package rewrites, command updates, and recompilation. |

## 1. Version and dependency changes

| Area | `2.0.x` | `2.1.0` | Migration consequence |
| --- | --- | --- | --- |
| Version | `2.0.1` (latest published; `2.0.2` tagged but unpublished) | `2.1.0` | Bump `<version>` once `2.1.0` is released; coordinate unchanged. |
| Java | Java 27 (`maven.compiler.release=27`, class-file 71) | unchanged | No runtime realignment needed — the JDK floor did not move in this release. |
| Var API | `interfaces.environment.*` | `interfaces.variables.*` + `interfaces.secrets.*` | Every `env`-named import must be rewritten (see §2–§3); no aliases exist. |
| Var precedence | `args > env > file` | `args > file > env` | Behavior change, not just a rename — see §4. |

## 2. Package moves

| Old package (`2.0.x`) | New package (`2.1.0`) | Contents |
| --- | --- | --- |
| `io.github.dp3510.core.interfaces.environment` | `io.github.dp3510.core.interfaces.variables` | Var contracts: `LxVariablesInt`, `LxVarFileParserInt`, `LxVariableFileWriterInt`. |
| `io.github.dp3510.core.interfaces.environment` | `io.github.dp3510.core.interfaces.secrets` (**new package**) | Secrets contracts split out: `LxSecretStoreInt`, `LxRemoteSecretsEntriesInt`, `LxRemoteSecretsSourceInt`, `LxDataLoadControllerInt`, `RemoteSecretEntry`. |
| `io.github.dp3510.core.builders.env.modules` | `io.github.dp3510.core.builders.variables.modules` | The `*ModuleBuilder` classes. |
| `io.github.dp3510.core.loaders.env.secrets` | `io.github.dp3510.core.loaders.variables.secrets` | Secrets var-loader modules (`*VarLoaderModule`). |
| *(new)* | `io.github.dp3510.core.config` | Universal var machinery: `CoreVarBootstrap`, `DotConf*`/`Json*`/`Properties*`/`Txt*` file parsers and writers, `VarFileParserRegistry`, `VarBootstrapReport`, `DotConfSpec*` app-declaration contracts. |

`interfaces.environment` no longer exists — it was **split**: var contracts went to
`interfaces.variables`, secrets contracts to `interfaces.secrets`. Every importer must update
its imports; no forwarding stubs are provided.

## 3. Class, method, and command renames

### 3.1 Core var API

| `2.0.x` | `2.1.0` |
| --- | --- |
| `interfaces.environment.LxEnvironmentInt` | `interfaces.variables.LxVariablesInt` |
| `tools.EnvironmentModule` | `tools.VariablesModule` |
| `ModuleManager.getEnvironment()` / `setEnvironment()` | `ModuleManager.getVariables()` / `setVariables()` |
| `ModuleManager.existEnvironmentVariable(...)` / `setEnvironmentVariable(...)` | `ModuleManager.existsVariable(...)` / `setVariable(...)` |
| `builders.env.modules.*` | `builders.variables.modules.*` (package move; class names unchanged) |
| `loaders.env.secrets.*EnvLoaderModule` | `loaders.variables.secrets.*VarLoaderModule` |
| `tools.SecretEnvProbe` / `tools.SecretEnvKeys` | `tools.SecretVarProbe` / `tools.SecretVarKeys` |
| `terminal.tools.EnvironmentInspectorTool` | `terminal.tools.VariableInspectorTool` |

Secrets-side contracts moved packages without renaming:
`LxSecretStoreInt`, `LxRemoteSecretsEntriesInt`, `LxRemoteSecretsSourceInt`,
`LxDataLoadControllerInt`, and `RemoteSecretEntry` now live under
`io.github.dp3510.core.interfaces.secrets`.

### 3.2 Terminal commands

| `2.0.x` | `2.1.0` | Notes |
| --- | --- | --- |
| `$ env` | `$ var` | Lists the sorted variables table (NAME, VALUE redacted for sensitive names, length, STATE). |
| `$ env-var` | `$ var-get` | Inspects one variable in detail. |
| `$ env-edit` | **merged into `$ var-set`** | One set verb — creating a variable IS setting it. `$ var-set` edits the runtime register only (RAM), never a file and never the OS environment. |
| — | `$ var-sync` (**new**) | The explicit register→file persistence gesture: writes only runtime-edited keys — spec-manifest-claimed keys route to the owning spec's user overlay, unclaimed ones land in `configs/runtime.conf`. There is no auto-sync. |
| `$ config-set` / `$ config-reload` / `$ config-list` | **removed** | This short-lived universal family (added earlier in the `2.1.0` cycle, never released) was dropped as architecturally mismatched: file-sourced vars interact through the same `$ var-*` surface as env vars, and `$ var-sync` owns persistence. `DotConfSpec*` machinery remains as file-source plumbing; reloads run through consumer-registered `DotConfSpecReloader` paths. |
| — | `$ var-stats` (**extended**) | Gains "Var sources" (`VarBootstrapReport`: active env/file/args sources, effective precedence order, resolved `--config-file` paths) and "Config file layers" (per-`DotConfSpec` shipped/overlay dirs and manifest coverage) sections. |
| — | `$ log-retention`, `$ mod-list` (**new**) | File-log retention dry-run/plan command and the read-only module-listing command. |

Command classes were renamed accordingly (`VarListCommand`, `VarGetCommand`,
`SetVariableCommand`, `VarSyncCommand`).

### 3.3 Secret-origin state label

The `$ var` table's per-row STATE column renamed the secret origin:
`secret-env` → `secret-var` (masked live-secret rows sourced from the wiped probe).
`system` / `file` / `arg` / `override` are unchanged.

## 4. Behavior changes (not just renames)

- **Var-source precedence flipped.** The default merge order is now
  `args > file > env` (was `args > env > file`): bootstrap `--KEY=VALUE` args and
  app `.conf`/file layers beat OS environment variables, which now fill only keys nothing
  else set. Applies at `CoreVarBootstrap` merge time and on every `DotConfOverlay` resolve.
  Consumers relying on an OS env var overriding a file value must move the value into args or
  remove it from the file layer. The order is overridable via the new
  `VARIABLES_PRECEDENCE_ORDER` var or the `--config-order` bootstrap directive.
- **`MAIN_MODULE_CORE_AUTO_START` now defaults to `true`.** Phase-2 bootstrap (additional
  modules, HTTP clients, secret loading) was opt-in via a var most consumers never set;
  the default is now `true` and `false` remains the explicit opt-out. A `MAIN_MODULE`
  fallback now runs the full bootstrap on factory defaults.
- **`$ help` listing is now layer-grouped and declaration-driven.** Commands group by
  resolved source layer (declared `LxCommandInt.fetchCommandLayer()` id wins, else package
  inference) with per-category tables inside each layer. Until an SDK/app layer registers
  its `LayerDescriptorRegistry` descriptor, `$ help` shows the generic resolved id —
  register descriptors at YOUR bootstrap (resolve-first via
  `LayerDescriptorRegistry.resolve()`, never re-latch).
- **Routine diagnostics moved from `MESSAGE` to `INFO`.** Parse results, chain-segment
  lifecycle, meta-flag extraction, approval decisions, and per-request progress lines that
  logged at `MESSAGE` now log at `INFO` (suppressed by default via `*_OUT_PUT` toggles);
  `MESSAGE` is reserved for genuine milestones. Consumers asserting on log output should
  re-check.
- **App-session log directory naming changed.** Level-1 run directories are now
  `<app-slug>-<yyyy.MM.dd>-<runIndex>` instead of timestamped names; existing timestamped
  sessions stay recognizable to retention/audit but are never produced anymore.
- **`LxWorkloadInt.isProgressReportingEnabled()`** — new BC-safe `default` method
  (returns `true`); workloads can suppress terminal progress sessions for a run.
- **`LxModuleRebuildInt` + `ModuleRebuildRegistry`** — consumers register ONE rebuild
  builder per configuration surface; `$ rb-modules` invokes them after the core rebuild
  pass. See [guides/configuration.md](configuration.md) and
  [guides/layer-colored-output.md](layer-colored-output.md) for the companion output
  contract.

## 5. What did NOT change

- Maven coordinate `io.github.dp-3510:core`, package root `io.github.dp3510.core`, and the
  Java 27 floor.
- OS environment variable names and the `System.getenv()` snapshot semantics —
  `VariablesModule.system()` still captures the process environment; the env→var rename is
  surface-only.
- Secrets storage semantics: `char[]`-only handling, defensive copies, `@Sensitive`
  redaction, and Vault loading are unchanged apart from the package move.

---

**Last verified:** 2.1.0 — 2027-01-01
