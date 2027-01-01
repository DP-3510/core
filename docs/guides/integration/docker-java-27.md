# Java 27 Docker application setup

Core is a library, not a standalone executable. The Docker configuration in
`docker/java-27/` is a reusable template for applications that use core and produce an executable
application JAR.

The template mirrors the `DP-3510/docker-images` repository, directory `java-27`.

## Files

The repository tracks `.example` templates only. Docker Compose references the operator-created real
files shown in the copy instructions below.

```text
docker/java-27/
├── .env.example                # template for container, paths, network, JVM, and JAR values
├── docker-compose.yml          # Java 27 container definition
├── add-var/
│   ├── add.env.example         # template for application-specific additional configuration
│   └── infr.env.example        # template for infrastructure integration configuration
└── core-var/
    ├── main.env.example        # template for core main configuration
    ├── main.filled.env.example # filled custom example; IS_CUSTOM=true
    ├── debugging.env.example   # template for core logging configuration
    ├── debugging.filled.env.example # filled custom example; IS_CUSTOM=true
    ├── network.env.example     # template for application network/SSL configuration
    ├── network.filled.env.example # filled custom example; IS_CUSTOM=true
    ├── clients.env.example     # template for HTTP client configuration
    ├── clients.filled.env.example # filled custom example; IS_CUSTOM=true
    ├── vault.env.example       # template for Vault configuration
    ├── vault.filled.env.example # filled custom example; IS_CUSTOM=true
    ├── execution.env.example   # template for execution engine configuration
    ├── execution.filled.env.example # filled custom example; IS_CUSTOM=true
    ├── performance.env.example # template for performance tuning configuration
    ├── performance.filled.env.example # filled custom example; IS_CUSTOM=true
    ├── progress.env.example    # template for terminal progress configuration
    ├── progress.filled.env.example # filled custom example; IS_CUSTOM=true
    ├── terminal.env.example    # template for terminal configurations knobs
    ├── terminal.filled.env.example # filled custom example
    ├── runtime-resilience.env.example # template for runtime resilience knobs
    ├── runtime-resilience.filled.env.example # filled custom example
    ├── variables.env.example   # template for variables/.conf machinery knobs
    ├── variables.filled.env.example # filled custom example
    ├── root-protection.env.example # template for root registry protection configuration
    ├── root-protection.filled.env.example # filled custom example; IS_CUSTOM=true
    ├── secrets.env.example     # secret placeholders; never commit real values
    ├── secrets.filled.env.example # filled custom example values
    ├── security.env.example    # template for token security configuration
    └── security.filled.env.example # filled custom example; IS_CUSTOM=true
```

Each `core-var/*.env.example` template has a `*.filled.env.example` sibling that sets
every variable to a concrete custom value — families that own an `*_IS_CUSTOM` module
switch set it to `true` in the filled file. Filled files are
reference examples for operators; review them before use — `secrets.filled.env.example`
in particular must never carry real secret values.

## Copy the templates before editing

Copy `docker/java-27/` into the application deployment workspace or keep it in the application
repository. From the directory containing `docker-compose.yml`, create the real .env files
with these exact commands:

```bash
cp .env.example .env
cp add-var/add.env.example add-var/add.env
cp add-var/infr.env.example add-var/infr.env
for file in core-var/*.env.example; do
    cp "$file" "${file%.example}"
done
```

The commands create `.env`, `add-var/add.env`, `add-var/infr.env`, and one real `core-var/*.env`
file beside each `core-var/*.env.example` template. These real files are local operator files. They
are intentionally not committed templates, and real values must never be committed. If the optional
`add-var/shared.env` line in `docker-compose.yml` is enabled, create that file locally as well.

## How to use it

1. Edit the operator-created `.env`:
   - `APP_ROOT_PATH` — host directory containing application data and TLS files;
   - `APP_DATA_PATH` — application data path inside the container;
   - `APP_TLS_PATH` — TLS path inside the container;
   - `APP_IPV4` and `APP_NET_PORT` — external network values;
   - `CONTAINER_PORT` and `CONTAINER_NAME` — container values;
   - `JAR_NAME` — executable application JAR copied into the data directory.
2. Edit every operator-created file in `core-var/` according to the core variables contracts
   documented in [reference/configuration/variables/](../../reference/configuration/variables/).
3. Edit the operator-created files in `add-var/` for application-specific and infrastructure
   integration values when those files are used.
4. Replace template placeholders such as `<boolean>`, `<application-name>`, and
   `<application-jar-name>` with one concrete value. The template is not meant to be used without
   editing.
5. Put real secrets only into a protected deployment variables. Never commit real passwords,
   Vault tokens, keystores, truststores, or operator-created `.env`/`*.env` files.
6. Start the application with Docker Compose from the directory containing `docker-compose.yml`:

```bash
docker compose --env-file .env up -d
```

The compose file uses `eclipse-temurin:27-jdk`, enables `tty` and `stdin_open` for the interactive
core terminal, mounts application data/TLS directories, and starts the application through:

```bash
java ${JAVA_OPTS} -jar ${APP_DATA_PATH}/${JAR_NAME}
```

## Networking

The template expects an external Docker network named `docker_subnet` and assigns
`APP_IPV4` to the container. Create or adjust that network before starting the service, or remove
the custom `networks` section and use standard Docker networking.

## Terminal behavior

`tty: true` and `stdin_open: true` are intentional. They allow the core interactive terminal and
console line editing to work in an attached container. Use an attached/interactive workflow when
operating terminal commands.

## Secrets and TLS

`core-var/secrets.env.example` contains placeholders only. The operator-created
`core-var/secrets.env` is the local file used at runtime. Prefer Vault or protected deployment
secrets for real values. The TLS directory is mounted read-only inside the container. Do not place
private keys or secret .env files in a public repository.

## Core version notes

The variable names follow the core module naming model (`MAIN_MODULE_*`,
`DEBUGGING_MODULE_*`, `PERFORMANCE_MODULE_*`, plus the already-prefixed domain variables). Package
names do not affect Docker configuration. The application JAR must be built against the desired core
version.
**Last verified:** 2.0.0 — 2026-12-30
