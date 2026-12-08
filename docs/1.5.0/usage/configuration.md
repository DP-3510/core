# Configuration usage

## Runtime Environment

`core.tools.Environment` is the immutable configuration source. `Environment.system()` reads process environment variables; `Environment.of(map)` creates an explicit source; `with(key, value)` returns a new overlaid instance.

Core bootstrap stores the selected instance in `ModuleManager`. Builders and loaders consume that runtime source, so terminal edits can be observed without mutating the JVM process environment.

## Safe defaults and required values

Configuration objects have safe default states. Most values are optional until their feature is enabled. Examples:

- `FILE_LOGGING_BASE_DIRECTORY` is required only when `FILE_LOGGING_ENABLED=true`;
- Vault connection values matter only when `VAULT_USE=true`;
- client timeouts matter only when the corresponding client is built.

Invalid feature configuration fails the build clearly instead of silently falling back to an unsafe value.

## Editing at runtime

```text
$ edit-env
$ rebuild-conf
```

`$ edit-env` updates the immutable runtime environment by replacing it with an overlaid instance. `$ rebuild-conf` rebuilds configuration modules. File-logging output-toggle-only changes are applied without creating a new run folder; lifecycle changes restart file logging.

## Secrets

Secret values are loaded separately from ordinary configuration. Environment secrets are read first; remote Vault loading can then provide additional secret material. Output tooling redacts secret-like values, but applications must still avoid printing raw Vault responses or secret-bearing objects.
