# Docker template drift — core `docker/java-21/` vs `docker-images/java-21/`

## Mandate and scope

Compare every env var parsed by core's env builders against (a) core's `docker/java-21/*.env.example`
files and (b) the `docker-images` repo `java-21/*.env` template files; compute drift; note
docker-compose differences and other presets. Read-only research roots: core repo
(`/home/main/Projects/Repositories/own/sdks/core`) and docker-images
(`/home/main/Projects/Repositories/own/other/docker-images`). Only variable NAMES were recorded from
`.env` files; values were inspected but are intentionally not reproduced.

## Confirmed facts (evidence)

### Env vars parsed by core builders (`core/src/main/java/io/github/dp3510/core/`)

- `MainConfigurationsBuilder` -> `MainConfigurations` -> `main.env`
  (`builders/env/configurations/MainConfigurationsBuilder.java:27-29`):
  `CORE_AUTO_START`, `APP_NAME`, `IS_APP_ACTIVE`.
- `DebuggingConfigurationsBuilder` -> `DebuggingConfigurations` -> `debugging.env`
  (`DebuggingConfigurationsBuilder.java:26-35`):
  `TOGGLE_TIME_HOURS`, `INFO_OUT_PUT`, `MESSAGE_OUT_PUT`, `SECURITY_OUT_PUT`, `WARNING_OUT_PUT`,
  `ERROR_OUT_PUT`, `EXCEPTION_OUT_PUT`.
- `FileLoggingConfigurationsBuilder` -> `FileLoggingConfigurations` -> `debugging.env`
  (`FileLoggingConfigurationsBuilder.java:60-70`):
  `FILE_LOGGING_ENABLED`, `FILE_LOGGING_BASE_DIRECTORY`, `FILE_LOGGING_MODE`,
  `FILE_LOGGING_ALL_IN_ONE_FILE_NAME`, `FILE_LOGGING_INFO_OUT_PUT`, `FILE_LOGGING_MESSAGE_OUT_PUT`,
  `FILE_LOGGING_SECURITY_OUT_PUT`, `FILE_LOGGING_WARNING_OUT_PUT`, `FILE_LOGGING_ERROR_OUT_PUT`,
  `FILE_LOGGING_EXCEPTION_OUT_PUT`. Valid modes: `ALL_IN_ONE`, `PER_TYPE`, `MIXED`
  (`FileLoggingConfigurationsBuilder.java:37-42`).
- `NetworkConfigurationsBuilder` -> `NetworkConfigurations` -> `network.env`
  (`NetworkConfigurationsBuilder.java:62-98`):
  `APP_PORT`, `SSL_ENABLED`, `SSL_CONTEXT_NAME`, `TLS_VERSION`, `mTLS_ENABLED` (lowercase `m`),
  `KEY_STORE_PATH`, `KEY_STORE_TYPE`, `TRUST_STORE_PATH`, `TRUST_STORE_TYPE`, `KEY_STORE_ALIAS`.
- `VaultConfigurationsBuilder` -> `VaultConfigurations` -> `vault.env`
  (`VaultConfigurationsBuilder.java:36-61`):
  `VAULT_USE`, `VAULT_PROTOCOL`, `VAULT_PORT`, `VAULT_HOST` (host required only when `VAULT_USE=true`).
- `ClientsConfigurationsBuilder` -> `ClientsConfigurations` -> `clients.env`
  (`ClientsConfigurationsBuilder.java:60-81`):
  `CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS`, `CUSTOM_HTTP_CLIENT_TLS_VERSION`,
  `BUILD_CUSTOM_HTTP_CLIENT`, `DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS`,
  `DEFAULT_HTTP_CLIENT_TLS_VERSION`, `BUILD_DEFAULT_HTTP_CLIENT`,
  `TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS`, `TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION`,
  `BUILD_TRUST_EVERY_ONE_HTTP_CLIENT`, `HTTP_REQUESTS_TIME_OUT_MS`.
- Env secret loaders (`secrets.env`):
  `VaultSecretsEnvLoader.java:29-30` reads `NTW_VAULT_SECRET_PATH`, `NTW_VAULT_SECRET_TOKEN`;
  `NetworkSecretsEnvLoader.java:42,51` reads `KEY_STORE_PWD`, `TRUST_STORE_PWD`.
- No other env parsing exists in `core/src/main/java` (grep for `System.getenv` / `environment.parse*`
  returns only the above; `Environment` wraps `System.getenv()` at `tools/Environment.java:24`).
  `INFR_VAULT_SECRET_*`, `APP_AUTH_CLEAR_KEY`, `APP_ACCESS_TOKEN`, and all `infr.env` vars
  (`IS_SERVICE`, `IS_SERVER`, `IS_CONNECTED_TO_INFRASTRUCTURE`, `INFRASTRUCTURE_SERVER_*`,
  `HAS_REMOTE_CONFIG`, `REMOTE_CONFIG_*`, `HAS_REMOTE_SERVICE_REPORT`, `REMOTE_SERVICE_REPORT_NAME`)
  are NOT parsed by core — they belong to the infra-plane-integration-sdk / consuming layer.

### Core repo `docker/java-21/*.env.example` contents

- `.env.example`: `APP_ROOT_PATH`, `APP_DATA_PATH`, `APP_TLS_PATH`, `APP_LOGS_PATH`,
  `SHARED_DATA_PATH`, `APP_IPV4`, `APP_NET_PORT`, `CONTAINER_PORT`, `CONTAINER_NAME`, `UID`, `GID`,
  `JAVA_OPTS`, `JAR_NAME`.
