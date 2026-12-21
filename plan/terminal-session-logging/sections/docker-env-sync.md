# Section — Docker / env sync (`terminal-session-logging`)

Scope: bring core's `docker/java-21/` template and the sibling `docker-images` repo's `java-21/`
presets into honest sync with the env vars core actually parses — including the TWO NEW vars
introduced by this initiative — and remove template drift.

Research basis: `research/docker-template-drift.md` (with one correction found during planning —
see below). New-var contract: `sections/terminal-session-capture.md` §4; canonical step:
`file-logging-config-surface` in `sections/steps-core.md`.

## Confirmed current state

- Pre-existing env-var **coverage is already in sync** for all vars parsed before this
  initiative: every var parsed by core builders is already represented in both core
  `docker/java-21/**/*.env.example` and docker-images `java-21/**/*.env`. The intake premise
  "debugging.env lacks file-logging vars" is stale — all ten `FILE_LOGGING_*` vars exist at
  `docker/java-21/core-env/debugging.env.example:12-23` (core) and `java-21/core-env/debugging.env`
  (docker-images).
- THIS initiative adds two new parsed vars — `FILE_LOGGING_TERMINAL_CAPTURE` (boolean, default
  `true`) and `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME` (string, default
  `"terminal-session.log"`) — parsed by `FileLoggingConfigurationsBuilder` in step
  `file-logging-config-surface`. Shipping them absent from the docker presets would recreate the
  exact drift this initiative fixes (critic F1). Both presets MUST gain them.
- Real pre-existing drift is cosmetic/bug-level only (details below).

## Correction to research

`research/docker-template-drift.md` states docker-images `add-env/infr.env` has NO stray line.
Verification on 2026-12-12 shows it DOES contain one, with a different payload:
`/home/main/Projects/Repositories/own/other/docker-images/java-21/add-env/infr.env:16` =
`root@main-HP-Notebook:/srv/docker-fs` (a leaked shell prompt + host path). So the stray-line bug
exists in BOTH repos and must be fixed in both.

## Decisions — core repo (`/home/main/Projects/Repositories/own/sdks/core`, branch `dev`)

Exact edits, all under `docker/java-21/`:

### Cosmetic drift (independent of implementation — step `docker-env-template-sync`)

1. **`add-env/infr.env.example`** — delete line 16, the stray leaked line
   `root@main-HP-Notebook:<shared-data-path>`. It is not a valid env assignment, is not parsed by
   anything, and leaks a developer hostname. File ends at line 15
   (`REMOTE_SERVICE_REPORT_NAME=<remote-service-report-name>`).
2. **`core-env/debugging.env.example`** — replace
   `FILE_LOGGING_MODE=<file-logging-mode>` (line 12) with
   `FILE_LOGGING_MODE=ALL_IN_ONE / PER_TYPE / MIXED` so the example enumerates the three values the
   builder accepts (`FileLoggingConfigurationsBuilder.java:37-42`). This matches the docker-images
   convention of listing the option set as the example value; operators still must pick one concrete
   value, consistent with the template's "replace placeholders before use" contract.
3. **`core-env/vault.env.example`** — remove the dead commented line
   `#VAULT_TLS_VERSION=TLSv1.3` (line 2). `VaultConfigurationsBuilder` never parses
   `VAULT_TLS_VERSION`; keeping it implies a supported knob that does not exist. (Alternative —
   annotate it as reserved — was rejected: a commented-out var with no parser is pure noise.
   Revisit only if vault TLS configuration is actually planned.)
4. **`docker-compose.yml`** — NO change. Core's commented generic entries
   `#      - ./add-env/infr.env`, `#      - ./add-env/add.env`,
   `#      - ./add-env/shared.env  # optional operator-created shared env file` are correct template
   behavior; `expl/docker/java-21-template-expectations.md:46` already documents the optional
   shared-env workflow.
5. **`expl/docker/java-21-template-expectations.md`** — NO change required. It documents file
   layout and copy semantics, not variable names; nothing it states becomes false. (Verification
   step re-checks this.)
