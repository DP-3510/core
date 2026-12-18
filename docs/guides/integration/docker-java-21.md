# Java 21 Docker application setup

Core is a library, not a standalone executable. The Docker configuration in
`docker/java-21/` is a reusable template for applications that use core and produce an executable
application JAR.

The template mirrors the `DP-3510/docker-images` repository, directory `java-21`.

## Files

The repository tracks `.example` templates only. Docker Compose references the operator-created real
files shown in the copy instructions below.

```text
docker/java-21/
├── .env.example                # template for container, paths, network, JVM, and JAR values
├── docker-compose.yml          # Java 21 container definition
├── add-env/
│   ├── add.env.example         # template for application-specific additional configuration
│   └── infr.env.example        # template for infrastructure integration configuration
└── core-env/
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
    ├── root-protection.env.example # template for root registry protection configuration
    ├── root-protection.filled.env.example # filled custom example; IS_CUSTOM=true
    ├── secrets.env.example     # secret placeholders; never commit real values
    ├── secrets.filled.env.example # filled custom example values
    ├── security.env.example    # template for token security configuration
    └── security.filled.env.example # filled custom example; IS_CUSTOM=true
```

Each `core-env/*.env.example` template has a `*.filled.env.example` sibling that sets
every variable to a concrete custom value with `*_IS_CUSTOM=true`. Filled files are
reference examples for operators; review them before use — `secrets.filled.env.example`
in particular must never carry real secret values.

## Copy the templates before editing

Copy `docker/java-21/` into the application deployment workspace or keep it in the application
repository. From the directory containing `docker-compose.yml`, create the real environment files
with these exact commands:

```bash
cp .env.example .env
cp add-env/add.env.example add-env/add.env
cp add-env/infr.env.example add-env/infr.env
for file in core-env/*.env.example; do
    cp "$file" "${file%.example}"
done
```

The commands create `.env`, `add-env/add.env`, `add-env/infr.env`, and one real `core-env/*.env`
file beside each `core-env/*.env.example` template. These real files are local operator files. They
are intentionally not committed templates, and real values must never be committed. If the optional
`add-env/shared.env` line in `docker-compose.yml` is enabled, create that file locally as well.

## How to use it

1. Edit the operator-created `.env`:
   - `APP_ROOT_PATH` — host directory containing application data and TLS files;
   - `APP_DATA_PATH` — application data path inside the container;
   - `APP_TLS_PATH` — TLS path inside the container;
   - `APP_IPV4` and `APP_NET_PORT` — external network values;
   - `CONTAINER_PORT` and `CONTAINER_NAME` — container values;
   - `JAR_NAME` — executable application JAR copied into the data directory.
2. Edit every operator-created file in `core-env/` according to the core environment contracts
   documented in [reference/configuration/variables/](../../reference/configuration/variables/).
3. Edit the operator-created files in `add-env/` for application-specific and infrastructure
   integration values when those files are used.
4. Replace template placeholders such as `<boolean>`, `<application-name>`, and
   `<application-jar-name>` with one concrete value. The template is not meant to be used without
   editing.
5. Put real secrets only into a protected deployment environment. Never commit real passwords,
   Vault tokens, keystores, truststores, or operator-created `.env`/`*.env` files.
6. Start the application with Docker Compose from the directory containing `docker-compose.yml`:

```bash
docker compose --env-file .env up -d
```

The compose file uses `eclipse-temurin:21-jdk`, enables `tty` and `stdin_open` for the interactive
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

`core-env/secrets.env.example` contains placeholders only. The operator-created
`core-env/secrets.env` is the local file used at runtime. Prefer Vault or protected deployment
secrets for real values. The TLS directory is mounted read-only inside the container. Do not place
private keys or secret env files in a public repository.

## Core version notes

The environment variable names follow the core module naming model (`MAIN_MODULE_*`,
`DEBUGGING_MODULE_*`, `PERFORMANCE_MODULE_*`, plus the already-prefixed domain variables). Package
names do not affect Docker configuration. The application JAR must be built against the desired core
version.
**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-18