- `core-env/main.env.example`: `CORE_AUTO_START`, `APP_NAME`, `IS_APP_ACTIVE`.
- `core-env/debugging.env.example`: all 7 console vars AND all 10 `FILE_LOGGING_*` vars
  (lines 1-23) — file-logging vars are ALREADY present.
- `core-env/network.env.example`: all 10 network vars.
- `core-env/clients.env.example`: all 10 client vars.
- `core-env/vault.env.example`: `VAULT_USE` + commented `VAULT_TLS_VERSION` (NOT parsed by code),
  `VAULT_PROTOCOL`, `VAULT_HOST`, `VAULT_PORT`.
- `core-env/secrets.env.example`: `NTW_VAULT_SECRET_PATH`, `NTW_VAULT_SECRET_TOKEN`,
  `INFR_VAULT_SECRET_PATH`, `INFR_VAULT_SECRET_TOKEN`, `APP_AUTH_CLEAR_KEY`, `APP_ACCESS_TOKEN`,
  `KEY_STORE_PWD`, `TRUST_STORE_PWD`.
- `add-env/infr.env.example`: the 10 infr vars PLUS a stray non-var line at line 16:
  `root@main-HP-Notebook:<shared-data-path>` — looks like a leaked shell-prompt/hostname fragment,
  present only in core's example (not in docker-images `infr.env`).
- `add-env/add.env.example`: comments only.

### docker-images `java-21/` contents (names only)

- `.env`: same 13 names as core `.env.example` (incl. `APP_LOGS_PATH`, `SHARED_DATA_PATH`).
- `core-env/main.env`: same 3 vars.
- `core-env/debugging.env`: same 17 vars (all `FILE_LOGGING_*` present); `FILE_LOGGING_MODE` shows
  options `ALL_IN_ONE / PER_TYPE` — `MIXED` is not mentioned although the code accepts it.
- `core-env/network.env`, `clients.env`, `vault.env`, `secrets.env`: same var names as core's
  examples (vault.env also carries commented `VAULT_TLS_VERSION`).
- `add-env/infr.env`: same 10 vars, WITHOUT the stray `root@main-HP-Notebook` line.
- `add-env/add.env`: comments only.
- `docker-compose.yml` (java-21/docker-compose.yml): identical to core's except line 19:
  an ENABLED hardcoded entry `- /srv/docker-fs/conts/shared-data/configs/shared.env`
  (host-specific path, not a placeholder), where core has commented `#- ./add-env/shared.env`.
- No other presets: only `java-21/` exists; `docker/README.md` holds notes only.

### Drift summary

- (a) Missing from core's `*.env.example`: NONE — every core-parsed env var is already represented.
  The reported "debugging.env lacks file-logging vars" is stale; they exist at
  `docker/java-21/core-env/debugging.env.example:12-23`.
- (b) Missing from docker-images `*.env`: NONE.
- Example vars not parsed by core: `INFR_VAULT_SECRET_*`, `APP_AUTH_CLEAR_KEY`, `APP_ACCESS_TOKEN`
  (SDK-layer secrets — correct to keep), commented `VAULT_TLS_VERSION` (dead in code — stale), and
  the stray `root@main-HP-Notebook:<shared-data-path>` line in core `infr.env.example:16` (bug).
- Content deltas: `FILE_LOGGING_MODE` option list omits `MIXED` in docker-images (and core's example
  uses a bare `<file-logging-mode>` placeholder that also doesn't enumerate modes).

## Implementation implications

- The env-var coverage task is essentially already done; remaining fixes are cosmetic:
  1. Remove the stray `root@main-HP-Notebook:<shared-data-path>` line from
     `docker/java-21/add-env/infr.env.example:16`.
  2. Optionally enumerate `ALL_IN_ONE / PER_TYPE / MIXED` for `FILE_LOGGING_MODE` in
     `debugging.env.example` (and upstream in docker-images).
  3. Optionally drop or annotate commented `VAULT_TLS_VERSION` (not parsed by `VaultConfigurationsBuilder`).
  4. Keep core's commented `#- ./add-env/shared.env` (correct, generic); docker-images' hardcoded
     `/srv/docker-fs/...` line is an operator-specific active entry in that repo.
- Compose files are otherwise in sync; core's version adds clarifying header comments.

## Contradictions, risks, open questions

- The mandate premise (file-logging vars missing) is contradicted by current files — verify the user
  wasn't looking at an older checkout or the docker-images copy before "fixing".
- Open question: does updating docker-images require its own branch/commit (separate repo, out of
  scope for a core change)? Flag for user.
- `VAULT_TLS_VERSION` appears in both env files but is never parsed — clarify intent before removing.
- Risk: `docker-images/java-21/docker-compose.yml:19` enables a hardcoded host path env file — is that
  intentional for that repo (it holds operator-ready values) vs core's generic template?

## Sources inspected

- core builders: `core/src/main/java/io/github/dp3510/core/builders/env/configurations/*.java`
- core loaders: `core/src/main/java/io/github/dp3510/core/loaders/env/secrets/*.java`
- core docker template: `docker/java-21/**`, `expl/docker/java-21-template-expectations.md`
- docker-images: `java-21/**`, `java-21/README.md`, `docker/README.md`
- core docs: `docs/1.5.0/components/DataLoadController.md`, `expl/vault/vault-expectations.md`
