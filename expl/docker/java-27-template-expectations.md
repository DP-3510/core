# Java 27 Docker template expectations

Core has no standalone executable image and no core-owned server container. The files under
`docker/java-27/` are a reusable template for a consuming application that builds an executable Java 27
JAR using core as a library.

## Template shape

The repository tracks `.example` variables templates only, plus one
`*.filled.env.example` sibling per `core-var/*.env.example` template. A filled file
carries the same variables with concrete custom values — families that own an
`*_IS_CUSTOM` module switch set it to `true`; it is a reference for operators, not a
template to copy blindly —
the copy loop above also matches it and produces a harmless `*.filled.env` copy.

```text
docker/java-27/
├── .env.example
├── docker-compose.yml
├── add-var/
│   ├── add.env.example
│   └── infr.env.example
└── core-var/
    ├── clients.env.example
    ├── clients.filled.env.example
    ├── debugging.env.example
    ├── debugging.filled.env.example
    ├── execution.env.example
    ├── execution.filled.env.example
    ├── main.env.example
    ├── main.filled.env.example
    ├── network.env.example
    ├── network.filled.env.example
    ├── performance.env.example
    ├── performance.filled.env.example
    ├── progress.env.example
    ├── progress.filled.env.example
    ├── runtime-resilience.env.example
    ├── runtime-resilience.filled.env.example
    ├── terminal.env.example
    ├── terminal.filled.env.example
    ├── variables.env.example
    ├── variables.filled.env.example
    ├── root-protection.env.example
    ├── root-protection.filled.env.example
    ├── secrets.env.example
    ├── secrets.filled.env.example
    ├── security.env.example
    ├── security.filled.env.example
    ├── vault.env.example
    └── vault.filled.env.example
```

Docker Compose intentionally references operator-created real runtime filenames, not the `.example`
files. Those real files are local deployment configuration and must not be committed.

## Copy before editing

From the copied `docker/java-27/` directory in the consuming application's deployment workspace, create
real local files with:

```bash
cp .env.example .env
cp add-var/add.env.example add-var/add.env
cp add-var/infr.env.example add-var/infr.env
for file in core-var/*.env.example; do
    cp "$file" "${file%.example}"
done
```

This creates `.env`, `add-var/add.env`, `add-var/infr.env`, and the real `core-var/*.env` files used by
the compose template — the glob covers every `core-var/*.env.example`, including `execution.env.example`
and `performance.env.example`. Edit the copies, not the tracked `.example` templates. If the optional commented
shared var-file entry is enabled, create that local file deliberately as well.

Never commit operator-created `.env` or `*.env` files, real passwords, Vault tokens, private keys,
keystores, truststores, or host-specific deployment paths. Placeholders such as `<boolean>`,
`<application-name>`, and `<application-jar-name>` must be replaced with concrete operator values
before use.

## Runtime expectations

1. The container image is `eclipse-temurin:27-jdk`; the consuming application itself must be built for
   Java 27 or newer-compatible runtime expectations.
2. `JAR_NAME` names the executable application JAR copied into the application data directory. It is
   not a core JAR server, because core is only a library dependency.
3. `APP_ROOT_PATH` is operator-controlled host storage, while `APP_DATA_PATH` and `APP_TLS_PATH` are
   container paths. Keep them variables-driven; do not hardcode private host paths into the template.
4. The compose template expects an external Docker network named `docker_subnet` unless the operator
   changes the network configuration. Create that network intentionally or adapt the template to standard
   Docker networking.
5. `tty: true` and `stdin_open: true` support core's interactive terminal in an attached Linux
   container. Detached operation does not provide the same interactive operator workflow.
6. TLS material mounted into the container should be protected and read-only where possible. Prefer
   Vault or protected deployment secrets for real secret values.
7. The application start command is shaped as:

   ```bash
   java ${JAVA_OPTS} -jar ${APP_DATA_PATH}/${JAR_NAME}
   ```

The detailed public Docker usage documentation is in
[../../docs/guides/integration/docker-java-27.md](../../docs/guides/integration/docker-java-27.md).