6. **`docs/1.5.0/integration/docker-java-21.md`** — NO change required; it likewise does not
   enumerate env vars.

### New session-capture vars (step `docker-env-session-vars`, depends_on `file-logging-config-surface`)

7. **`core-env/debugging.env.example`** — append after
   `FILE_LOGGING_EXCEPTION_OUT_PUT=true` (end of file), matching the file's comment +
   placeholder conventions:

   ```bash
   # Terminal session capture mirrors all console output and submitted user input into a
   # dedicated file inside the run directory. Enabled by default when file logging is on;
   # set to false to keep only ProcessingResult file entries.
   FILE_LOGGING_TERMINAL_CAPTURE=<boolean>
   FILE_LOGGING_TERMINAL_SESSION_FILE_NAME=<terminal-session-file-name>
   ```

   Defaults per `terminal-session-capture.md` §4: capture `true`, file name
   `terminal-session.log`. The `<...>` placeholder style matches the file's existing
   `<boolean>`/`<file-logging-directory>` placeholders.

## Decisions — docker-images repo (`/home/main/Projects/Repositories/own/other/docker-images`,
currently on branch `dev`)

This is a separate repository with operator-ready values, not a `.example` template. Proposed edits
(only if the user approves touching that repo — see Open questions; step `docker-images-sync` is
BLOCKED on that decision, not on a step id):

1. **`java-21/add-env/infr.env:16`** — delete the stray `root@main-HP-Notebook:/srv/docker-fs` line.
   Same bug as core; leaks a hostname and a host-specific path into a shared repo file.
2. **`java-21/core-env/debugging.env`** — change
   `FILE_LOGGING_MODE=ALL_IN_ONE / PER_TYPE` to `FILE_LOGGING_MODE=ALL_IN_ONE / PER_TYPE / MIXED`
   so the documented option set matches `FileLoggingConfigurationsBuilder`.
3. **`java-21/core-env/debugging.env`** — append the two new vars after
   `FILE_LOGGING_EXCEPTION_OUT_PUT=true`, matching this file's concrete-value convention
   (e.g. `FILE_LOGGING_ENABLED=false / true`, `FILE_LOGGING_BASE_DIRECTORY=/app-name/logs`):

   ```bash
   FILE_LOGGING_TERMINAL_CAPTURE=true / false
   FILE_LOGGING_TERMINAL_SESSION_FILE_NAME=terminal-session.log
   ```

   `depends_on: file-logging-config-surface` — do not publish env names the code does not parse.
4. **`java-21/core-env/vault.env:2`** — remove the dead `#VAULT_TLS_VERSION=TLSv1.3` line (same
   rationale as core).
5. **`java-21/docker-compose.yml:19`** — LEAVE AS IS (recommended). The enabled
   `- /srv/docker-fs/conts/shared-data/configs/shared.env` mount is operator-specific active config,
   which is the purpose of this repo (it holds real values; core's template deliberately ships only
   commented generic entries). Changing it to a placeholder would break that repo's operator-ready
   role. Flagged as an open question for user confirmation rather than silently "fixing".
6. No other drift: `.env`, `main.env`, `network.env`, `clients.env`, `secrets.env`,
   `add.env` all match core's var-name coverage.

## What this section does NOT cover

- `docs/1.5.0/arguments/` contract pages for the two new vars — owned by the docs step
  `docs-arguments-env-vars` in `docs-and-publication.md`.
- `FileLogging.md`/`TerminalProgress.md` prose — owned by `docs-progress-capture` in
  `sections/steps-core.md`.

## Open questions (for the approval gate / user)

- **docker-images publication**: the repo is separate; does the user want the edits above committed
  there (own branch + commit), or left for the operator? PLAN.md open question — unresolved; step
  `docker-images-sync` stays BLOCKED until answered.
- `VAULT_TLS_VERSION`: confirm removal is acceptable in both repos (vs. keeping as a documented
  reserved knob).
- docker-images `docker-compose.yml:19` hardcoded `/srv/docker-fs/...` mount: confirm "leave as
  operator config" is intended.
