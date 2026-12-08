# Java 21 Docker application setup

Core is a library, not a standalone executable. The Docker configuration in
`docker/java-21/` is a reusable template for applications that use core and produce an executable
application JAR.

The template mirrors the `DP-3510/docker-images` repository, directory `java-21`.

## Files

```text
docker/java-21/
├── .env                         # container, paths, network, JVM, and JAR values
├── docker-compose.yml           # Java 21 container definition
├── add-env/
│   ├── add.env                  # application-specific additional configuration
│   └── infr.env                 # infrastructure integration configuration
└── core-env/
    ├── main.env                 # core main configuration
    ├── debugging.env            # core logging configuration
    ├── network.env              # application network/SSL configuration
    ├── clients.env              # HTTP client configuration
    ├── vault.env                # Vault configuration
    └── secrets.env              # secret placeholders; do not commit real values
```

## How to use it

1. Copy `docker/java-21/` into the application deployment workspace or keep it in the application
   repository.
2. Edit `.env`:
   - `APP_ROOT_PATH` — host directory containing application data and TLS files;
   - `APP_DATA_PATH` — application data path inside the container;
   - `APP_TLS_PATH` — TLS path inside the container;
   - `APP_IPV4` and `APP_NET_PORT` — external network values;
   - `CONTAINER_PORT` and `CONTAINER_NAME` — container values;
   - `JAR_NAME` — executable application JAR copied into the data directory.
3. Edit every file in `core-env/` according to the core environment contracts documented in
   [arguments/](../arguments/).
4. Replace template choices such as `true / false`, `5000x`, `name-version-SNAPSHOT.jar`, and
   `RAM_Q` with one concrete value. The template is not meant to be used without editing.
5. Put real secrets only into a protected deployment environment. Never commit real passwords,
   Vault tokens, keystores, or truststores.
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

`core-env/secrets.env` contains placeholders only. Prefer Vault or protected deployment secrets for
real values. The TLS directory is mounted read-only inside the container. Do not place private keys
or secret env files in a public repository.

## Core version notes

The environment variable names are common to the 1.4/1.5 core configuration model. Package names do
not affect Docker configuration. The application JAR must be built against the desired core version.
